package org.docx4j.org.apache.xpath.compiler;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

import javax.xml.namespace.NamespaceContext;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.ErrorListener;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import javax.xml.xpath.XPath;

import org.docx4j.org.apache.xalan.processor.TransformerFactoryImpl;
import org.docx4j.org.apache.xml.utils.PrefixResolver;
import org.docx4j.org.apache.xpath.CachedXPathAPI;
import org.docx4j.org.apache.xpath.jaxp.XPathFactoryImpl;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

/**
 * An XPath whose prefix is bound to a namespace URI that doesn't start with a letter (docx4j issue 105,
 * JDK-6919625). The Lexer puts the URI in the token queue in place of the prefix, and the parser used to
 * classify that token by its first character: SharePoint's GUID namespaces, which often start with a
 * digit, were read as numbers, so "/ns0:properties/documentManagement/ns3:V" failed with "A location
 * step was expected following the '/' or '//' token".
 *
 * Every expression is evaluated with ns3 bound to each URI below, by CachedXPathAPI and by the JAXP
 * XPath implementation (docx4j uses both), and must give the result a letter-led URI gives.
 */
public class NamespaceURITokenTest {

	/** A letter-led URI, which always worked, then URIs led by a digit and by other non-letters. */
	private static final String[] URIS = {
		"urn:control",
		"25863374-67c0-4723-8c21-1fb7e315143b",
		"0",
		"9abc",
		"-x",
		".5",
		"./relative",
		"@x",
		"$x",
		"(x",
		"_x",
	};

	private static final String P = "urn:p";

	private static String xml(String uri) {
		return "<p:properties xmlns:p='" + P + "'><documentManagement>"
			+ "<g:V xmlns:g='" + uri + "' g:attr='a1'>1.5</g:V>"
			+ "<g:W xmlns:g='" + uri + "'>w</g:W>"
			+ "</documentManagement></p:properties>";
	}

	/** Expressions evaluated against the document node, with their expected string values. */
	private static final String[][] ABSOLUTE = {
		{"/p:properties/documentManagement/ns3:V", "1.5"},           // a step after '/'
		{"//ns3:V", "1.5"},                                          // a step after '//'
		{"string(//documentManagement[ns3:V='1.5']/ns3:W)", "w"},    // a predicate, a string() argument
		{"count(//ns3:V)", "1"},                                     // a count() argument
		{"count(//ns3:*)", "2"},                                     // ns3:*
		{"string(//ns3:V/@ns3:attr)", "a1"},                         // @ns3:attr
		{"string(//ns3:V/attribute::ns3:attr)", "a1"},
		{"//documentManagement/child::ns3:W", "w"},                  // after an axis
		{"local-name(//documentManagement/ns3:*[2])", "W"},
		{"//ns3:V * 2", "3"},                                        // followed by an operator
		{"-//ns3:V", "-1.5"},
		{"count(//ns3:V | //ns3:W)", "2"},
		{"//ns3:V[. = 1.5]/../ns3:W", "w"},
		{"boolean(/p:properties/documentManagement/ns3:V)", "true"},
	};

	/** Relative expressions, evaluated against the documentManagement element. */
	private static final String[][] RELATIVE = {
		{"ns3:V", "1.5"},
		{"ns3:W", "w"},
		{"count(ns3:*)", "2"},
		{"ns3:V/@ns3:attr", "a1"},
		{"string(self::*[ns3:V = 1.5]/ns3:W)", "w"},
		{"ns3:V + ns3:V", "3"},
	};

	/** Number literals, '-' and '::', without a prefix: these must parse as before. */
	private static final String[][] NO_PREFIX = {
		{"1.5", "1.5"},
		{".5", "0.5"},
		{"5 div 2", "2.5"},
		{"1.5 + .5", "2"},
		{"3-1", "2"},
		{"-1", "-1"},
		{"count(child::*)", "1"},
		{"count(//documentManagement/child::*)", "2"},
		{"count(/descendant-or-self::node()/self::documentManagement)", "1"},
		{"string(/*/*/*[1]) * 2", "3"},
	};

	private static Document parse(String xml) throws Exception {
		DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
		f.setNamespaceAware(true);
		return f.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
	}

	private static String namespaceFor(String prefix, String uri) {
		return "p".equals(prefix) ? P : "ns3".equals(prefix) ? uri : null;
	}

	private static PrefixResolver prefixResolver(final String uri) {
		return new PrefixResolver() {
			public String getNamespaceForPrefix(String prefix) {
				return namespaceFor(prefix, uri);
			}
			public String getNamespaceForPrefix(String prefix, Node context) {
				return namespaceFor(prefix, uri);
			}
			public String getBaseIdentifier() {
				return null;
			}
			public boolean handlesNullPrefixes() {
				return false;
			}
		};
	}

	private static XPath jaxpXPath(final String uri) {
		XPath xpath = new XPathFactoryImpl().newXPath();
		xpath.setNamespaceContext(new NamespaceContext() {
			public String getNamespaceURI(String prefix) {
				return namespaceFor(prefix, uri);
			}
			public String getPrefix(String namespaceURI) {
				return null;
			}
			public Iterator<String> getPrefixes(String namespaceURI) {
				return Collections.<String>emptyList().iterator();
			}
		});
		return xpath;
	}

	private static String rootCause(Exception e) {
		Throwable t = e;
		while (t.getCause() != null) {
			t = t.getCause();
		}
		return t.getClass().getSimpleName() + ": " + t.getMessage();
	}

	/** Evaluates each expression both ways, and records every result that isn't the expected one. */
	private static void check(String uri, Node context, String[][] cases, List<String> failures) {
		for (String[] c : cases) {
			String xpath = c[0];
			String expected = c[1];
			String cached;
			try {
				cached = new CachedXPathAPI().eval(context, xpath, prefixResolver(uri)).str();
			} catch (Exception e) {
				cached = rootCause(e);
			}
			String jaxp;
			try {
				jaxp = jaxpXPath(uri).evaluate(xpath, context);
			} catch (Exception e) {
				jaxp = rootCause(e);
			}
			if (!expected.equals(cached)) {
				failures.add("CachedXPathAPI, ns3='" + uri + "': " + xpath + " -> " + cached);
			}
			if (!expected.equals(jaxp)) {
				failures.add("JAXP XPath, ns3='" + uri + "': " + xpath + " -> " + jaxp);
			}
		}
	}

	private static void assertNoFailures(List<String> failures) {
		assertTrue(failures.size() + " wrong:\n" + String.join("\n", failures), failures.isEmpty());
	}

	@Test
	public void absolutePathsWithAnyNamespaceURI() throws Exception {
		List<String> failures = new ArrayList<String>();
		for (String uri : URIS) {
			check(uri, parse(xml(uri)), ABSOLUTE, failures);
		}
		assertNoFailures(failures);
	}

	@Test
	public void relativePathsWithAnyNamespaceURI() throws Exception {
		List<String> failures = new ArrayList<String>();
		for (String uri : URIS) {
			Document doc = parse(xml(uri));
			check(uri, doc.getElementsByTagName("documentManagement").item(0), RELATIVE, failures);
		}
		assertNoFailures(failures);
	}

	@Test
	public void numbersAndAxesWithoutAPrefixParseAsBefore() throws Exception {
		List<String> failures = new ArrayList<String>();
		check(URIS[1], parse(xml(URIS[1])), NO_PREFIX, failures);
		assertNoFailures(failures);
	}

	/**
	 * Stylesheet compilation reports XPath errors to its ErrorListener. The default one prints them and
	 * carries on, which hid a wrong parse (a match pattern still worked) or overflowed the stack while
	 * recovering (count(//ns3:V)). This one throws, so any error fails the transform.
	 */
	private static final ErrorListener THROWING = new ErrorListener() {
		public void warning(TransformerException e) throws TransformerException {
			throw e;
		}
		public void error(TransformerException e) throws TransformerException {
			throw e;
		}
		public void fatalError(TransformerException e) throws TransformerException {
			throw e;
		}
	};

	@Test
	public void stylesheetsWithAnyNamespaceURI() throws Exception {
		List<String> failures = new ArrayList<String>();
		for (String uri : URIS) {
			String xsl = "<xsl:stylesheet version='1.0' xmlns:xsl='http://www.w3.org/1999/XSL/Transform'"
				+ " xmlns:ns3='" + uri + "'>"
				+ "<xsl:output method='text'/>"
				+ "<xsl:template match='/'><xsl:value-of select='count(//ns3:V)'/>:"
				+ "<xsl:apply-templates select='//documentManagement/*'/></xsl:template>"
				+ "<xsl:template match='ns3:V'>V=<xsl:value-of select='.'/>,<xsl:apply-templates select='@ns3:attr'/>;</xsl:template>"
				+ "<xsl:template match='documentManagement/ns3:W'>W=<xsl:value-of select='.'/>;</xsl:template>"
				+ "<xsl:template match='@ns3:attr'>attr=<xsl:value-of select='.'/></xsl:template>"
				+ "</xsl:stylesheet>";
			String out;
			try {
				TransformerFactoryImpl tf = new TransformerFactoryImpl();
				tf.setErrorListener(THROWING);
				Transformer t = tf.newTransformer(new StreamSource(new StringReader(xsl)));
				t.setErrorListener(THROWING);
				StringWriter w = new StringWriter();
				t.transform(new StreamSource(new StringReader(xml(uri))), new StreamResult(w));
				out = w.toString();
			} catch (Exception e) {
				out = rootCause(e);
			} catch (StackOverflowError e) {
				out = "StackOverflowError";
			}
			if (!"1:V=1.5,attr=a1;W=w;".equals(out)) {
				failures.add("XSLT, ns3='" + uri + "': " + out);
			}
		}
		assertNoFailures(failures);
	}

	@Test
	public void theControlURIGivesTheExpectedResults() throws Exception {
		// The expectations above are those of a letter-led URI; this checks them directly once more.
		Document doc = parse(xml(URIS[0]));
		for (String[] c : ABSOLUTE) {
			assertEquals(c[0], c[1], new CachedXPathAPI().eval(doc, c[0], prefixResolver(URIS[0])).str());
		}
	}
}
