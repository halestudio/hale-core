# Table export of target types without instances (ING-5592)

## Intent

Since 7.0.0 (SQLite instance store), XLS/XLSX and CSV export fails with a
`NullPointerException` as soon as an exported type has no instances. Before
7.0.0, Excel export wrote an empty sheet (header only) for such types, and CSV
export wrote no bytes for them. This blocks customer exports
in hale»connect (WGS-3877, Voerendaal). Restore the pre-7.0.0 behaviour with a
clean fix in hale-core, released through the usual chain
(hale-core → hale-cli → hc-transformer).

## Cause

- `XLSInstanceWriter` and `CSVInstanceWriter` select each exported type with a
  `TypeFilter`. On the SQLite store this fans out, and a type absent from the
  store resolves to `EmptyInstanceCollection.INSTANCE`
  (`FilteredInstanceCollection.applyFilter`).
- `EmptyInstanceCollection`'s iterator returns `null` from `next()` instead of
  throwing `NoSuchElementException`.
- Both writers call `next()` first and detect "no instances" only by catching
  `NoSuchElementException`; with `null` they proceed and fail
  (`XLSInstanceWriter.addSheetByQName`, `CSVInstanceWriter.addCSVFileByQName`).
- Existing writer tests use `DefaultInstanceCollection`, which has no fan-out,
  so they never reach `EmptyInstanceCollection`.

## Goals

- `EmptyInstanceCollection`'s iterator honours the `Iterator` contract:
  `next()` throws `NoSuchElementException`.
- XLS/XLSX export of a type without instances writes an empty sheet with the
  header row (unless `ignoreEmptyFeaturetypes` is set), as before 7.0.0.
- CSV export of a type without instances succeeds and writes no header or data
  bytes for that type, as before 7.0.0. The output file or stream is still
  opened, so a single-type export yields an empty file; no promise of file
  suppression.
- Tests cover the SQLite store path that production uses.

## Non-goals

- No workaround in hc-transformer.
- No audit of other `InstanceIterator` implementations or other callers that
  rely on `next()` throwing (can be a follow-up).
- No change to the writers' output for types with instances.
- No handling of decode failures *after* the first readable instance. Both
  writers' main loops still call `next()` after `hasNext()`; if all trailing
  rows are unreadable, XLS skips header writing and sheet finalisation and CSV
  fails before copying the temporary data to the output. Follow-up if needed.

## Constraints

- The SQLite store's `hasNext()` only checks that another row exists; `next()`
  may still throw `NoSuchElementException` if all remaining rows cannot be
  decoded (`StoreInstanceCollection`). The writers must therefore **not** rely
  on `hasNext()` alone.

## Approaches

- **A. Fix `EmptyInstanceCollection` and harden both writers (chosen).** Fixes
  the root cause; the writers handle empty collections and collections with no
  readable first instance through one explicit empty-type branch.
- B. Fix only `EmptyInstanceCollection`. Would resolve this regression on its
  own: relying on `NoSuchElementException` to detect exhaustion is valid. The
  writer change in A is a reasonable defensive improvement on top, though it
  cannot protect against arbitrary non-conforming iterators.
- C. Fix only the writers. Leaves `EmptyInstanceCollection` violating the
  `Iterator` contract for every other caller.

## Design

1. `EmptyInstanceCollection`: iterator `next()` throws
   `NoSuchElementException`.
2. `XLSInstanceWriter.addSheetByQName` and `CSVInstanceWriter.addCSVFileByQName`:
   treat "no first instance" uniformly — `!hasNext()` **or** a
   `NoSuchElementException` from the first `next()` both lead to the existing
   empty-type handling (empty sheet with header for XLS, early return for CSV).
3. Tests:
   - Contract test for `EmptyInstanceCollection` (`hasNext()` false, `next()`
     throws).
   - Writer tests against the SQLite store (test dependency on
     `eu.esdihumboldt.hale.common.instance.store.sqlite`). The fixture stores
     instances of type A only; type B has never been stored, so it has no
     fan-out entry (reproduces the production path). Acceptance matrix:
     - XLS **and** XLSX, exporting B: a sheet named after B with the schema
       headers and no data rows.
     - XLS/XLSX with `ignoreEmptyFeaturetypes=true`, exporting B: no sheet for B.
     - XLS/XLSX exporting A and B together: A's sheet has its rows, B's sheet
       is empty with headers.
     - CSV with B explicitly selected: export succeeds with zero output bytes.
4. Release hale-core, then hale-cli on it, then bump `hale` and `hale-cli` in
   hc-transformer's `gradle/libs.versions.toml` and verify the Voerendaal
   export.

## Left to the builder

- Exact shape of the shared "empty type" branch in each writer.
- How the SQLite-backed test fixture is set up (reuse helpers from
  `eu.esdihumboldt.hale.common.instance.store.test` where possible).
