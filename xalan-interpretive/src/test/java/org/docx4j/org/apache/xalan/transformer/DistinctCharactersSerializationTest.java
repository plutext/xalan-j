package org.docx4j.org.apache.xalan.transformer;

import static org.junit.Assert.assertEquals;

import java.io.StringReader;
import java.io.StringWriter;

import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.docx4j.org.apache.xalan.processor.TransformerFactoryImpl;
import org.junit.Test;

/**
 * An identity transform writes text and an attribute value made of tens of thousands of distinct
 * characters, in descending order, on a 1 MB thread stack. The serializer asks EncodingInfo whether
 * each character above U+009F is in the output encoding. EncodingInfo used to cache the answers in
 * a chain of ranges that grew by a link for each new character below the ones seen so far, and a
 * lookup recursed along the chain, so this text overflowed the stack.
 */
public class DistinctCharactersSerializationTest {

	/** Java's default thread stack on 64-bit Linux. */
	private static final long STACK_SIZE = 1L << 20;

	/** CJK Unified Ideographs from U+9FFF down to U+4E00, then CJK Extension B from U+2A6DF down to U+20000. */
	private static final int[][] DESCENDING = { { 0x9FFF, 0x4E00 }, { 0x2A6DF, 0x20000 } };

	private static String text() {
		StringBuilder sb = new StringBuilder();
		for (int[] range : DESCENDING)
			for (int cp = range[0]; cp >= range[1]; cp--)
				sb.appendCodePoint(cp);
		return sb.toString();
	}

	private static String characterReferences() {
		StringBuilder sb = new StringBuilder();
		for (int[] range : DESCENDING)
			for (int cp = range[0]; cp >= range[1]; cp--)
				sb.append("&#").append(cp).append(';');
		return sb.toString();
	}

	private interface Body {
		void run() throws Exception;
	}

	private static void onSmallStack(Body body) throws Throwable {
		final Throwable[] thrown = new Throwable[1];
		Thread thread = new Thread(null, () -> {
			try {
				body.run();
			} catch (Throwable t) {
				thrown[0] = t;
			}
		}, "DistinctCharactersSerializationTest", STACK_SIZE);
		thread.start();
		thread.join();
		if (thrown[0] != null)
			throw thrown[0];
	}

	private static String identity(String xml, String encoding) throws Exception {
		Transformer t = new TransformerFactoryImpl().newTransformer();
		t.setOutputProperty(OutputKeys.ENCODING, encoding);
		t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
		StringWriter out = new StringWriter();
		t.transform(new StreamSource(new StringReader(xml)), new StreamResult(out));
		return out.toString();
	}

	@Test
	public void utf8() throws Throwable {
		final String text = text();
		final String xml = "<p a=\"" + text + "\">" + text + "</p>";
		onSmallStack(() -> assertEquals(xml, identity(xml, "UTF-8")));
	}

	/** None of the characters is in US-ASCII, so each is written as a character reference. */
	@Test
	public void usAscii() throws Throwable {
		final String text = text();
		final String refs = characterReferences();
		onSmallStack(() -> assertEquals("<p a=\"" + refs + "\">" + refs + "</p>",
				identity("<p a=\"" + text + "\">" + text + "</p>", "US-ASCII")));
	}
}
