# DTM lookup by root: branch `dtm-lookup-by-root`

Commit `37cd9928`, on branch `dtm-lookup-by-root`, from `origin/Plutext_Java11_Repackaged_Docx4j`. Not pushed.

## The problem

docx4j's XSL-FO route converted one real-world docx of 51,286 runs in 275 s; its visitor route takes 13 s.
The time grew close to the square of the number of runs.

Every DOM fragment an extension function returns gets a `DOM2DTM` of its own, and none is released before the
transform ends: that docx made 84,312 of them. To find a returned node's DTM,
`DTMManagerDefault.getDTMHandleFromNode` asked every DTM made so far, so each call cost more than the last.
`getFirstFreeDTMID` also searched from 1 every time.

## The change

In `xalan-interpretive`, `DTMManagerDefault`:

- **Lookup:** to find a DOM node's DTM, the manager now looks only at DTMs rooted at the node or one of its
  ancestors, kept in a map by root node. Before, it asked every DTM made so far. A DTM can only hold a node it is
  rooted above, so the answer is the same. When more than one DTM qualifies, they are still tried in DTM id order,
  as the old loop did.
- **Index upkeep:** a DTM is added to the map in `addDTM` and removed in `release`. One whose id has been taken over
  without a release is skipped, as the old loop would have skipped it.
- **Free ids:** `getFirstFreeDTMID` now starts where it last stopped, or at the lowest id freed since, instead of at
  1 every time.
- **Build:** JUnit 4.13.2 is added as a test dependency to the module's pom. The module had no tests before.

## The test

`DTMManagerDefaultLookupTest`, 5 tests.

Four check the lookup's results:

- a node or attribute is found in its document's DTM;
- a node held by both a whole-document DTM and a subtree DTM is found in whichever was registered first, in both
  orders;
- a new fragment gets exactly one DTM;
- a released DTM is no longer found, and its id is reused.

One times a run-heavy document. It is shaped like a docx's document part (paragraphs of ten runs, each with
properties and text). An extension function returns a new fragment for every run, as docx4j's FO functions do. It
times 8,000 runs against 32,000 and fails if 4× the runs take 8× the time or more.

| Xalan | 4× the runs took | result |
|---|---|---|
| released 11.0.0 | 15.6× the time (quadratic) | fails, after about 25 s |
| this branch | 3.8 to 4.2× | passes, about 5.7 s under Maven |

All 5 pass under Maven:

```
mvn test -pl xalan-interpretive -am -Dtest=DTMManagerDefaultLookupTest -Dsurefire.failIfNoSpecifiedTests=false
```

The four lookup checks pass on the old code as well, as they should, since the results haven't changed.

## Check through docx4j

40 real-world documents converted by docx4j's XSLT route, once with the released Xalan and once with this
branch's classes:

- 39 produce identical FO, apart from the random temp-file names of extracted images.
- The 40th fails to load in docx4j with either Xalan (`Failed to getPart`), so it couldn't be compared.
- The slow document went from 247 s to 37 s, and the other 38 documents together from 104 s to 61 s.

## To reach docx4j users

This needs a new `xalan-interpretive` release (the pom says 11.0.1-SNAPSHOT) and a docx4j dependency bump.
Only users who force the XSLT route on very large documents are affected, since docx4j defaults to its visitor
route.
