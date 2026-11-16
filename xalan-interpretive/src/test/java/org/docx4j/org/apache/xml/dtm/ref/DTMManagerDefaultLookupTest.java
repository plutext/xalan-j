package org.docx4j.org.apache.xml.dtm.ref;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.StringReader;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Templates;
import javax.xml.transform.dom.DOMResult;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamSource;

import org.docx4j.org.apache.xalan.processor.TransformerFactoryImpl;
import org.docx4j.org.apache.xml.dtm.DTM;
import org.docx4j.org.apache.xml.dtm.DTMManager;
import org.docx4j.org.apache.xpath.objects.XMLStringFactoryImpl;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.DocumentFragment;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * DTMManagerDefault.getDTMHandleFromNode finds a DOM node's DTM from the node's ancestors,
 * not by asking every DTM in turn. A transform whose extension function returns a new DOM
 * fragment for each node (as docx4j's XSL-FO functions do, once for each run of a docx) wraps
 * each fragment in a DTM of its own, and none is released before the transform ends; asking
 * every DTM made the n-th call cost n, and the transform quadratic in the number of calls.
 */
public class DTMManagerDefaultLookupTest {

	private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";

	private static DTMManagerDefault manager() {
		return (DTMManagerDefault) DTMManager.newInstance(XMLStringFactoryImpl.getFactory());
	}

	private static DTM wrap(DTMManagerDefault m, Node root) {
		return m.getDTM(new DOMSource(root), false, null, true, true);
	}

	private static Document parse(String xml) throws Exception {
		DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
		f.setNamespaceAware(true);
		return f.newDocumentBuilder().parse(new org.xml.sax.InputSource(new StringReader(xml)));
	}

	private static int live(DTMManagerDefault m) {
		int n = 0;
		for (DTM d : m.m_dtms) {
			if (d != null) n++;
		}
		return n;
	}

	@Test
	public void aNodeIsFoundInTheDTMOfItsDocument() throws Exception {
		DTMManagerDefault m = manager();
		Document doc = parse("<a><b x='1'><c/></b></a>");
		DTM dtm = wrap(m, doc);
		Element c = (Element) doc.getElementsByTagName("c").item(0);
		int h = m.getDTMHandleFromNode(c);
		assertSame(dtm, m.getDTM(h));
		assertSame(c, dtm.getNode(h));
		// an attribute, through its element
		Node x = ((Element) doc.getElementsByTagName("b").item(0)).getAttributeNode("x");
		int hx = m.getDTMHandleFromNode(x);
		assertSame(dtm, m.getDTM(hx));
		assertSame(x, dtm.getNode(hx));
		assertEquals(1, live(m));
	}

	@Test
	public void aNodeInTwoDTMsIsFoundInTheFirstRegistered() throws Exception {
		// the whole document first, then a subtree of it
		DTMManagerDefault m = manager();
		Document doc = parse("<a><b><c/></b></a>");
		Node b = doc.getElementsByTagName("b").item(0);
		Node c = doc.getElementsByTagName("c").item(0);
		DTM whole = wrap(m, doc);
		wrap(m, b);
		assertSame(whole, m.getDTM(m.getDTMHandleFromNode(c)));

		// the subtree first, then the whole document
		m = manager();
		DTM subtree = wrap(m, b);
		wrap(m, doc);
		assertSame(subtree, m.getDTM(m.getDTMHandleFromNode(c)));
	}

	@Test
	public void aNewFragmentGetsOneDTM() throws Exception {
		DTMManagerDefault m = manager();
		Document doc = parse("<a/>");
		DocumentFragment f = doc.createDocumentFragment();
		Element e = doc.createElement("e");
		f.appendChild(e);
		int h = m.getDTMHandleFromNode(e);
		DTM dtm = m.getDTM(h);
		assertSame(e, dtm.getNode(h));
		assertEquals(1, live(m));
		// asked again, the same DTM
		assertEquals(h, m.getDTMHandleFromNode(e));
		assertEquals(1, live(m));
		// a node outside it, another
		Element g = doc.createElement("g");
		int hg = m.getDTMHandleFromNode(g);
		assertNotEquals(dtm, m.getDTM(hg));
		assertEquals(2, live(m));
	}

	@Test
	public void aReleasedDTMIsNotFoundAndItsIdIsReused() throws Exception {
		DTMManagerDefault m = manager();
		Document one = parse("<a><b/></a>");
		Document two = parse("<a><b/></a>");
		DTM d1 = wrap(m, one);
		DTM d2 = wrap(m, two);
		int id1 = m.getDTMIdentity(d1);
		assertTrue(m.release(d1, true));
		Node b = one.getElementsByTagName("b").item(0);
		int h = m.getDTMHandleFromNode(b); // a new DTM, in the freed id
		DTM d3 = m.getDTM(h);
		assertNotEquals(d1, d3);
		assertNotEquals(d2, d3);
		assertEquals(id1, m.getDTMIdentity(d3));
		assertSame(b, d3.getNode(h));
		assertSame(d2, m.getDTM(m.getDTMHandleFromNode(two.getElementsByTagName("b").item(0))));
	}

	/** The extension function: a new fragment, in a document of its own, for each run. */
	public static DocumentFragment block(String text) throws Exception {
		Document d = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
		DocumentFragment f = d.createDocumentFragment();
		Element block = d.createElement("block");
		block.setTextContent(text);
		f.appendChild(block);
		return f;
	}

	private static final String XSLT = "<xsl:stylesheet version='1.0'"
			+ " xmlns:xsl='http://www.w3.org/1999/XSL/Transform' xmlns:w='" + W + "'"
			+ " xmlns:java='http://xml.apache.org/xalan/java' exclude-result-prefixes='w java'>"
			+ "<xsl:template match='/'><flow><xsl:apply-templates select='//w:r'/></flow></xsl:template>"
			+ "<xsl:template match='w:r'><xsl:copy-of select='java:" + DTMManagerDefaultLookupTest.class.getName()
			+ ".block(string(w:t))'/></xsl:template>"
			+ "</xsl:stylesheet>";

	/** A docx's document part, cut down: paragraphs of ten runs, each with its properties and text. */
	private static Document runs(int n) throws Exception {
		Document d = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
		d.setXmlStandalone(true);
		Element body = d.createElementNS(W, "w:body");
		d.appendChild(d.createElementNS(W, "w:document")).appendChild(body);
		Element p = null;
		for (int i = 0; i < n; i++) {
			if (i % 10 == 0) p = (Element) body.appendChild(d.createElementNS(W, "w:p"));
			Element r = (Element) p.appendChild(d.createElementNS(W, "w:r"));
			r.appendChild(d.createElementNS(W, "w:rPr")).appendChild(d.createElementNS(W, "w:b"));
			r.appendChild(d.createElementNS(W, "w:t")).setTextContent("run " + i);
		}
		return d;
	}

	/** The fastest of three runs of the transform, in nanoseconds. */
	private static long time(Templates t, Document doc, int n) throws Exception {
		long best = Long.MAX_VALUE;
		for (int i = 0; i < 3; i++) {
			DOMResult out = new DOMResult();
			long t0 = System.nanoTime();
			t.newTransformer().transform(new DOMSource(doc), out);
			best = Math.min(best, System.nanoTime() - t0);
			Element flow = ((Document) out.getNode()).getDocumentElement();
			assertEquals(n, flow.getChildNodes().getLength());
			assertEquals("run " + (n - 1), flow.getLastChild().getTextContent());
		}
		return best;
	}

	@Test
	public void aRunHeavyDocumentTakesTimeInProportionToItsRuns() throws Exception {
		Templates t = new TransformerFactoryImpl().newTemplates(new StreamSource(new StringReader(XSLT)));
		int n = 8000;
		time(t, runs(n), n); // warm up
		long t1 = time(t, runs(n), n);
		long t4 = time(t, runs(4 * n), 4 * n);
		double ratio = (double) t4 / t1;
		System.out.printf("%d runs: %.0f ms; %d runs: %.0f ms; ratio %.1f (in proportion: 4; quadratic: 16)%n",
				n, t1 / 1e6, 4 * n, t4 / 1e6, ratio);
		assertTrue("4x the runs took " + String.format("%.1f", ratio) + "x the time", ratio < 8);
	}
}
