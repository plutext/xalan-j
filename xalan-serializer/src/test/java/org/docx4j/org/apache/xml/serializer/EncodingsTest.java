package org.docx4j.org.apache.xml.serializer;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.Properties;

import org.junit.Test;

/**
 * Encodings.properties gives several encodings more than one line, and some of
 * those lines give a Java name that Java doesn't know: 8859-1 and ISO8859_1 both
 * name ISO-8859-1, but Java knows only the second. Encodings used whichever
 * line it read last, and an EncodingInfo with an unknown Java name finds no
 * character in its encoding, so ISO-8859-1 output had every non-ASCII character
 * as a character reference (and text output every character). Every encoding
 * that Java has a charset for must get an EncodingInfo whose Java name Java
 * knows.
 */
public class EncodingsTest {

    private static boolean known(String name) {
        try {
            return Charset.isSupported(name);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @Test
    public void everyEncodingJavaHasGetsAJavaNameJavaKnows() throws IOException {
        Properties props = new Properties();
        try (InputStream in = Encodings.class.getResourceAsStream("Encodings.properties")) {
            props.load(in);
        }
        int checked = 0;
        for (String javaName : props.stringPropertyNames()) {
            String val = props.getProperty(javaName).trim();
            int space = val.indexOf(' ');
            String[] mimeNames = (space < 0 ? val : val.substring(0, space)).split(",");
            boolean javaHasIt = known(javaName);
            for (String mimeName : mimeNames)
                javaHasIt |= known(mimeName);
            if (!javaHasIt)
                continue; // e.g. Cp274 or ISO-8859-10: Java has no such charset
            for (String name : mimeNames) {
                EncodingInfo ei = Encodings.getEncodingInfo(name);
                assertTrue(name + " -> " + ei.javaName, known(ei.javaName));
            }
            EncodingInfo ei = Encodings.getEncodingInfo(javaName);
            assertTrue(javaName + " -> " + ei.javaName, known(ei.javaName));
            checked++;
        }
        assertTrue(checked > 100);
    }

    @Test
    public void latinCharactersAreInTheLatinEncodings() {
        assertTrue(Encodings.getEncodingInfo("ISO-8859-1").isInEncoding('é'));
        assertTrue(Encodings.getEncodingInfo("ISO-8859-2").isInEncoding('ł'));
        assertTrue(Encodings.getEncodingInfo("ISO-8859-9").isInEncoding('ğ'));
        assertTrue(Encodings.getEncodingInfo("MacRoman").isInEncoding('é'));
        // Looked up by the Java names that Java doesn't know
        assertTrue(Encodings.getEncodingInfo("8859-1").isInEncoding('é'));
        assertTrue(Encodings.getEncodingInfo("MacTEC").isInEncoding('é'));
    }
}
