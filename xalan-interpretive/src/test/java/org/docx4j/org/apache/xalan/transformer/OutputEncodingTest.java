package org.docx4j.org.apache.xalan.transformer;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;

import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.docx4j.org.apache.xalan.processor.TransformerFactoryImpl;
import org.junit.Test;

/**
 * An identity transform to a single-byte encoding writes each character the
 * encoding has as itself, and a character it hasn't as a character reference.
 * ISO-8859-1 to -9, ISO-8859-11 and MacRoman used to get every character above
 * ASCII as a character reference, because Encodings gave them a Java name that
 * Java doesn't know (EncodingsTest). ISO-8859-15 and windows-1252 always worked.
 */
public class OutputEncodingTest {

	private static final String[] ENCODINGS = {
		"ISO-8859-1", "ISO-8859-2", "ISO-8859-3", "ISO-8859-4", "ISO-8859-5", "ISO-8859-6",
		"ISO-8859-7", "ISO-8859-8", "ISO-8859-9", "ISO-8859-11", "MacRoman",
		"ISO-8859-15", "windows-1252",
	};

	@Test
	public void charactersInTheEncodingAreWrittenAsThemselves() throws Exception {
		for (String encoding : ENCODINGS) {
			Charset charset = Charset.forName(encoding);
			CharsetEncoder encoder = charset.newEncoder();
			StringBuilder text = new StringBuilder();
			for (char c = ' '; c < '　'; c++) {
				// The serializer writes LINE SEPARATOR as a character reference.
				if (c != ' ' && encoder.canEncode(c))
					text.append(c);
			}
			// U+4E00 is in none of these encodings.
			String xml = "<p>" + text + "一</p>";

			Transformer t = new TransformerFactoryImpl().newTransformer();
			t.setOutputProperty(OutputKeys.ENCODING, encoding);
			t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			t.transform(new StreamSource(new StringReader(xml)), new StreamResult(out));

			assertEquals(encoding, "<p>" + text + "&#19968;</p>", new String(out.toByteArray(), charset));
		}
	}
}
