/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the  "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
/*
 * $Id$
 */
package org.docx4j.org.apache.xml.serializer;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Holds information about a given encoding, which is the Java name for the
 * encoding, the equivalent ISO name.
 * <p>
 * An object of this type has two useful methods
 * <pre>
 * isInEncoding(char ch);
 * </pre>
 * which can be called if the character is not the high one in
 * a surrogate pair and:
 * <pre>
 * isInEncoding(char high, char low);
 * </pre>
 * which can be called if the two characters from a high/low surrogate pair.
 * <p>
 * Actually figuring out if a code point is in the encoding is expensive. So
 * an EncodingInfo caches the answer for each code point in a table, which it
 * builds up only as far as the characters written need.
 * <p>
 * This Class is not a public API, and should only be used internally within
 * the serializer.
 * <p>
 * This class is not a public API.
 * @xsl.usage internal
 */
public final class EncodingInfo extends Object
{

    /**
     * Not all characters in an encoding are in on contiguous group,
     * however there is a lowest contiguous group starting at '\u0001'
     * and working up to m_highCharInContiguousGroup.
     * <p>
     * This is the char for which chars at or below this value are 
     * definately in the encoding, although for chars
     * above this point they might be in the encoding.
     * This exists for performance, especially for ASCII characters
     * because for ASCII all chars in the range '\u0001' to '\u007F' 
     * are in the encoding.
     * 
     */
    private final char m_highCharInContiguousGroup;

    /**
     * The ISO encoding name.
     */
    final String name;

    /**
     * The name used by the Java convertor.
     */
    final String javaName;
    
    /**
     * A helper object that we can ask if a
     * single char, or a surrogate UTF-16 pair
     * of chars that form a single character,
     * is in this encoding.
     */
    private InEncoding m_encoding;
    
    /**
     * This is not a public API. It returns true if the
     * char in question is in the encoding.
     * @param ch the char in question.
     * <p>
     * This method is not a public API.
     * @xsl.usage internal
     */
    public boolean isInEncoding(char ch) {
        if (m_encoding == null) {
            m_encoding = new EncodingImpl();
            
            // One could put alternate logic in here to
            // instantiate another object that implements the
            // InEncoding interface. For example if the JRE is 1.4 or up
            // we could have an object that uses JRE 1.4 methods
        }
        return m_encoding.isInEncoding(ch); 
    }
    
    /**
     * This is not a public API. It returns true if the
     * character formed by the high/low pair is in the encoding.
     * @param high a char that the a high char of a high/low surrogate pair.
     * @param low a char that is the low char of a high/low surrogate pair.
     * <p>
     * This method is not a public API.
     * @xsl.usage internal
     */
    public boolean isInEncoding(char high, char low) {
        if (m_encoding == null) {
            m_encoding = new EncodingImpl();
            
            // One could put alternate logic in here to
            // instantiate another object that implements the
            // InEncoding interface. For example if the JRE is 1.4 or up
            // we could have an object that uses JRE 1.4 methods
        }
        return m_encoding.isInEncoding(high, low); 
    }

    /**
     * Create an EncodingInfo object based on the ISO name and Java name.
     * If both parameters are null any character will be considered to
     * be in the encoding. This is useful for when the serializer is in
     * temporary output state, and has no assciated encoding.
     *
     * @param name reference to the ISO name.
     * @param javaName reference to the Java encoding name.
     * @param highChar The char for which characters at or below this value are 
     * definately in the
     * encoding, although for characters above this point they might be in the encoding.
     */
    public EncodingInfo(String name, String javaName, char highChar)
    {

        this.name = name;
        this.javaName = javaName;
        this.m_highCharInContiguousGroup = highChar;
    }
    
    
    
    /**
     * A simple interface to isolate the implementation.
     * We could also use some new JRE 1.4 methods in another implementation
     * provided we use reflection with them.
     * <p>
     * This interface is not a public API,
     * and should only be used internally within the serializer. 
     * @xsl.usage internal
     */
    private interface InEncoding {
        /**
         * Returns true if the char is in the encoding
         */
        public boolean isInEncoding(char ch);
        /**
         * Returns true if the high/low surrogate pair forms
         * a character that is in the encoding.
         */
        public boolean isInEncoding(char high, char low);
    }

    /**
     * Caches, for each code point, whether it is in the encoding.
     * <p>
     * The cache is a table of blocks of BLOCK_SIZE code points, and a block is
     * made when one of its code points is first looked up. A lookup takes the
     * same time and stack whatever was looked up before it.
     * <p>
     * Encodings keeps one EncodingInfo per encoding name for the whole JVM,
     * so serializers on different threads can look up and cache answers in
     * the same table at the same time. A block is put in the table with
     * compareAndSet, so no thread replaces another's block. An answer is a
     * single byte, written after it is worked out, so a thread sees either a
     * complete answer or none (UNKNOWN), and then works the answer out again.
     * Every thread works out the same answer.
     */
    private final class EncodingImpl implements InEncoding {

        /** log2 of BLOCK_SIZE. */
        private static final int BLOCK_BITS = 10;

        /** The number of code points in a block of the table. */
        private static final int BLOCK_SIZE = 1 << BLOCK_BITS;

        /** Enough blocks for every code point, U+0000 to U+10FFFF. */
        private static final int BLOCK_COUNT =
            (Character.MAX_CODE_POINT + 1) >>> BLOCK_BITS;

        /** A table entry before the answer is worked out. */
        private static final byte UNKNOWN = 0;
        private static final byte NOT_IN_ENCODING = 1;
        private static final byte IN_ENCODING = 2;

        /**
         * The encoding.
         */
        private final String m_encoding;

        /**
         * The blocks of the table, indexed by codePoint >>> BLOCK_BITS. Each
         * holds UNKNOWN, NOT_IN_ENCODING or IN_ENCODING for each code point
         * in it.
         */
        private final AtomicReferenceArray<byte[]> m_blocks =
            new AtomicReferenceArray<byte[]>(BLOCK_COUNT);

        public boolean isInEncoding(char ch1) {
            final int codePoint = Encodings.toCodePoint(ch1);
            final byte[] block = block(codePoint);
            final int idx = codePoint & (BLOCK_SIZE - 1);
            final byte known = block[idx];
            if (known != UNKNOWN)
                return known == IN_ENCODING;
            // We don't know the answer, so find out,
            // which may be expensive, then cache the answer
            final boolean ret = inEncoding(ch1, m_encoding);
            block[idx] = ret ? IN_ENCODING : NOT_IN_ENCODING;
            return ret;
        }

        public boolean isInEncoding(char high, char low) {
            if (!Character.isHighSurrogate(high)
                || !Character.isLowSurrogate(low)) {
                // Not a surrogate pair, so not one code point:
                // work the answer out, but don't cache it.
                return inEncoding(high, low, m_encoding);
            }
            final int codePoint = Encodings.toCodePoint(high, low);
            final byte[] block = block(codePoint);
            final int idx = codePoint & (BLOCK_SIZE - 1);
            final byte known = block[idx];
            if (known != UNKNOWN)
                return known == IN_ENCODING;
            final boolean ret = inEncoding(high, low, m_encoding);
            block[idx] = ret ? IN_ENCODING : NOT_IN_ENCODING;
            return ret;
        }

        /**
         * The block of the table that holds the code point, made if there
         * isn't one yet.
         */
        private byte[] block(int codePoint) {
            final int b = codePoint >>> BLOCK_BITS;
            final byte[] block = m_blocks.get(b);
            if (block != null)
                return block;
            m_blocks.compareAndSet(b, null, new byte[BLOCK_SIZE]);
            return m_blocks.get(b);
        }

        private EncodingImpl() {
            m_encoding = javaName;

            if (javaName != null) {
                // Some optimization.
                if ("UTF8".equals(javaName)
                    || "UTF-16".equals(javaName)
                    || "ASCII".equals(javaName)
                    || "US-ASCII".equals(javaName)
                    || "Unicode".equals(javaName)
                    || "UNICODE".equals(javaName)
                    || javaName.startsWith("ISO8859")) {

                    // For these common encodings we know, without
                    // calling the expensive
                    // inEncoding(char ch, String encoding),
                    // that the characters in the low range are in the
                    // encoding, so fill those entries ahead of time.
                    final byte[] block = new byte[BLOCK_SIZE];
                    for (int unicode = 1; unicode < 127; unicode++)
                        block[unicode] = IN_ENCODING;
                    m_blocks.set(0, block);
                }
            }
        }
    }

    /**
     * This is heart of the code that determines if a given character
     * is in the given encoding. This method is probably expensive,
     * and the answer should be cached.
     * <p>
     * This method is not a public API,
     * and should only be used internally within the serializer.
     * @param ch the char in question, that is not a high char of
     * a high/low surrogate pair.
     * @param encoding the Java name of the enocding.
     * 
     * @xsl.usage internal
     * 
     */
    private static boolean inEncoding(char ch, String encoding) {
        boolean isInEncoding;
        try {
            char cArray[] = new char[1];
            cArray[0] = ch;
            // Construct a String from the char 
            String s = new String(cArray);
            // Encode the String into a sequence of bytes 
            // using the given, named charset. 
            byte[] bArray = s.getBytes(encoding);
            isInEncoding = inEncoding(ch, bArray);

        } catch (Exception e) {
            isInEncoding = false;
            
            // If for some reason the encoding is null, e.g.
            // for a temporary result tree, we should just
            // say that every character is in the encoding.
            if (encoding == null)
            	isInEncoding = true;
        }
        return isInEncoding;
    }
    
    /**
     * This is heart of the code that determines if a given high/low
     * surrogate pair forms a character that is in the given encoding.
     * This method is probably expensive, and the answer should be cached. 
     * <p>
     * This method is not a public API,
     * and should only be used internally within the serializer.
     * @param high the high char of
     * a high/low surrogate pair.
     * @param low the low char of a high/low surrogate pair.
     * @param encoding the Java name of the encoding.
     * 
     * @xsl.usage internal
     * 
     */ 
    private static boolean inEncoding(char high, char low, String encoding) {
        boolean isInEncoding;
        try {
            char cArray[] = new char[2];
            cArray[0] = high;
            cArray[1] = low;
            // Construct a String from the char 
            String s = new String(cArray);
            // Encode the String into a sequence of bytes 
            // using the given, named charset. 
            byte[] bArray = s.getBytes(encoding);
            isInEncoding = inEncoding(high,bArray);
        } catch (Exception e) {
            isInEncoding = false;
        }
        
        return isInEncoding;
    } 
    
    /**
     * This method is the core of determining if character
     * is in the encoding. The method is not foolproof, because
     * s.getBytes(encoding) has specified behavior only if the
     * characters are in the specified encoding. However this
     * method tries it's best.
     * @param ch the char that was converted using getBytes, or
     * the first char of a high/low pair that was converted.
     * @param data the bytes written out by the call to s.getBytes(encoding);
     * @return true if the character is in the encoding.
     */
    private static boolean inEncoding(char ch, byte[] data) {
        final boolean isInEncoding;
        // If the string written out as data is not in the encoding,
        // the output is not specified according to the documentation
        // on the String.getBytes(encoding) method,
        // but we do our best here.        
        if (data==null || data.length == 0) {
            isInEncoding = false;
        }
        else {
            if (data[0] == 0)
                isInEncoding = false;
            else if (data[0] == '?' && ch != '?')
                isInEncoding = false;
            /*
             * else if (isJapanese) {
             *   // isJapanese is really 
             *   //   (    "EUC-JP".equals(javaName) 
             *   //    ||  "EUC_JP".equals(javaName)
             *  //     ||  "SJIS".equals(javaName)   )
             * 
             *   // Work around some bugs in JRE for Japanese
             *   if(data[0] == 0x21)
             *     isInEncoding = false;
             *   else if (ch == 0xA5)
             *     isInEncoding = false;
             *   else
             *     isInEncoding = true;
             * }
             */ 
                
            else {
                // We don't know for sure, but it looks like it is in the encoding
                isInEncoding = true; 
            }
        }
        return isInEncoding;
    }
    
    /**
     * This method exists for performance reasons.
     * <p>
     * Except for '\u0000', if a char is less than or equal to the value
     * returned by this method then it in the encoding.
     * <p>
     * The characters in an encoding are not contiguous, however
     * there is a lowest group of chars starting at '\u0001' upto and
     * including the char returned by this method that are all in the encoding.
     * So the char returned by this method essentially defines the lowest
     * contiguous group.
     * <p>
     * chars above the value returned might be in the encoding, but 
     * chars at or below the value returned are definately in the encoding.
     * <p>
     * In any case however, the isInEncoding(char) method can be used
     * regardless of the value of the char returned by this method.
     * <p>
     * If the value returned is '\u0000' it means that every character must be tested
     * with an isInEncoding method {@link #isInEncoding(char)} or {@link #isInEncoding(char, char)} 
     * for surrogate pairs.
     * <p>
     * This method is not a public API.
     * @xsl.usage internal
     */
    public final char getHighChar() {
        return m_highCharInContiguousGroup;
    }

}
