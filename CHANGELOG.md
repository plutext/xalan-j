CHANGELOG
=========


Version 11.0.2
===============

Release date
------------

3 December 2026


Contributors to this release
----------------------------

Jason Harrop

Claude Opus 5.5


Changes in Version 11.0.2
--------------------------

### Serializer
- The serializer looks up whether a character is in the output encoding in a table, not a chain of ranges, so text with many distinct characters no longer overflows the stack, and a lookup no longer slows down as more distinct characters are written.
- Output in ISO-8859-1 to -9, ISO-8859-11 and MacRoman writes the characters those encodings contain as themselves, not as character references. Text output in them is no longer all character references.


Version 11.0.1
===============

Release date
------------

27 November 2026


Contributors to this release
----------------------------

Jason Harrop

lbindels (docx4j #703)

Claude Opus 5.5


Changes in Version 11.0.1
--------------------------

### Performance
- A DOM node's DTM is found from the node's ancestors, not by asking every DTM made so far. Each DOM fragment an extension function returns gets a DTM of its own, so a transform whose extension functions return one per node (docx4j's XSL-FO route) took time quadratic in their number: a docx of 51,286 runs went from 247 s to 37 s.
- `CachedXPathAPI.eval(Node, String, PrefixResolver)` evaluates in the object's own `XPathContext`, as the other overloads do, so a document's DTM is built once, not on every call. docx4j's OpenDoPE binding calls it once per binding or condition: a 619-line invoice now binds in 13 s, where it took 33 s. As the class's Javadoc says, a caller that changes a document must use a new `CachedXPathAPI` to see the change. docx4j issue 703.

### XPath
- A prefix bound to a namespace URI that doesn't start with a letter works. SharePoint's GUID namespaces often start with a digit, and an XPath using one had failed with "A location step was expected following the '/' or '//' token" or "... could not be formatted to a number!"; in a stylesheet, it could overflow the stack (JDK-6919625, unfixed in the JDK's copy of Xalan). docx4j issue 105.
