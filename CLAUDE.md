# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

A fork of Apache Xalan-J (`xalan-j_2_7_1_maint`, with the XALANJ-2540 patch) maintained for docx4j. It differs from
upstream in three ways:

- it is a Maven multi-module build;
- it is built for Java 11 as JPMS modules;
- every class is repackaged from `org.apache.*` to `org.docx4j.org.apache.*`, so it can't collide with the JDK's
  internal Xalan or a real Apache Xalan on the classpath.

It ships to Maven Central as `org.docx4j.org.apache:xalan-*`. docx4j uses it for its XSLT route, mainly XSL-FO
output.

Only the interpretive processor is here. XSLTC is not built, although the README still lists an `xalan-xsltc`
module. `xalan-metainf` was merged into `xalan-interpretive`. `old/`, `tools/`, `samples/` and `xdocs/` are
leftovers from the Ant build and are not part of the Maven build.

## Branches

Work happens on `Plutext_Java11_Repackaged_Docx4j`, GitHub's default branch. The 11.0.0 release was cut from it,
feature branches come off it, and PRs should target it. The Java 8 line is `Plutext_Java8_Repackaged_Docx4j`.

`Plutext_Java11` is an abandoned early Java 11 attempt (February 2019) that still uses `org.apache.*` packages and
builds XSLTC. `Bxalan-j_2_2L` is an old Apache branch. Neither is a PR base. An older clone's `origin/HEAD` may still
point at `Bxalan-j_2_2L`; `git remote set-head origin --auto` fixes it.

## Build and test

```
mvn clean install                      # whole reactor; also builds javadoc jars (Maven Central requires them)
mvn test -pl xalan-interpretive -am    # interpretive module and the serializer it depends on
mvn test -pl xalan-interpretive -am -Dtest=DTMManagerDefaultLookupTest -Dsurefire.failIfNoSpecifiedTests=false
```

- **JDK:** The README says to build with Java 12, because Java 11's javadoc fails on slf4j's multi-release jar
  (JDK-8222309). A newer JDK also works: the full build passes on JDK 21. The javadoc plugin needs `JAVA_HOME` set
  (`/usr/lib/jvm/java-21-openjdk` here), so set it for anything that runs `package` or later.
- **Target:** The compiler uses `<release>11</release>`, and the enforcer fails the build on any dependency
  bytecode newer than Java 11. Don't use APIs added after Java 11.
- **Tests:** The JUnit 4 tests are `EncodingInfoTest` and `EncodingsTest` in `xalan-serializer` (`EncodingInfoTest`
  compares `EncodingInfo` with `ChainedEncodingInfo`, a test-only copy of the implementation before 11.0.2), and
  `DTMManagerDefaultLookupTest`, `CachedXPathAPITest`, `compiler.NamespaceURITokenTest`,
  `transformer.DistinctCharactersSerializationTest` and `transformer.OutputEncodingTest` in `xalan-interpretive`. The conformance suite lives in a separate repo, https://github.com/plutext/xalan-test.
- **Publishing:** releases use docx4j's mechanism: `nexus-staging-maven-plugin` against the Central Portal's OSSRH
  Staging API, run as `mvn clean deploy -P release`. README.md's "Release" section has the steps. A deploy publishes
  (and a `-SNAPSHOT` deploy goes straight to the Central Portal's snapshot repository), so never run `deploy` without
  the user asking. The staging plugin also contacts the server before staging anything locally, even with
  `-DskipRemoteStaging=true`, so a dry run has to point `nexusUrl` and the snapshot URL somewhere dead, in a scratch
  copy.
- **Searching:** Root `target/checkout/` (left by the release plugin) and `*/target/apidocs/src` hold copies of the
  sources. Leave them out of searches and edits.

## Modules

- **`xalan-serializer`:** `org.docx4j.org.apache.xml.serializer`. Its JPMS module is `docx4j_xalan_serializer`.
- **`xalan-interpretive`:** the `xalan`, `xpath` and `xml.{dtm,utils,res}` packages. Its JPMS module is
  `docx4j_xalan_interpretive`, which requires the serializer. `org.apache.xml` and `org.apache.xpath` can't be split
  into their own module, because they still depend on `xalan` classes (for example, extension functions called
  from XPath).
- **`xalan-bundled-jar`:** not in the reactor, and nothing uses it. Its shaded jar was never published, and it
  carried `xalan-interpretive`'s module descriptor plus slf4j-api. If it is ever restored, don't keep it out of a
  release with `skipNexusStagingDeployMojo`: the staging plugin uploads from the reactor's last module, which it
  would be, so a skip there uploads nothing.
  Its `module-info.java` sits loose in the module root and isn't compiled by the pom.
- **`xalan-interpretive-xerces`:** not in the reactor. It holds `IncrementalSAXSource_Xerces`, moved out so that
  Xerces isn't needed on the module path ("package org.w3c.dom is accessible from more than one module"). Xerces
  remains an optional dependency of `xalan-interpretive` only for `org.w3c.dom.xpath` under Java 8.

## Rules that span files

- **Exports:** Each module's `src/main/java/module-info.java` lists its exported packages one by one. A new package
  needs an `exports` line, or consumers can't see it.
- **Class names in strings:** Classes are often loaded by name, so names in strings must be the repackaged ones
  (`org.docx4j.org.apache...`). That covers `xalan-interpretive/src/main/resources/META-INF/services/*`
  (TransformerFactory, XPathFactory, DTMManager) and the factory and lookup constants in code. The one deliberate
  exception is `ExtensionHandlerGeneral.DEFAULT_BSF_MANAGER`, which names the real Apache `org.apache.bsf.BSFManager`.
  Its property name is still the repackaged one.
- **Resources:** `.properties` files sit next to the Java sources in `src/main/java`, and the poms include them as
  resources.
- **Logging:** Logging is slf4j-api `1.8.0-beta4`, the same version docx4j uses. Keep the two in step.

## Architecture (interpretive processor)

1. **Compile:** `xalan.processor.TransformerFactoryImpl` is the JAXP entry point. It parses a stylesheet with
   `StylesheetHandler` and the `Processor*` classes into a `xalan.templates.StylesheetRoot`, a tree of
   `ElemTemplateElement`s.
2. **XPath:** Each XPath expression is compiled by `xpath.compiler` into a tree of `xpath.Expression` objects. These
   come from the `axes`, `patterns`, `functions` and `operations` packages, and their results are `xpath.objects.XObject`s.
3. **Run:** `xalan.transformer.TransformerImpl` walks the templates against the source tree and writes output
   through the serializer.
4. **DTM (`xml.dtm`):** Source trees are DTMs, which represent every node as an `int` handle. `DTMManagerDefault`
   gives out DTM ids. A handle's high bits are the DTM id and its low `IDENT_DTM_NODE_BITS` are the node index.
   `DOM2DTM` wraps a DOM, `SAX2DTM` is built from SAX, and `SAX2RTFDTM` holds result tree fragments.
5. **DTM id bits:** `IDENT_DTM_NODE_BITS` is 10 here, not upstream's 16. docx4j changed it to raise the number of
   DTM ids (it was hitting "No more DTM IDs are available"). A DTM larger than 1024 nodes claims extra ids.
6. **Extension functions:** These are in `xalan.extensions`. docx4j's FO conversion calls Java extension functions
   that return DOM fragments, and each fragment gets its own `DOM2DTM`, which lives until the transform ends.
   `DTMManagerDefault` therefore has to scale to tens of thousands of DTMs. The `dtm-lookup-by-root` work (see
   `docs/dtm-lookup-by-root.md`) replaced a linear scan over all DTMs with a lookup by root node.
