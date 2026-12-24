# Development Guide

## Prerequisites

- **JDK 17+** (bytecode target is Java 17 via `<maven.compiler.release>17</maven.compiler.release>`)
- **Apache Maven 3.8+**

## Common Commands

| Task | Command |
| --- | --- |
| Compile (`-Xlint:all`) | `mvn compile` |
| Run unit & integration tests (headless) | `mvn test` |
| Run full build + tests + uber-JAR packaging | `mvn package` |
| Run application from packaged JAR | `java -Xmx8g -jar target/JCSVEditor.jar` |

## Package Structure

```text
src/
├── main/
│   ├── java/jcsveditor/
│   │   ├── Main.java                      # Application entry point, FlatLaf setup & CLI args
│   │   ├── model/                         # Swing-free models (TabularData, ParquetMetadataInfo, ColumnSchema, DocumentStore)
│   │   ├── parser/                        # Streaming RFC 4180 CSV tokenizer & parser
│   │   ├── io/                            # CSV, TXT, and zero-Hadoop-runtime Parquet I/O
│   │   ├── analytics/                     # Data Wrangler column profiling, numeric stats & histograms
│   │   ├── query/                         # Read-only in-memory H2 ANSI SQL query engine
│   │   └── view/                          # Modular Swing UI & Data Wrangler workspace components
│   └── resources/
│       └── icons/                         # Bundled classpath icons (lowercase filenames)
└── test/
    └── java/jcsveditor/                   # Headless JUnit 5 tests mirroring main packages
```

## Large File Architecture (Up to 3,000,000 Rows)

To load and explore CSV and Apache Parquet files up to **3,000,000 rows** smoothly on desktop JVMs (`-Xmx8g` in release packages and launcher scripts), JCSVEditor combines optimizations across five layers:

1. **Compact Zero-Copy Storage (`TabularData`, `CSVTableModel`)**:
   - `TabularData` stores cells directly in a flat `String[][]` grid (`DEFAULT_MAX_ROWS = 3_000_000`) instead of nested `List<List<String>>` collections.
   - `TabularData.ofOwned(...)` adopts pre-normalized row arrays without copying, and `CSVTableModel` adopts `data.rawCells()` directly for read-only (Parquet) or large (`> 50,000`-row) tables — eliminating the 3x heap spike of prior list-to-list-to-array conversions.
2. **Per-Column Bounded String Deduplication (`StringPool`)**:
   - Repeated categorical values (departments, status codes, booleans, dates, etc.) are deduplicated per column (up to 65,536 distinct strings of length ≤ 64 chars per column, 524,288 global cap). High-cardinality columns (like unique IDs) saturate independently and release their hash map immediately so they neither waste CPU hashing nor block deduplication on categorical columns. Unlike `String.intern()`, the pool is garbage-collected as soon as loading finishes.
3. **Streaming I/O (`CSVTokenizer`, `CSVParser`, `CsvFileIO`, `ParquetFileIO`)**:
   - CSV parsing reads through a 64 KB `BufferedReader` directly into `String[]` rows with reusable character/row buffers and stops cleanly at `maxRows` with `isTruncated()` tracking; CSV writing streams directly to a `BufferedWriter` without concatenating the full file in memory.
   - Parquet reading pre-sizes its row list from footer metadata (`Math.min(totalRows, maxRows)`), reads row groups sequentially via `LocalInputFile` + `LocalCompressionCodecFactory`, and tracks `totalRowCount` vs. loaded rows when capped.
4. **Automatic Fast Mode UI (`CSVTable`, `TabularWorkspacePanel`, `MainFrame`)**:
   - Any grid exceeding **50,000 rows** automatically enters **Fast Mode**:
     - Replaces the rich styled/multi-line `JTextArea` cell renderer with a plain single-line `DefaultTableCellRenderer` (`FastCellRenderer`, 24 px fixed row height) so scrolling stays responsive with zero per-cell syntax/null styling overhead.
     - Disables live `TableRowSorter` on the Swing EDT (which would otherwise build a 3M-entry index array and freeze on every keystroke) and runs quick filters on `Enter` into a separate filtered view.
     - Includes **Go to Row (`Ctrl+G`)** for instant jumping and a confirmation guard when copying `> 200,000` cells to the clipboard.
5. **Sampled Data Wrangler Profiling & Batched SQL (`DataProfiler`, `TabularQueryEngine`)**:
   - Above 50,000 rows, `DataProfiler` switches from full scans to deterministic **50,000-row stride sampling** via direct `cellAt(r, c)` reads, keeping column profiling under ~50 ms while clearly labeling `(50,000 sampled)` in `InspectorPanel`.
   - `TabularQueryEngine` loads rows into an ephemeral in-memory H2 table in 5,000-row JDBC batches using zero-copy `cellAt(r, c)` reads and per-column `StringPool` deduplication on query output.

## Notes for Contributors

- **Parquet I/O**: `ParquetFileIO` uses `parquet-hadoop` with `LocalInputFile`, `PlainParquetConfiguration`, and `LocalCompressionCodecFactory`. Transitive Hadoop dependencies are intentionally excluded in `pom.xml` to keep the packaged JAR small and portable across OSes and JDK 17+.
- **Testing**: All tests run with `-Djava.awt.headless=true -Xmx6g`. Keep parsing, I/O, and state logic outside Swing components so it remains fast and deterministic to test.
- **Compiler checks**: `maven-compiler-plugin` enables `-Xlint:all -Xlint:-serial`. Keep builds warning-free.
- **Architecture & Performance KB**: See [docs/ARCHITECTURE_AND_PERFORMANCE.md](docs/ARCHITECTURE_AND_PERFORMANCE.md) for system diagrams, ADRs, benchmarks, and tuning constants.
- **Agent guide**: See [AGENTS.md](AGENTS.md) for concise architecture invariants and step-by-step extension recipes.