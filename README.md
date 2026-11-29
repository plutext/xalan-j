# Xalan for Java 11

This is Xalan (xalan-j_2_7_1_maint):

1. converted to a maven multi module project; 
2. https://issues.apache.org/jira/browse/XALANJ-2540 path applied 
3. repackaged in docx4j namespace

### Note re IncrementalSAXSource_Xerces

I moved IncrementalSAXSource_Xerces so that Xerces is not required (except for the Java 8 org.w3c.dom.xpath issue). 

This was to solve "javax.xml coming from 2 modules
	The package org.w3c.dom is accessible from more than one module: java.xml, xercesImpl" under Java 8
	
IncrementalSAXSource_Xerces is in a (currently unused) module xalan-interpretive-xerces


## Build

Using Java 12 (on arch or manjaro, that would be `sudo archlinux-java set java-12-openjdk`) and a recent mvn:

```
mvn clean
mvn install
```

## Release

Releases go to Maven Central as docx4j's do: `nexus-staging-maven-plugin`, through the Central Portal's
[OSSRH Staging API](https://central.sonatype.org/publish/publish-portal-ossrh-staging-api/).
You need the `ossrh` server (the Portal user token) in `~/.m2/settings.xml` and the gpg signing key.
Use Java 12 or later, with `JAVA_HOME` set, because the javadoc plugin needs it.

1. Set the release version as `<revision>` in the root pom, without `-SNAPSHOT`. Every pom takes its version from
   it (`${revision}`), and flatten-maven-plugin writes the actual version into the poms that are installed and
   deployed.
2. Commit, then run `mvn clean deploy -P release`. gpg asks for the passphrase.
   With `autoReleaseAfterClose`, the release is published once Central has validated it.
3. Tag the release commit `docx4j-xalan-<version>` (for example `docx4j-xalan-11.0.1`), set `<revision>` to the next
   `-SNAPSHOT` version, commit, and push the branch and the tag. (Releases up to 11.0.0 were tagged
   `xalan-parent-<version>`.)

Notes:

- **Failed deploys:** don't resume a failed deploy with `-rf`. The modules before the failure would not be uploaded.
- **Snapshots:** the same command deploys a `-SNAPSHOT` version to the Central Portal's snapshot repository. This
  needs "Enable SNAPSHOTs" on the namespace in the Portal.

## Maven Modules

* xalan-serializer
* (there is no module xalan-core containing org.apache.xml, since it depends on xpath.NodeList)
* xalan-interpretive (including xpath)
* xalan-interpretive-xerces (currently not used)
* xalan-xsltc (including java_cup.runtime)
* xalan-bundled-jar (currently not built; made a shaded jar containing serializer, interpreter and xpath)

## xalan-xsltc dependencies

The original Xalan deps are listed at https://github.com/plutext/xalan-j/blob/trunk/src/MANIFEST.MF"

* java_cup/runtime/ 0.10k 
* BCEL 5.0 rc1 (pom now uses 5.2; but 6.3 appears to work)
* regexp 1.2 (pom now uses 1.4)

These are replaced with Maven deps, except for java_cup.runtime which is now in the xalan-xsltc source tree. 
See http://www2.cs.tum.edu/projects/cup/licence.php


## Tests

See https://github.com/plutext/xalan-test
