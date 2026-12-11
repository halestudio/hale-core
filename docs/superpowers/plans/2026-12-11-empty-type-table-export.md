# Empty-Type Table Export Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** XLS/XLSX and CSV export of a type without instances works again on the SQLite instance store (empty sheet with header / zero CSV bytes), as before 7.0.0.

**Architecture:** Make `EmptyInstanceCollection`'s iterator throw `NoSuchElementException` from `next()`, and give both table writers one explicit empty-type branch reached by `!hasNext()` or by a `NoSuchElementException` from the first `next()`. Regression tests run the writers against a real `SqliteInstanceStore` that holds instances of type A only, so selecting type B goes through fan-out to `EmptyInstanceCollection` — the production path.

**Tech Stack:** Java 17 / Groovy, Gradle, JUnit 4, Apache POI, opencsv.

**Spec:** `docs/superpowers/specs/2026-12-11-empty-type-table-export-design.md`

## Global Constraints

- Work on branch `ING-5592-empty-type-table-export`; commits follow Conventional Commits with footer `ING-5592`; no `Co-authored-by`.
- Production fix commits use `fix:` (this must produce a hale-core release).
- No change to the writers' output for types with instances.
- Writers must **not** rely on `hasNext()` alone: keep handling a `NoSuchElementException` from the first `next()`.
- Decode failures *after* the first readable instance are out of scope (no changes to the writers' main loops).
- CSV: no header or data bytes for an empty type; do not change when/whether the output is opened.

## Review Focus

1. **`ignoreEmptyFeaturetypes=true` with only empty types selected** — the XLS workbook ends up with zero sheets; behaviour unchanged from before (not part of this fix). Tests use A+B with the flag instead, so the workbook stays valid. Reviewer: confirm no test relies on writing a zero-sheet workbook.
2. **Sheet name of an empty type** — comes from `selectedTypeName.getDisplayName()` (the schema type), not from an instance; pinned by `checkSheetName(sheet, "TypeB")` in Task 2.
3. **Header of an empty type** — built from the schema via `getPropertyMap(TypeDefinition, List)`; pinned by the header assertion in Task 2 (both XLS and XLSX).
4. **Populated type exported after an empty one** — an early `return` in the empty branch must not abort the whole export; pinned by the A+B test, which exports `TypeB,TypeA` (empty first).
5. **Store cleanup** — `SqliteInstanceStore.close()` deletes its directory; tests close it in `@After` so temp databases do not leak between tests.

---

## File Structure

- Modify: `common/plugins/eu.esdihumboldt.hale.common.instance/src/eu/esdihumboldt/hale/common/instance/model/ext/helper/EmptyInstanceCollection.java` — iterator contract.
- Create: `common/plugins/eu.esdihumboldt.hale.common.instance/test/eu/esdihumboldt/hale/common/instance/model/ext/helper/EmptyInstanceCollectionTest.java`
- Modify: `io/plugins/eu.esdihumboldt.hale.io.xls/src/eu/esdihumboldt/hale/io/xls/writer/XLSInstanceWriter.java` (`addSheetByQName`, ~L165-190)
- Modify: `io/plugins/eu.esdihumboldt.hale.io.xls/build.gradle` — test dependency on the SQLite store.
- Create: `io/plugins/eu.esdihumboldt.hale.io.xls/test/eu/esdihumboldt/hale/io/xls/test/writer/XLSInstanceWriterEmptyTypeTest.java`
- Modify: `io/plugins/eu.esdihumboldt.hale.io.csv/src/eu/esdihumboldt/hale/io/csv/writer/internal/CSVInstanceWriter.java` (`addCSVFileByQName`, ~L152-160)
- Modify: `io/plugins/eu.esdihumboldt.hale.io.csv/build.gradle` — test dependency on the SQLite store.
- Create: `io/plugins/eu.esdihumboldt.hale.io.csv/test/eu/esdihumboldt/hale/io/csv/writer/CSVInstanceWriterEmptyTypeTest.java`

Shared test fixture (written separately in each writer test class; two small copies beat a new shared test module):

- Schema via `SchemaBuilder`: `TypeA { name(String); count(Integer) }`, `TypeB { label(String); value(Double) }`.
- `store = new SqliteInstanceStore(DataSet.TRANSFORMED, tmpFolder.newFolder("store").toPath())`; write two `TypeA` instances (`name` "a1"/"a2", `count` 1/2) through `store.openWriter()` (`add`, then `close()`); `instances = store.getInstances(schema)`.
- `@After`: `store.close()`. `@BeforeClass`: `TestUtil.startConversionService()`. Class extends `AbstractPlatformTest`.

---

### Task 0: Branch

- [ ] **Step 1:** `git switch -c ING-5592-empty-type-table-export` in hale-core.
- [ ] **Step 2:** Commit the spec and this plan.

```bash
git add docs/superpowers/specs/2026-12-11-empty-type-table-export-design.md docs/superpowers/plans/2026-12-11-empty-type-table-export.md
git commit -m "docs: design and plan for empty-type table export" -m "ING-5592"
```

### Task 1: `EmptyInstanceCollection` honours the iterator contract

**Files:**
- Modify: `.../model/ext/helper/EmptyInstanceCollection.java` (iterator `next()`, ~L47-49)
- Test: `.../instance/test/.../model/ext/helper/EmptyInstanceCollectionTest.java`

**Interfaces:**
- Produces: `EmptyInstanceCollection.INSTANCE.iterator().next()` throws `java.util.NoSuchElementException`.

- [ ] **Step 1: Write the failing test** `EmptyInstanceCollectionTest` (JUnit 4):
  - `testHasNextIsFalse`: `assertFalse(EmptyInstanceCollection.INSTANCE.iterator().hasNext())` (close the iterator via try-with-resources).
  - `testNextThrows`: `@Test(expected = NoSuchElementException.class)`, calls `iterator().next()`.

- [ ] **Step 2: Run, expect `testNextThrows` to FAIL**

Run: `./gradlew :common:plugins:eu.esdihumboldt.hale.common.instance:test --tests '*EmptyInstanceCollectionTest'`
Expected: `testNextThrows` fails (no exception thrown).

- [ ] **Step 3:** In the anonymous `InstanceIterator`, `next()` throws `new NoSuchElementException("Empty instance collection")`.

- [ ] **Step 4: Run the test again** — Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git commit -am "fix: throw NoSuchElementException from empty instance collection iterator" -m "ING-5592"
```
(`git add` the new test file first.)

### Task 2: XLS writer handles empty types explicitly; SQLite regression tests

**Files:**
- Modify: `io/plugins/eu.esdihumboldt.hale.io.xls/build.gradle`
- Modify: `.../io/xls/writer/XLSInstanceWriter.java` (`addSheetByQName`)
- Test: `.../io/xls/test/writer/XLSInstanceWriterEmptyTypeTest.java`

**Interfaces:**
- Consumes: none from Task 1 at compile time. To prove the writer change on its own, the tests must also fail with Task 1 reverted — see Step 2.

- [ ] **Step 1: Add the test dependency** to `io.xls/build.gradle`:
  `testImplementation project(':common:plugins:eu.esdihumboldt.hale.common.instance.store.sqlite')`

- [ ] **Step 2: Write the tests** in `XLSInstanceWriterEmptyTypeTest` with the shared fixture. Helper `Workbook export(String contentTypeId, String exportTypes, boolean ignoreEmpty)`: configures `XLSInstanceWriter` like `XLSInstanceWriterTest.testWriteSimpleSchemaColOrder` (`USE_SCHEMA=true`, `SOLVE_NESTED_PROPERTIES=false`, `EXPORT_TYPE=exportTypes`, `EXPORT_IGNORE_EMPTY_FEATURETYPES=ignoreEmpty`), file target `tmpFolder.newFile(...)` with `.xls`/`.xlsx` extension, asserts `report.isSuccess()`, and opens the result with `WorkbookFactory.create(file)`. Tests, each for `eu.esdihumboldt.hale.io.xls.xls` **and** `eu.esdihumboldt.hale.io.xls.xlsx` (two test methods each, or a loop):
  - `testEmptyTypeSheet`: export `"TypeB"`, ignore=false → 1 sheet, name `"TypeB"`, row 0 cells exactly `["label", "value"]` in that order, `sheet.getLastRowNum() == 0`.
  - `testEmptyTypeIgnored`: export `"TypeB,TypeA"`, ignore=true → 1 sheet, named `"TypeA"`.
  - `testEmptyAndPopulatedType`: export `"TypeB,TypeA"`, ignore=false → 2 sheets; `"TypeB"` as in `testEmptyTypeSheet`; `"TypeA"` header `["name", "count"]` and data rows 1-2 with names `"a1"`, `"a2"`.

- [ ] **Step 3: Prove the tests reproduce the bug:** `git revert --no-commit <Task 1 commit>`, then

Run: `./gradlew :io:plugins:eu.esdihumboldt.hale.io.xls:test --tests '*XLSInstanceWriterEmptyTypeTest'`
Expected: FAIL for the tests exporting `TypeB` with ignore=false (sheet missing — the writer swallows the NPE). Then `git revert --abort` and run again → Expected: PASS (Task 1 alone fixes the regression; the writer change is defensive).

- [ ] **Step 4: Change `addSheetByQName`:** before the first `next()`, check `instanceIterator.hasNext()`; when false, or when the first `next()` throws `NoSuchElementException`, run the existing empty-sheet block (extract it into `private void addEmptySheet(TypeDefinition type, boolean ignoreEmptyFeaturetypes, List<String> headerRowStrings)` so both paths share it) and return. Leave the main loop untouched.

- [ ] **Step 5: Prove the writer change alone fixes it:** `git revert --no-commit <Task 1 commit>` (only touches `EmptyInstanceCollection.java`, so the uncommitted writer change is kept), run the Step 3 command → Expected: PASS; then `git checkout HEAD -- common/plugins/eu.esdihumboldt.hale.common.instance` to restore Task 1.

- [ ] **Step 6: Run the whole module's tests**

Run: `./gradlew :io:plugins:eu.esdihumboldt.hale.io.xls:test`
Expected: PASS (existing `XLSInstanceWriterTest` unchanged).

- [ ] **Step 7: Commit**

```bash
git add io/plugins/eu.esdihumboldt.hale.io.xls
git commit -m "fix(xls): export empty sheet when a type has no instances" -m "ING-5592"
```

### Task 3: CSV writer handles empty types explicitly; SQLite regression test

**Files:**
- Modify: `io/plugins/eu.esdihumboldt.hale.io.csv/build.gradle`
- Modify: `.../io/csv/writer/internal/CSVInstanceWriter.java` (`addCSVFileByQName`)
- Test: `.../io/csv/writer/CSVInstanceWriterEmptyTypeTest.java`

- [ ] **Step 1: Add the test dependency** to `io.csv/build.gradle`:
  `testImplementation project(':common:plugins:eu.esdihumboldt.hale.common.instance.store.sqlite')`

- [ ] **Step 2: Write the tests** with the shared fixture, configuring `CSVInstanceWriter` like `CSVInstanceWriterTest.writeCsvToFile` (separator `,`, quote `"`, escape `\`, `USE_SCHEMA=true`, `SOLVE_NESTED_PROPERTIES=false`), target a `ByteArrayOutputStream` via the supplier that `CSVInstanceWriterTest` uses:
  - `testEmptyTypeWritesNothing`: `EXPORT_TYPE="TypeB"` → `report.isSuccess()` and `out.size() == 0`.
  - `testPopulatedTypeUnchanged`: `EXPORT_TYPE="TypeA"` → success; output lines are header `name,count` (quoting as the writer does today) plus two data rows containing `a1` and `a2`.

- [ ] **Step 3: Prove the test reproduces the bug:** revert Task 1 without committing as in Task 2 Step 3, then

Run: `./gradlew :io:plugins:eu.esdihumboldt.hale.io.csv:test --tests '*CSVInstanceWriterEmptyTypeTest'`
Expected: `testEmptyTypeWritesNothing` FAILS (NPE). `git revert --abort`, run again → Expected: PASS.

- [ ] **Step 4: Change `addCSVFileByQName`:** return early when `!instanceIterator.hasNext()`, keeping the existing `NoSuchElementException` catch around the first `next()` (same outcome: return without writing). Main loop untouched.

- [ ] **Step 5: Prove the writer change alone fixes it:** as in Task 2 Step 5 (revert Task 1 without committing, run Step 3's command → PASS, restore with `git checkout HEAD -- common/plugins/eu.esdihumboldt.hale.common.instance`).

- [ ] **Step 6: Run the whole module's tests**

Run: `./gradlew :io:plugins:eu.esdihumboldt.hale.io.csv:test`
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add io/plugins/eu.esdihumboldt.hale.io.csv
git commit -m "fix(csv): skip types without instances explicitly" -m "ING-5592"
```

### Task 4: Wider check and hand-off

- [ ] **Step 1:** Run tests of the modules that use `EmptyInstanceCollection` or the SQLite store:

Run: `./gradlew :common:plugins:eu.esdihumboldt.hale.common.instance:test :common:plugins:eu.esdihumboldt.hale.common.instance.store.sqlite:test :common:plugins:eu.esdihumboldt.hale.common.headless:test`
Expected: PASS.

- [ ] **Step 2:** Push the branch and open a PR referencing ING-5592 (with the user's go-ahead).

- [ ] **Step 3 (after merge, outside this repo):** hale-core release → hale-cli release on it → bump `hale` and `hale-cli` in hc-transformer `gradle/libs.versions.toml` → verify the Voerendaal export (org 1201, dataset b9363889-f36b-4046-9c3b-44c7fa12ab45). Tracked on the ticket, not executed here.
