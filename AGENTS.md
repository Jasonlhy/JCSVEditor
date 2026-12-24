# AGENTS.md

Guide for AI coding agents and human contributors working on **JCSVEditor**.

## Project Summary

JCSVEditor is a lightweight Java Swing desktop viewer, editor, and VS Code Data Wrangler-style data explorer supporting up to **3,000,000 rows** (with automatic Fast Mode above 50,000 rows and `-Xmx8g` in release packages):
- **CSV** (`.csv`) — read and edit raw text (preserves leading zeros, supports UTF-8/GBK/Big5, handles UTF-8 BOM and multiline quoted fields), automatic first-row header detection with live toggle, cell/row copy, column profiling, instant filter/sort, and SQL querying
- **Plain Text** (`.txt`) — read and edit
- **Apache Parquet** (`.parquet`) — read-only inspection with Data Wrangler column profiles, full **Metadata** (file stats, key-value pairs, row groups), **Schema** (structured table + raw schema tree), cell/row copy, interactive **ANSI SQL Query** bar, and export to CSV

## Requirements & Commands

- **JDK**: 17 or newer (bytecode compiled with `--release 17`, verified on JDK 17 and JDK 21)
- **Build tool**: Maven 3.8+

```bash
# Compile with -Xlint:all (must produce 0 warnings)
mvn compile

# Run all JUnit 5 tests (runs headless via -Djava.awt.headless=true -Xmx6g)
mvn test

# Build runnable uber-JAR (target/JCSVEditor.jar)
mvn package

# Run the application (optionally passing files to open immediately)
java -Xmx8g -jar target/JCSVEditor.jar [file1.csv file2.parquet ...]
```

## Architecture Map

All Java code lives under the `jcsveditor` root package (never add classes to the default package):

| Package / Path | Responsibility | Key Types |
| --- | --- | --- |
| `jcsveditor` | Application entry point (FlatLaf setup & CLI args) | `Main` |
| `jcsveditor.model` | Pure, Swing-free domain models and typed event store | `DocumentType`, `TabularData`, `ColumnSchema`, `ParquetMetadataInfo`, `RowGroupInfo`, `OpenDocument`, `DocumentStore`, `DocumentEvent`, `DocumentStoreListener` |
| `jcsveditor.parser` | Streaming RFC 4180 CSV tokenizer & parser | `CSVTokenizer`, `CSVParser`, `CSVParseException` |
| `jcsveditor.io` | Format readers/writers, CSV header detection, copy formatting, Parquet metadata/schema extraction, codec layer | `DocumentIO`, `CsvFileIO`, `CsvHeaderDetector`, `TableCopyFormatter`, `StringPool`, `TextFileIO`, `ParquetFileIO`, `ParquetValueFormatter`, `LocalCompressionCodecFactory` |
| `jcsveditor.analytics` | Data Wrangler column profiling, type inference, numeric stats & histograms | `DataProfiler`, `DatasetProfile`, `ColumnProfile` |
| `jcsveditor.query` | Read-only in-memory H2 ANSI SQL query engine & context-aware field-name autocomplete | `TabularQueryEngine`, `SqlCompletionEngine`, `QueryResult`, `QueryException` |
| `jcsveditor.view` | Modular Swing UI & Data Wrangler workspace components | `MainFrame`, `ContentPanel`, `TabularWorkspacePanel`, `InspectorPanel`, `QueryBarPanel`, `WranglerHeaderRenderer`, `DistributionChartPanel`, `RowNumberHeader`, `SidebarPanel`, `FileExplorerPanel`, `OpenFilesPanel`, `CSVTable`, `CSVTableModel`, `TableOperations`, `AboutDialog`, `IconLoader` |
| `src/main/resources/icons/` | Bundled UI icons loaded via classpath (`IconLoader`) | lowercase filenames (`csv.png`, `txt.png`, `parquet.png`, etc.) |
| `docs/` | User Manual, Architecture & Performance Knowledge Base, and captured UI screenshots | `USER_MANUAL.md`, `ARCHITECTURE_AND_PERFORMANCE.md`, `screenshots/*.png` |
| `packaging/` | Launcher scripts (`JCSVEditor.bat`, `JCSVEditor.command`) for no-JRE release bundles | `windows/`, `macos/`, `README-no-jre.txt` |
| `.github/workflows/` | CI (JDK 17/21) and manual `workflow_dispatch` Release Build (Windows & macOS with/without embedded JRE) | `ci.yml`, `release.yml` |
| `sample/` | Sample CSV and Parquet fixtures used in manual and automated tests | `utf8_nobom.csv`, `utf8_bom.csv`, `utf8_multiple_line.csv`, `gbk.csv`, `big5.csv`, `employees.parquet` |

## Key Invariants & Design Decisions

1. **Zero Hadoop runtime for Parquet**:
   - `ParquetFileIO` reads local files via `LocalInputFile` + `PlainParquetConfiguration` + `LocalCompressionCodecFactory` with `withUseHadoopVectoredIo(false)`.
   - `hadoop-common` and `hadoop-mapreduce-client-core` in `pom.xml` have all transitive dependencies excluded (`*:*`) so they only satisfy `parquet-hadoop` bytecode signatures.
   - **Never** instantiate `org.apache.hadoop.conf.Configuration`, `HadoopInputFile`, or Hadoop `CodecFactory` — doing so will fail at runtime and break Windows/Java 17+ portability.
2. **UI decoupled from models, I/O, analytics, and query**:
   - Keep `jcsveditor.model`, `jcsveditor.parser`, `jcsveditor.io`, `jcsveditor.analytics`, and `jcsveditor.query` free of Swing dialogs (`JOptionPane`, `JFrame`, etc.) so everything can be unit-tested headlessly.
   - `CSVTableModel` must also stay dialog-free and headless-testable.
3. **Read-only SQL query safety**:
   - `TabularQueryEngine` runs against a fresh private in-memory H2 database per query and explicitly blocks DDL/DML, multi-statement batches, and H2 filesystem functions (`CSVREAD`, `FILE_READ`, etc.). Keep these guards intact.
4. **Large-dataset performance invariants (up to 3,000,000 rows)**:
   - Keep `TabularData` backed directly by a compact `String[][]` grid (`DEFAULT_MAX_ROWS = 3_000_000`) and pass pre-normalized arrays via `TabularData.ofOwned(...)`; `CSVTableModel` must adopt `rawCells()` directly without cloning for read-only or `> 50,000`-row grids.
   - Keep per-column bounded deduplication in `StringPool` (65,536/col, 524,288 global, saturation short-circuit) scoped per read — never use `String.intern()`.
   - Preserve automatic **Fast Mode** above `50,000` rows: plain `FastCellRenderer` in `CSVTable`, disabled live `TableRowSorter` on the EDT (filter on `Enter`), 50,000-row stride sampling in `DataProfiler`, `Ctrl+G` Go to Row, and the 200,000-cell clipboard copy confirmation guard.
   - Keep `-Xmx8g` in release packaging (`.github/workflows/release.yml`, `packaging/windows/JCSVEditor.bat`, `packaging/macos/JCSVEditor.command`).
   - See [docs/ARCHITECTURE_AND_PERFORMANCE.md](docs/ARCHITECTURE_AND_PERFORMANCE.md) for full architecture diagrams, ADRs, benchmarks, and future disk-backed scaling plans.
5. **Classpath assets only**:
   - Load all icons through `IconLoader.load("name.ext")` from `src/main/resources/icons/` using lowercase filenames. Never use relative filesystem paths like `./graph/...`.
6. **Strict compiler cleanliness**:
   - `pom.xml` compiles with `-Xlint:all -Xlint:-serial` and `--release 17`.
   - Do not use deprecated APIs (e.g. `java.util.Observable`/`Observer`, `new Boolean(...)`, `BytesInput.toByteArray()`).
   - Keep Swing subclasses (`JFrame`, `JPanel`, `JDialog`, `JTable`, `JTabbedPane`) `final` unless explicitly designed for subclassing, to avoid JDK 21+ `this-escape` warnings.
7. **Headless testing**:
   - `maven-surefire-plugin` runs with `-Djava.awt.headless=true -Xmx6g` (including 3,000,000-row CSV and Parquet integration tests in `LargeDatasetTest`). All tests must pass without an X11/display server.

## Common Maintenance Recipes

### Adding a new tabular file format (e.g., TSV or JSONL)
1. Add a new constant to `jcsveditor.model.DocumentType` with extension, filter label, `tabular`, and `editable` flags.
2. Implement `<Format>FileIO` in `jcsveditor.io` returning `TabularData` and wire it in `DocumentIO.readTabular(...)`.
3. Add a lowercase icon in `src/main/resources/icons/` and map it in `FileExplorerPanel.FileTreeCellRenderer`.
4. Add a `FileNameExtensionFilter` in `MainFrame` if needed (`DocumentType.allExtensions()` updates the combined filter automatically).
5. Add unit tests under `src/test/java/jcsveditor/io/` and verify with `mvn test`.

### Supporting an additional Parquet logical type or compression codec
- **Logical types**: extend `ParquetValueFormatter` (`formatInt32`, `formatInt64`, `formatBinary`, or `formatGroup`) and add a test case to `ParquetFileIOTest`.
- **Compression codecs**: implement `BytesInputDecompressor` (and `BytesInputCompressor` for tests) in `LocalCompressionCodecFactory` and add the codec to the parameterized test in `ParquetFileIOTest`.
