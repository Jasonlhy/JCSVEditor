# JCSVEditor — Architecture & Performance Optimization Knowledge Base

> **Document Purpose**: Internal architecture record and performance engineering knowledge base for **JCSVEditor** (`v1.2.0+`). Captures system design, architectural decision records (ADRs), 3,000,000-row optimization techniques, measured benchmarks, and future scaling paths.

---

## 1. Executive Summary

**JCSVEditor** is a lightweight, zero-Hadoop Java 17+ Swing desktop viewer, editor, and VS Code Data Wrangler-style data explorer for **CSV** (`.csv`), **Plain Text** (`.txt`), and **Apache Parquet** (`.parquet`) files.

| Dimension | Specification |
| --- | --- |
| **Runtime Target** | Java 17+ bytecode (`--release 17`), verified on JDK 17 & JDK 21; embedded Temurin JRE 21 in standalone releases |
| **Supported Formats** | CSV (read/write, RFC 4180, UTF-8/BOM/GBK/Big5/UTF-16), Plain Text (read/write), Apache Parquet (read-only + export to CSV) |
| **Scale Target** | Up to **3,000,000 rows** in memory with automatic **Fast Mode** above **50,000 rows** and `-Xmx8g` release heap |
| **Analytics & Query** | Data Wrangler column profiles (histograms, top values, stats), Parquet Metadata/Schema inspection, read-only H2 ANSI SQL with live field-name autocompletion |
| **Distribution** | Windows x64 (`with-jre` `.zip`, `no-jre` `.zip`), macOS Intel & Apple Silicon via Rosetta 2 (`with-jre` `.dmg`, `no-jre` `.zip`), cross-platform uber-JAR |

---

## 2. System Architecture

### 2.1 Layered Package Architecture

JCSVEditor enforces a strict unidirectional dependency model: **domain models, parsers, I/O, analytics, and SQL execution are completely decoupled from Swing UI dialogs** so every core subsystem is fast and deterministically unit-tested headlessly (`-Djava.awt.headless=true`).

```mermaid
flowchart TB
    Main["jcsveditor.Main<br/>(FlatLaf Init & CLI Args)"] --> View

    subgraph View["jcsveditor.view (Swing UI & Data Wrangler Workspace)"]
        MainFrame["MainFrame<br/>(Menus, Toolbar, Status, Theme)"]
        Sidebar["SidebarPanel<br/>(FileExplorerPanel, OpenFilesPanel)"]
        Content["ContentPanel<br/>(Tab & InternalFrame Modes)"]
        Workspace["TabularWorkspacePanel<br/>(Filter, Header Toggle, Split Layout)"]
        Grid["CSVTable + CSVTableModel<br/>+ RowNumberHeader + WranglerHeaderRenderer"]
        Inspector["InspectorPanel + DistributionChartPanel<br/>(Summary, Schema, Parquet Metadata)"]
        QueryBar["QueryBarPanel<br/>(SQL Editor + Live Autocomplete Popup)"]
        Ops["TableOperations"]
        MainFrame --> Sidebar
        MainFrame --> Content
        MainFrame --> Ops
        Content --> Workspace
        Workspace --> Grid
        Workspace --> Inspector
        Workspace --> QueryBar
    end

    subgraph Core["Headless Core Services (Zero Swing Dialogs)"]
        IO["jcsveditor.io<br/>DocumentIO, CsvFileIO, CsvHeaderDetector,<br/>ParquetFileIO, ParquetValueFormatter,<br/>LocalCompressionCodecFactory, StringPool,<br/>TableCopyFormatter, TextFileIO"]
        Parser["jcsveditor.parser<br/>CSVTokenizer, CSVParser, CSVParseException"]
        Analytics["jcsveditor.analytics<br/>DataProfiler, DatasetProfile, ColumnProfile"]
        Query["jcsveditor.query<br/>TabularQueryEngine, SqlCompletionEngine,<br/>QueryResult, QueryException"]
    end

    subgraph Model["jcsveditor.model (Pure Domain Models & Event Store)"]
        Data["TabularData (String[][] grid)<br/>ColumnSchema, ParquetMetadataInfo, RowGroupInfo"]
        Store["DocumentStore, OpenDocument, DocumentType,<br/>DocumentEvent, DocumentStoreListener"]
    end

    View --> IO
    View --> Analytics
    View --> Query
    View --> Model
    IO --> Parser
    IO --> Model
    Analytics --> Model
    Query --> Analytics
    Query --> IO
    Query --> Model
```

### 2.2 Package & Responsibility Map

| Package | Responsibility | Key Classes |
| --- | --- | --- |
| `jcsveditor` | Application bootstrap, FlatLaf Light/Dark setup, CLI file arguments | `Main` |
| `jcsveditor.model` | Pure domain models and typed pub/sub document store | `TabularData`, `ColumnSchema`, `ParquetMetadataInfo`, `RowGroupInfo`, `DocumentType`, `OpenDocument`, `DocumentStore`, `DocumentEvent`, `DocumentStoreListener` |
| `jcsveditor.parser` | Streaming RFC 4180 CSV lexer and parser (multiline quotes, CRLF/LF/CR) | `CSVTokenizer`, `CSVParser`, `CSVParseException` |
| `jcsveditor.io` | Format facade, CSV read/write, heuristic header detection, zero-Hadoop Parquet reader, compression codecs, per-column string pool, clipboard formatters | `DocumentIO`, `CsvFileIO`, `CsvHeaderDetector`, `ParquetFileIO`, `ParquetValueFormatter`, `LocalCompressionCodecFactory`, `StringPool`, `TableCopyFormatter`, `TextFileIO` |
| `jcsveditor.analytics` | Data Wrangler column profiling, type inference, numeric stats (min/max/mean/median/stddev), histograms, top-K frequencies | `DataProfiler`, `DatasetProfile`, `ColumnProfile` |
| `jcsveditor.query` | Read-only ephemeral in-memory H2 ANSI SQL execution + context-aware field/table/function/keyword autocompletion | `TabularQueryEngine`, `SqlCompletionEngine`, `QueryResult`, `QueryException` |
| `jcsveditor.view` | Modular Swing UI, Data Wrangler workspace, Fast Mode grid, Inspector tabs, SQL query bar, copy/navigation actions | `MainFrame`, `ContentPanel`, `TabularWorkspacePanel`, `CSVTable`, `CSVTableModel`, `RowNumberHeader`, `WranglerHeaderRenderer`, `InspectorPanel`, `DistributionChartPanel`, `QueryBarPanel`, `SidebarPanel`, `FileExplorerPanel`, `OpenFilesPanel`, `TableOperations`, `AboutDialog`, `IconLoader` |

### 2.3 Core Data & Execution Flows

#### File Load & Zero-Hadoop Parquet Pipeline
```mermaid
sequenceDiagram
    participant UI as MainFrame / ContentPanel
    participant Store as DocumentStore
    participant IO as DocumentIO
    participant Reader as CsvFileIO / ParquetFileIO
    participant Pool as StringPool (Per-Column)
    participant Grid as TabularWorkspacePanel

    UI->>Store: addExistingFile(path, charset)
    Store-->>UI: DocumentEvent.ADDED
    UI->>IO: readTabular(path, type, charset)
    IO->>Reader: read(path, DEFAULT_MAX_ROWS=3_000_000)
    Note over Reader: CSV: 64KB BufferedReader + CsvHeaderDetector<br/>Parquet: LocalInputFile + LocalCompressionCodecFactory
    loop Each Row (up to 3,000,000)
        Reader->>Pool: deduplicate(colIndex, value)
        Pool-->>Reader: canonical String reference
    end
    Reader-->>IO: TabularData.ofOwned(String[][], schemas, metadata, truncated)
    IO-->>UI: TabularData (zero-copy)
    UI->>Grid: create TabularWorkspacePanel (adopts rawCells)
    Grid->>Grid: rowCount > 50,000 ? Fast Mode + 50k Sampled Profile : Rich Mode
```

#### Read-Only SQL Query Pipeline
1. User types SQL (or bare `WHERE` shorthand like `salary > 120000 AND active = true`) in `QueryBarPanel`.
2. `SqlCompletionEngine` inspects caret context (`FROM`/`JOIN` → table names; `SELECT`/`WHERE`/`GROUP BY`/`ORDER BY` → columns + types, functions, keywords) and renders a live popup.
3. `TabularQueryEngine.execute(...)` validates the query against strict read-only guards:
   - Rejects multi-statement batches (`;` outside string literals).
   - Rejects DDL/DML keywords (`DROP`, `DELETE`, `UPDATE`, `INSERT`, `ALTER`, `CREATE`, `MERGE`, `TRUNCATE`, `CALL`, `GRANT`, `REVOKE`).
   - Rejects H2 filesystem/system functions (`CSVREAD`, `CSVWRITE`, `FILE_READ`, `FILE_WRITE`, `LINK_SCHEMA`, `RUNSCRIPT`, `SCRIPT`, `BACKUP`).
4. Creates an isolated private ephemeral H2 in-memory database (`jdbc:h2:mem:;DATABASE_TO_UPPER=false;CASE_INSENSITIVE_IDENTIFIERS=TRUE`), populates table `data` (plus a view aliased to the sanitized filename) in 5,000-row JDBC batches, executes the query, deduplicates results with `StringPool`, and returns a `QueryResult` that updates the grid and re-profiles columns live.

### 2.4 Key Architectural Decision Records (ADRs)

| # | Decision | Rationale & Trade-offs |
| --- | --- | --- |
| **ADR-1** | **Zero-Hadoop Parquet Runtime** | `parquet-hadoop` 1.x references Hadoop types in bytecode signatures, but full Hadoop runtime jars break on Windows (`winutils.exe`) and Java 17+ (`Subject.getSubject` / security manager changes) and bloat the app by > 100 MB. JCSVEditor excludes all transitive Hadoop deps (`*:*`) in `pom.xml` and uses `LocalInputFile` + `PlainParquetConfiguration` + custom `LocalCompressionCodecFactory` (`SNAPPY`, `GZIP`, `ZSTD`, `LZ4`, `LZ4_RAW`, `UNCOMPRESSED`) with `withUseHadoopVectoredIo(false)`. |
| **ADR-2** | **Embedded H2 for SQL + Zstd-JNI for Parquet** | H2 (MPL 2.0 / EPL 1.0) is a ~2.5 MB pure-Java SQL engine requiring zero external server processes. Zstd-JNI (BSD 2-Clause) is required because ZSTD is the default Parquet compression in modern Spark, DuckDB, Polars, and PyArrow pipelines. All bundled libraries + Eclipse Temurin JRE 21 (GPLv2 + Classpath Exception) are free for commercial use. |
| **ADR-3** | **Typed `DocumentStore` Replacing `java.util.Observable`** | `java.util.Observable`/`Observer` are deprecated since Java 9. A typed `DocumentStore` + `DocumentEvent` + `DocumentStoreListener` eliminates unchecked casts and compiles cleanly under `-Xlint:all`. |
| **ADR-4** | **Strict Compiler Cleanliness (`--release 17`, `-Xlint:all`, `final` Swing classes)** | Prevents accidental use of JDK 21-only APIs, deprecated methods, or `this-escape` warnings on Swing subclasses. |
| **ADR-5** | **macOS Standalone DMG Built on `macos-15-intel` + Ad-Hoc Deep Sign** | Avoids GitHub Actions `macos-latest` ARM64 runner queue timeouts while running natively on Intel Macs and seamlessly on Apple Silicon (M1–M4) via Rosetta 2; deep ad-hoc `codesign` satisfies macOS code-signature integrity verification. All JNI libraries (`flatlaf`, `snappy-java`, `zstd-jni`) bundle `x86_64` dylibs. |

---

## 3. Performance Optimization Knowledge Base

### 3.1 Baseline Bottlenecks Identified

Before optimization, loading large tabular files failed or froze the desktop UI due to six compounding bottlenecks:

1. **Triple Memory Multiplication**: `CSVParser` built `ArrayList<ArrayList<String>>` → `TabularData` copied into immutable `List<List<String>>` → `CSVTableModel` cloned again into `ArrayList<ArrayList<String>>`. A 1M-row file created ~3x peak object overhead and triggered GC thrashing.
2. **Duplicate Categorical Strings**: Repeated values (`"Engineering"`, `"true"`, `"USD"`, `"2026-01-15"`) were allocated as millions of distinct `String` objects on the heap.
3. **Heavy Swing Cell Renderer**: Rendering cells with `JScrollPane` + `JTextArea` + per-cell italic/color null styling caused laggy scrolling on large grids.
4. **Live `TableRowSorter` on Swing EDT**: Installing a `TableRowSorter` on 1M–3M rows forces Swing to allocate and sort a multi-million-element index map on the UI thread, freezing the window on load and on every filter keystroke.
5. **Full-Scan Column Profiling**: Computing distinct counts, medians, and histograms across every row took seconds per refresh or column edit.
6. **Whole-File `StringBuilder` on CSV Save**: Concatenating an entire multi-million-row CSV into a single `String` before writing doubled heap requirements during export/save.

---

### 3.2 Seven Performance Optimizations Implemented

#### Optimization 1: Compact Zero-Copy `String[][]` Grid Storage
- **Where**: `TabularData.java`, `CSVTableModel.java`
- **Technique**:
  - Replaced `TabularData`'s nested `List<List<String>>` backing store with a flat `String[][] cells` array (`DEFAULT_MAX_ROWS = 3_000_000`).
  - Added `TabularData.ofOwned(...)` so `CsvFileIO`, `ParquetFileIO`, and `TabularQueryEngine` transfer ownership of pre-normalized `String[][]` arrays with **zero array copying**.
  - Added direct `cellAt(int row, int col)` access and a zero-copy `AbstractList` view for backwards-compatible `rows()` iteration.
  - Updated `CSVTableModel` to adopt `data.rawCells()` directly without cloning whenever a table is read-only (Parquet) or exceeds `50,000` rows.
- **Impact**: Cuts peak heap usage by **~60–65%** and removes two full-dataset copy passes during file open.

#### Optimization 2: Per-Column Bounded String Deduplication with Saturation Short-Circuit
- **Where**: `StringPool.java`, `CSVParser.java`, `ParquetFileIO.java`, `TabularQueryEngine.java`
- **Technique**:
  - Each file read instantiates a scoped `StringPool` with **independent per-column `HashMap<String, String>` caches** (`MAX_ENTRIES_PER_COLUMN = 65_536`, `MAX_TOTAL_ENTRIES = 524_288`, `MAX_STRING_LENGTH = 64`).
  - When a high-cardinality column (e.g., `order_id` or `timestamp` with 3,000,000 unique values) reaches 65,536 distinct entries, that column marks itself `saturated = true` and **immediately sets `col.cache = null`** to release its map and skip hashing for the remaining 2.93M rows.
  - Meanwhile, low-cardinality categorical columns (`department`, `region`, `status`, `currency`, booleans) remain **100% deduplicated** across all 3,000,000 rows.
  - Because `StringPool` is local to a single read (unlike `String.intern()`), the pool itself is immediately eligible for GC once loading finishes.
- **Impact**: Eliminates millions of duplicate `String` + `byte[]` allocations and avoids wasted hash lookups on unique ID columns.

#### Optimization 3: Streaming Buffered I/O & Pre-Sized Reads
- **Where**: `CSVTokenizer.java`, `CSVParser.java`, `CsvFileIO.java`, `ParquetFileIO.java`
- **Technique**:
  - `CSVTokenizer` wraps input streams in a **64 KB `BufferedReader`** (8x larger than Java's default 8 KB buffer) to reduce syscall frequency on multi-hundred-MB CSV files.
  - `CSVParser` reuses a single `StringBuilder` and `ArrayList<String>` row buffer across all rows, emits compact `String[]` rows directly, and stops immediately at `maxRows` with `isTruncated()` tracking.
  - `CsvFileIO.write(...)` streams escaped cells directly into a `BufferedWriter` row-by-row instead of building a giant in-memory `String`.
  - `ParquetFileIO.read(...)` reads total row count from the Parquet footer first and pre-sizes `ArrayList<String[]>` to `Math.min(metadata.totalRows(), maxRows)`, preventing repeated array doubling/copying across 3M rows.
- **Impact**: Eliminates intermediate `ArrayList` resizing churn and keeps CSV saves O(1) extra memory.

#### Optimization 4: Automatic Fast Mode Rendering (`> 50,000` Rows)
- **Where**: `CSVTable.java` (`LARGE_DATASET_THRESHOLD = 50_000`)
- **Technique**:
  - Tables with ≤ 50,000 rows use `RichCellRenderer` (multiline text support, muted italic `null` rendering, 30 px row height).
  - Tables with **> 50,000 rows** automatically switch to **Fast Mode**:
    - Installs `FastCellRenderer`, a lightweight single-line `DefaultTableCellRenderer` (`JLabel`) with fixed **24 px** row height and zero per-cell syntax/null formatting overhead.
    - Because Swing's `JTable` virtualizes rendering to only the ~30–50 rows visible in the `JViewport`, fixed row height + single-line `JLabel` keeps 60 FPS scrolling even at 3,000,000 rows (`3,000,000 × 24 px = 72,000,000 px`, well within Swing's 32-bit `Integer.MAX_VALUE` coordinate limit).
- **Impact**: Eliminates rendering jank and GC pressure during rapid vertical/horizontal scrolling.

#### Optimization 5: EDT Protection — Disabling Live `TableRowSorter`, On-Enter Filtering, `Ctrl+G`, & Copy Guard
- **Where**: `TabularWorkspacePanel.java`, `CSVTable.java`, `MainFrame.java`
- **Technique**:
  - Above `50,000` rows, `TabularWorkspacePanel.installSorterIfSmall(...)` intentionally skips installing Swing's `TableRowSorter`, preventing multi-second EDT freezes on open and on every search keystroke.
  - Quick Filter switches from keystroke-by-keystroke regex filtering to **on-`Enter` fast linear scanning**, building a compact read-only filtered `CSVTableModel` (while keeping the original dataset untouched and guarding edits via `TableOperations`).
  - Added **Edit → Go to Row… (`Ctrl+G`)** (`CSVTable.scrollToRow`) so users can jump straight to any row (e.g., row 2,500,000) instead of dragging a coarse scrollbar (~70,000 rows/px at 3M rows).
  - Added a **200,000-cell clipboard confirmation guard** (`CSVTable.confirmLargeCopy`) so accidental `Ctrl+A` → `Ctrl+C` or `Copy Column Values` does not silently allocate a multi-hundred-MB clipboard string.
- **Impact**: Keeps the Swing Event Dispatch Thread responsive and protects users from accidental memory spikes.

#### Optimization 6: Deterministic Stride-Sampled Data Wrangler Profiling
- **Where**: `DataProfiler.java`, `DatasetProfile.java`, `InspectorPanel.java`
- **Technique**:
  - Below `MAX_EXACT_PROFILE_ROWS = 50_000`, `DataProfiler` scans 100% of rows exactly.
  - Above `50,000` rows, `DataProfiler.buildSampleIndices(rows)` generates **50,000 evenly spaced row indices across the full dataset** (capturing distribution shifts from beginning, middle, and end rather than just the first 50k rows) and reads directly via `data.cellAt(r, colIdx)`.
  - `DatasetProfile` records `sampled = true` and `sampledRowCount = 50_000`, which `InspectorPanel` surfaces transparently as `(50,000 sampled)` in the Summary view.
- **Impact**: Caps profiling complexity at **O(50,000 × cols)** (< 50 ms even on 3,000,000 rows) while preserving representative histograms, quantiles, and missing-rate estimates.

#### Optimization 7: Batched SQL Execution & Right-Sized JVM Heap (`-Xmx8g`)
- **Where**: `TabularQueryEngine.java`, `.github/workflows/release.yml`, `packaging/windows/JCSVEditor.bat`, `packaging/macos/JCSVEditor.command`, `pom.xml`
- **Technique**:
  - `TabularQueryEngine` disables auto-commit during table load, inserts rows via `PreparedStatement.addBatch()` in **5,000-row batches** using direct `source.cellAt(r, c)` reads, and deduplicates output rows with per-column `StringPool`.
  - Release installers (`jpackage` `--java-options "-Xmx8g"`) and no-JRE launchers (`JCSVEditor.bat`, `JCSVEditor.command`) allocate up to **8 GB max heap** (`-Xmx8g`; note JVM only commits RAM actually needed, so small files still use minimal resident memory).
  - Maven Surefire tests run with `-Djava.awt.headless=true -Xmx6g` so full 3,000,000-row CSV & Parquet tests execute reliably in CI.

---

### 3.3 Memory Footprint & Verified Benchmarks

#### Estimated Heap Budget (`String[][]` + Per-Column `StringPool`)

| Dataset Shape | Row Array Overhead (`String[][]`) | Categorical Columns (Pooled) | Unique / High-Cardinality Columns | Total Live Heap (Approx.) |
| --- | --- | --- | --- | --- |
| **1M rows × 4 cols** (1 unique, 3 categorical) | ~36 MB | < 1 MB | ~55 MB | **~95 MB** |
| **3M rows × 4 cols** (1 unique, 3 categorical) | ~108 MB | < 1 MB | ~165 MB | **~275 MB** |
| **3M rows × 10 cols** (3 unique, 7 categorical) | ~180 MB | ~2 MB | ~500–650 MB | **~0.7–0.9 GB** |
| **3M rows × 30 cols** (10 unique, 20 categorical) | ~420 MB | ~10 MB | ~1.8–2.5 GB | **~2.3–3.0 GB** (fits comfortably in `-Xmx8g`, leaving headroom for H2 SQL) |

#### Verified Automated Integration Benchmarks (`LargeDatasetTest`, JDK 21)

| Test Case | Operations Included | Elapsed Time |
| --- | --- | --- |
| **1,000,000-row CSV + 1,000,000-row SNAPPY Parquet** (10 row groups) | Generate both files on disk + full load + header detection + sampled profiling + Fast Mode `CSVTable` mount + truncation check | **6.3 s** total |
| **3,000,000-row CSV + 3,000,000-row SNAPPY Parquet** (12 row groups) | Generate both files on disk + full load + per-column `StringPool` identity verification (`assertSame`) + sampled profiling + Fast Mode `CSVTable` + `scrollToRow(2_500_000)` + truncation check | **19.9 s** total |

---

### 3.4 Operational Tuning & Constants Reference

| Constant | Location | Current Value | Purpose |
| --- | --- | --- | --- |
| `TabularData.DEFAULT_MAX_ROWS` | `jcsveditor.model.TabularData` | `3_000_000` | Maximum rows loaded into memory by default |
| `CSVTable.LARGE_DATASET_THRESHOLD` | `jcsveditor.view.CSVTable` | `50_000` | Threshold triggering Fast Mode renderer & disabled live `TableRowSorter` |
| `DataProfiler.MAX_EXACT_PROFILE_ROWS` | `jcsveditor.analytics.DataProfiler` | `50_000` | Row threshold above which deterministic stride sampling is used |
| `StringPool.MAX_ENTRIES_PER_COLUMN` | `jcsveditor.io.StringPool` | `65_536` | Per-column dictionary cap before saturation short-circuit |
| `StringPool.MAX_TOTAL_ENTRIES` | `jcsveditor.io.StringPool` | `524_288` | Global entry cap across all columns during a single read |
| `CSVTable.LARGE_COPY_CELL_THRESHOLD` | `jcsveditor.view.CSVTable` | `200_000` | Cell count above which clipboard copy prompts for user confirmation |
| `TabularQueryEngine.BATCH_SIZE` | `jcsveditor.query.TabularQueryEngine` | `5_000` | JDBC batch size when populating ephemeral H2 table |
| Release JVM Heap | `release.yml`, `.bat`, `.command` | `-Xmx8g` | Maximum desktop JVM heap |

---

## 4. Future Scaling Roadmap (10M – 100M+ Rows)

If future requirements move beyond 3,000,000 rows or require low-RAM (< 512 MB) operation on wide datasets, the next evolutionary step is **Option B (Disk-Backed Virtual Architecture)**:

1. **Paged / Virtualized `TableModel` with LRU Page Cache**:
   - **Parquet**: Read only footer metadata on open (instant). Map row groups to `[startRow, endRow)` ranges and decode only the 1–3 row groups intersecting the viewport into an LRU cache (~100 MB RAM for 100M+ rows).
   - **CSV**: Build a sparse background **byte-offset index** (`long[]` every 1,000 rows = 24 KB for 3M rows, 800 KB for 100M rows) using `FileChannel`, parse visible 1,000-row pages on demand, and store user edits in a sparse `Map<Long, String[]>` overlay merged on save.
2. **Async `SwingWorker` Pipeline**:
   - Move file loading, CSV byte-offset indexing, Fast Mode filtering, and SQL execution off the Swing EDT with a progress bar and Cancel button.
3. **Out-of-Core SQL Engine**:
   - Either spill H2 to temporary disk storage (`jdbc:h2:file:<tempdir>`) streaming directly from disk, or integrate **DuckDB JDBC** (`org.duckdb:duckdb_jdbc`) to query local `.parquet` and `.csv` files directly in vectorized native C++ with near-zero JVM heap overhead.
4. **Columnar Primitive Arrays (If In-Memory Editing Is Retained)**:
   - Replace `String[][]` with typed column vectors (`long[]`, `double[]`, `int[]` dictionary codes + UTF-8 `byte[]` arena) to cut in-memory footprint by another 4–6x.
