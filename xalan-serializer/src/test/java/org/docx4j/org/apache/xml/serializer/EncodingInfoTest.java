package org.docx4j.org.apache.xml.serializer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/**
 * EncodingInfo caches, per code point, whether a character is in the encoding.
 * A lookup takes the same time and stack whatever order the characters come
 * in, and gives the answers that the chain of ranges in ChainedEncodingInfo
 * gave up to 11.0.1.
 */
public class EncodingInfoTest {

    /** The stack the order tests run on: Java's default thread stack on 64-bit Linux. */
    private static final long STACK_SIZE = 1L << 20;

    private static final int MIN_SUPPLEMENTARY = Character.MIN_SUPPLEMENTARY_CODE_POINT;
    private static final int MAX_CODE_POINT = Character.MAX_CODE_POINT;

    /** Mime and Java names, paired as in Encodings.properties. */
    private static final String[][] ENCODINGS = {
        { "UTF-8", "UTF8" }, { "UTF-16", "Unicode" }, { "US-ASCII", "ASCII" },
        { "ISO-8859-1", "ISO8859_1" }, { "ISO-8859-2", "ISO8859_2" },
        { "WINDOWS-1251", "Cp1251" }, { "WINDOWS-1252", "Cp1252" },
        { "SHIFT_JIS", "SJIS" }, { "EUC-JP", "EUC_JP" }, { "ISO-2022-JP", "ISO2022JP" },
        { "BIG5", "Big5" }, { "GB2312", "GB2312" },
    };

    private static final String[] UTF8 = ENCODINGS[0];
    private static final String[] LATIN1 = ENCODINGS[3];
    private static final String[] SJIS = ENCODINGS[7];

    /** A new EncodingInfo for the encoding, with nothing cached yet. */
    private static EncodingInfo info(String[] encoding) {
        return new EncodingInfo(encoding[0], encoding[1], '\u0000');
    }

    /**
     * The chain of ranges' answers for code points 0 to limit - 1. A new chain
     * for each range of 128 code points keeps the chain two links long. Its
     * depth depends on the order it is asked in; its answers don't.
     */
    private static boolean[] chainAnswers(String name, String javaName, int limit) {
        boolean[] answers = new boolean[limit];
        for (int range = 0; range * 128 < limit; range++) {
            ChainedEncodingInfo chain = new ChainedEncodingInfo(name, javaName, '\u0000');
            for (int cp = range * 128; cp < (range + 1) * 128 && cp < limit; cp++)
                answers[cp] = lookup(chain, cp);
        }
        return answers;
    }

    private static boolean lookup(EncodingInfo ei, int codePoint) {
        if (codePoint < MIN_SUPPLEMENTARY)
            return ei.isInEncoding((char) codePoint);
        return ei.isInEncoding(Character.highSurrogate(codePoint),
                Character.lowSurrogate(codePoint));
    }

    private static boolean lookup(ChainedEncodingInfo ei, int codePoint) {
        if (codePoint < MIN_SUPPLEMENTARY)
            return ei.isInEncoding((char) codePoint);
        return ei.isInEncoding(Character.highSurrogate(codePoint),
                Character.lowSurrogate(codePoint));
    }

    private interface Body {
        void run() throws Exception;
    }

    /** Runs body on a thread with a STACK_SIZE stack, and rethrows what it threw. */
    private static void onSmallStack(Body body) throws Throwable {
        onStack(STACK_SIZE, body);
    }

    private static void onStack(long stackSize, Body body) throws Throwable {
        final Throwable[] thrown = new Throwable[1];
        Thread thread = new Thread(null, () -> {
            try {
                body.run();
            } catch (Throwable t) {
                thrown[0] = t;
            }
        }, "EncodingInfoTest", stackSize);
        thread.start();
        thread.join();
        if (thrown[0] != null)
            throw thrown[0];
    }

    @Test
    public void everyBmpCharacterInDescendingOrder() throws Throwable {
        EncodingInfo utf8 = info(UTF8);
        onSmallStack(() -> {
            for (int cp = 0xFFFF; cp >= 0x80; cp--) {
                // UTF-8 has every BMP character but an unpaired surrogate.
                assertEquals(Integer.toHexString(cp),
                        !Character.isSurrogate((char) cp), utf8.isInEncoding((char) cp));
            }
        });
    }

    @Test
    public void everySupplementaryCharacterInDescendingOrder() throws Throwable {
        EncodingInfo utf8 = info(UTF8);
        EncodingInfo latin1 = info(LATIN1);
        onSmallStack(() -> {
            for (int cp = MAX_CODE_POINT; cp >= MIN_SUPPLEMENTARY; cp--) {
                assertTrue(Integer.toHexString(cp), lookup(utf8, cp));
            }
            for (int cp = MAX_CODE_POINT; cp >= MIN_SUPPLEMENTARY; cp -= 7) {
                assertFalse(Integer.toHexString(cp), lookup(latin1, cp));
            }
        });
    }

    /**
     * The chain of ranges grew by a range of 128 code points for each of these,
     * to about 8,700 links, and a lookup recursed along it: too deep for a
     * 256 KB stack, and on a 1 MB stack only just not. The table needs a few
     * frames.
     */
    @Test
    public void codePointsOneRangeApartInAscendingOrder() throws Throwable {
        EncodingInfo utf8 = info(UTF8);
        EncodingInfo sjis = info(SJIS);
        // Load the charsets here, not on the small stack.
        utf8.isInEncoding('\u00E9');
        sjis.isInEncoding('\u00E9');
        onStack(256L << 10, () -> {
            for (int cp = 0x80; cp <= MAX_CODE_POINT; cp += 128) {
                if (!Character.isSurrogate((char) cp) || cp >= MIN_SUPPLEMENTARY)
                    assertTrue(Integer.toHexString(cp), lookup(utf8, cp));
                lookup(sjis, cp);
            }
        });
    }

    /**
     * Encodings keeps one EncodingInfo per encoding for the whole JVM, so what one
     * document leaves in the cache is there when the next is written. After many
     * distinct characters in descending order, written on a large stack, a few
     * characters can still be looked up on a small one.
     */
    @Test
    public void fewCharactersAfterManyInDescendingOrder() throws Throwable {
        EncodingInfo utf8 = info(UTF8);
        onStack(64L << 20, () -> {
            for (int cp = 0x9FFF; cp >= 0x4E00; cp--)
                assertTrue(Integer.toHexString(cp), utf8.isInEncoding((char) cp));
        });
        onSmallStack(() -> {
            for (char ch : "\u3042\u30AB\u4E00\u4E01".toCharArray())
                assertTrue(Integer.toHexString(ch), utf8.isInEncoding(ch));
        });
    }

    /**
     * For every code point, in each encoding, the answer is the one the chain of
     * ranges gives, both when it is first worked out and when it comes from the
     * cache.
     */
    @Test
    public void sameAnswersAsTheChainOfRanges() {
        for (String[] encoding : ENCODINGS)
            assertSameAnswers(encoding[0], encoding[1], MAX_CODE_POINT + 1);
        // An encoding the serializer doesn't know, or temporary output with no
        // encoding: every BMP character is in it, and no surrogate pair.
        assertSameAnswers(null, null, MAX_CODE_POINT + 1);
        // A Java name Java doesn't know: every character is out of it. Each
        // lookup fails slowly, so this checks only the first few blocks.
        assertSameAnswers("ISO-8859-1", "8859-1", 0x1000);
    }

    private static void assertSameAnswers(String name, String javaName, int limit) {
        final String label = name + "/" + javaName;
        final boolean[] expected = chainAnswers(name, javaName, limit);
        final EncodingInfo ei = new EncodingInfo(name, javaName, '\u0000');
        for (int cp = 0; cp < limit; cp++)
            assertEquals(label + " U+" + Integer.toHexString(cp), expected[cp], lookup(ei, cp));
        for (int cp = limit - 1; cp >= 0; cp--)
            assertEquals(label + " cached U+" + Integer.toHexString(cp), expected[cp], lookup(ei, cp));
    }

    /** Threads sharing one EncodingInfo, as the serializer's do, get the same answers. */
    @Test
    public void threadsSharingAnEncodingInfo() throws Throwable {
        final EncodingInfo shared = info(SJIS);
        final int limit = 0x30000;
        final boolean[] expected = chainAnswers(SJIS[0], SJIS[1], limit);

        List<Thread> threads = new ArrayList<>();
        final List<Throwable> thrown = Collections.synchronizedList(new ArrayList<>());
        for (int t = 0; t < 8; t++) {
            final Random random = new Random(t);
            Thread thread = new Thread(() -> {
                try {
                    for (int i = 0; i < 4 * limit; i++) {
                        int cp = random.nextInt(limit);
                        if (lookup(shared, cp) != expected[cp])
                            throw new AssertionError("U+" + Integer.toHexString(cp));
                    }
                } catch (Throwable e) {
                    thrown.add(e);
                }
            });
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads)
            thread.join();
        if (!thrown.isEmpty())
            throw thrown.get(0);
    }
}
