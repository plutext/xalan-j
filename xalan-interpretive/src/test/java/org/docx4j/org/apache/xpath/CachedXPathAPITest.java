package org.docx4j.org.apache.xpath;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.io.StringReader;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import javax.xml.parsers.DocumentBuilderFactory;

import org.docx4j.org.apache.xml.dtm.DTM;
import org.docx4j.org.apache.xml.dtm.DTMManager;
import org.docx4j.org.apache.xml.utils.PrefixResolver;
import org.docx4j.org.apache.xml.utils.PrefixResolverDefault;
import org.docx4j.org.apache.xpath.objects.XObject;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * CachedXPathAPI.eval(Node, String, PrefixResolver) evaluates in the object's own XPathContext, so
 * the DTM built for a document is reused by later calls, as the other overloads already did.
 * It used to make a new XPathContext, and so a new DTM of the whole document, on every call:
 * docx4j's OpenDoPE binding calls it once per binding or condition (docx4j issue 703).
 */
public class CachedXPathAPITest {

	private static final String NS = "urn:example:invoice";

	private static final String INVOICE =
		"<inv:Invoice xmlns:inv='" + NS + "'>"
		+ "<inv:ID>INV-1</inv:ID>"
		+ "<inv:Line id='1'><inv:Item>Bolts</inv:Item><inv:Amount>2.50</inv:Amount></inv:Line>"
		+ "<inv:Line id='2'><inv:Item>Nuts</inv:Item><inv:Amount>1.25</inv:Amount></inv:Line>"
		+ "<inv:Line id='3'><inv:Item>Washers</inv:Item><inv:Amount>0.75</inv:Amount></inv:Line>"
		+ "</inv:Invoice>";

	/** Expressions shaped like OpenDoPE bindings and conditions. */
	private static final String[] XPATHS = {
		"/inv:Invoice/inv:ID",
		"/inv:Invoice/inv:Line[2]/inv:Item",
		"/inv:Invoice/inv:Line[@id='3']/inv:Amount",
		"string(/inv:Invoice/inv:Line[1]/@id)",
		"count(/inv:Invoice/inv:Line)",
		"count(/inv:Invoice/inv:Line) > 2",
		"sum(/inv:Invoice/inv:Line/inv:Amount)",
		"/inv:Invoice/inv:Line[inv:Amount > 1]",
		"/inv:Invoice/inv:Line[4]/inv:Item",
		"boolean(/inv:Invoice/inv:Line[4])",
	};

	private static Document parse(String xml) throws Exception {
		DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
		f.setNamespaceAware(true);
		return f.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
	}

	private static PrefixResolver resolver(Document doc) {
		return new PrefixResolverDefault(doc.getDocumentElement());
	}

	/** The distinct DTMs a manager holds, found through its public getDTM(int). */
	private static Set<DTM> dtms(DTMManager m) {
		Set<DTM> found = Collections.newSetFromMap(new IdentityHashMap<DTM, Boolean>());
		for (int id = 1; ; id++) {
			DTM d;
			try {
				d = m.getDTM(id << DTMManager.IDENT_DTM_NODE_BITS);
			} catch (ArrayIndexOutOfBoundsException e) {
				return found;
			}
			if (d != null) {
				found.add(d);
			}
		}
	}

	private static String describe(XObject x) throws Exception {
		if (x.getType() == XObject.CLASS_NODESET) {
			NodeList nl = x.nodelist();
			StringBuilder sb = new StringBuilder("nodeset[");
			for (int i = 0; i < nl.getLength(); i++) {
				Node n = nl.item(i);
				sb.append(n.getLocalName()).append('=').append(n.getTextContent()).append(';');
			}
			return sb.append(']').toString();
		}
		return x.getTypeString() + ":" + x.str();
	}

	@Test
	public void evalsAgainstOneDocumentShareOneDTM() throws Exception {
		Document doc = parse(INVOICE);
		PrefixResolver pr = resolver(doc);
		CachedXPathAPI api = new CachedXPathAPI();
		DTMManager m = api.getXPathContext().getDTMManager();
		int before = dtms(m).size();

		XObject first = api.eval(doc, "/inv:Invoice/inv:Line", pr);
		Set<DTM> afterFirst = dtms(m);
		// The eval built its DTM in this object's manager, not in a manager of its own.
		assertEquals(before + 1, afterFirst.size());

		XObject second = api.eval(doc, "/inv:Invoice/inv:Line[2]/inv:Item", pr);
		// The second eval reused that DTM and added none.
		assertEquals(afterFirst, dtms(m));
		assertSame(m.getDTM(first.iter().nextNode()), m.getDTM(second.iter().nextNode()));

		for (String xpath : XPATHS) {
			api.eval(doc, xpath, pr);
		}
		assertEquals(afterFirst, dtms(m));
	}

	@Test
	public void eachDocumentGetsOneDTMWhicheverOverloadIsUsed() throws Exception {
		Document one = parse(INVOICE);
		Document two = parse(INVOICE);
		CachedXPathAPI api = new CachedXPathAPI();
		DTMManager m = api.getXPathContext().getDTMManager();
		int before = dtms(m).size();

		for (int i = 0; i < 3; i++) {
			api.eval(one, "count(//inv:Line)", resolver(one));
			api.eval(two, "count(//inv:Line)", resolver(two));
			api.eval(one, "count(//inv:Line)", one);
			api.eval(two, "count(//inv:Line)");
		}
		assertEquals(before + 2, dtms(m).size());
	}

	@Test
	public void resultsAreThoseOfAFreshContext() throws Exception {
		Document doc = parse(INVOICE);
		PrefixResolver pr = resolver(doc);
		Element line2 = (Element) doc.getElementsByTagNameNS(NS, "Line").item(1);
		CachedXPathAPI shared = new CachedXPathAPI();

		// Twice through, so the second pass runs entirely on the cached DTM.
		for (int pass = 0; pass < 2; pass++) {
			for (String xpath : XPATHS) {
				// A new CachedXPathAPI per expression is what the old code did on every call.
				assertEquals(xpath, describe(new CachedXPathAPI().eval(doc, xpath, pr)),
					describe(shared.eval(doc, xpath, pr)));
			}
			for (String xpath : new String[] {"inv:Item", "../inv:Line[last()]/inv:Amount", "@id", "count(preceding-sibling::inv:Line)"}) {
				assertEquals(xpath, describe(new CachedXPathAPI().eval(line2, xpath, pr)),
					describe(shared.eval(line2, xpath, pr)));
			}
		}
	}

	@Test
	public void aNewCachedXPathAPISeesAChangedDocument() throws Exception {
		// The class contract: after changing the document, use a new CachedXPathAPI.
		Document doc = parse(INVOICE);
		PrefixResolver pr = resolver(doc);
		assertEquals(3.0, new CachedXPathAPI().eval(doc, "count(/inv:Invoice/inv:Line)", pr).num(), 0);

		Element line = doc.createElementNS(NS, "inv:Line");
		line.setAttribute("id", "4");
		doc.getDocumentElement().appendChild(line);

		assertEquals(4.0, new CachedXPathAPI().eval(doc, "count(/inv:Invoice/inv:Line)", pr).num(), 0);
	}
}
