# JCSVEditor

A lightweight Java desktop viewer and editor for **CSV**, **plain text**, and **Apache Parquet** files.

Built to avoid common spreadsheet frustrations (such as silently stripping leading zeros, locking files on disk, or garbling UTF-8/GBK/Big5 encodings), while also letting you quickly inspect local Parquet datasets and export them to CSV.

![JCSVEditor Data Wrangler Workspace](docs/screenshots/01-parquet-data-wrangler.png)

> See the full **[User Manual with Screenshots](docs/USER_MANUAL.md)** for a complete walkthrough of the Data Wrangler workspace, Parquet Metadata/Schema inspection, SQL field autocompletion, and Dark Mode.

## Features

- **VS Code Data Wrangler-style Interface**:
  - Multi-layer column headers showing column name, sort direction, data type badge, distinct/missing counts, and a color-coded completeness fill bar.
  - Collapsible **Data Inspector** sidebar with dataset overview, per-column statistical profiles (missing %, distinct count, min/max/mean/median/std dev), numeric histograms, and top-value frequency bar charts.
  - Row index gutter, instant case-insensitive row filtering, numeric-aware column sorting, and **Light / Dark** FlatLaf themes (**View → Dark Theme / Light Theme**).
- **Apache Parquet Inspection (Metadata, Schema & SQL Query)**:
  - Open `.parquet` files directly from the File Explorer, **File → Open**, or the command line — no Hadoop cluster or `winutils.exe` required.
  - **Metadata tab**: file size, total rows, row group count, `created_by`, compressed/uncompressed sizes, compression ratio, key-value footer metadata, and per-row-group codec/size breakdown.
  - **Schema tab**: structured table of physical types, logical types, repetition levels, max def/rep levels, compression, encodings, plus copyable raw Parquet schema definition.
  - **SQL Query bar** (`Ctrl+Q` / `Ctrl+Enter`) with **live field-name autocompletion** (`Ctrl+Space` or as you type): run read-only ANSI SQL (`SELECT`, `WHERE`, `GROUP BY`, `ORDER BY`, `LIMIT`, `WITH` CTEs, aggregations) against `data` (or the file's table alias), or type a bare `WHERE` predicate shorthand (e.g. `salary > 120000 AND active = true`).
  - Supports `UNCOMPRESSED`, `SNAPPY`, `GZIP`, `ZSTD`, `LZ4`, and `LZ4_RAW` compression, primitive & logical types (`STRING`, `DATE`, `TIME`, `TIMESTAMP`, `DECIMAL`, `UUID`), legacy `INT96` timestamps, and nested structs/lists/maps.
  - Export any Parquet file or SQL query result to CSV using **Export CSV** or **File → Save As**.
- **Large Dataset Support (up to 3,000,000 rows)**:
  - Compact `String[][]` grid storage, per-column bounded string deduplication, zero-copy loading, and `-Xmx8g` release heap configuration support CSV and Parquet files up to **3,000,000 rows**.
  - Datasets over **50,000 rows** automatically enter **Fast Mode**: disables rich cell styling/multi-line renderer overhead for smooth scrolling, switches column profiling to fast 50,000-row stride sampling, runs quick filters on `Enter`, and supports instant **Go to Row (`Ctrl+G`)** navigation.
- **Cell & Row Selection and Copy (CSV & Parquet)**:
  - Select any single cell, rectangular cell range, or full row(s) (click/drag the left row-number gutter or choose **Edit → Select Entire Row**).
  - Press **`Ctrl+C` / `Cmd+C`** to copy a raw single cell or TSV block, or use right-click / **Edit** menu options: **Copy Cell Value**, **Copy Selected Cells (TSV)**, **Copy Row (TSV)**, **Copy Row (CSV)**, **Copy Row with Headers (CSV)**, and **Copy Column Values**.
- **CSV editing**:
  - **Automatic Header Detection**: automatically uses a CSV file's first row as column names when detected, with a live **First Row is Header** checkbox toggle in the toolbar to promote or demote row 1 anytime.
  - Displays raw cell text without auto-formatting (preserves leading zeros like `00101`).
  - Supports UTF-8 (with or without BOM), GBK, Big5, ISO-8859-1, and UTF-16 encodings.
  - Supports RFC 4180 quoted values, escaped quotes (`""`), embedded line breaks, and Windows (`\r\n`), Unix (`\n`), and legacy Mac (`\r`) line endings.
  - Insert/remove rows and columns, clear cell ranges, run SQL queries, profile columns, and refresh files from disk without locking them.
- **Plain text editing**:
  - Open, edit, and save `.txt` files.

## Requirements

- **Java 17 or newer** (tested on JDK 17 and JDK 21)
- **Maven 3.8+** (for building from source)

## Download Prebuilt Releases

Download ready-to-run packages for **Windows** and **macOS** directly from the [GitHub Releases](../../releases) page:

1. **Standalone (Includes Embedded Java Runtime — No Java install required)**:
   - **Windows (x64)**: `JCSVEditor-<version>-windows-x64-with-jre.zip` — unzip and double-click `JCSVEditor.exe`
   - **macOS (Intel & Apple Silicon M1–M4 via Rosetta 2)**: `JCSVEditor-<version>-macos-with-jre.dmg` — open DMG and drag `JCSVEditor.app` to Applications
2. **Lightweight (Requires Java 17+ already installed)**:
   - **Windows**: `JCSVEditor-<version>-windows-no-jre.zip` — unzip and double-click `JCSVEditor.bat`
   - **macOS**: `JCSVEditor-<version>-macos-no-jre.zip` — unzip and double-click `JCSVEditor.command`
   - **Cross-Platform JAR**: `JCSVEditor-<version>.jar` — run `java -Xmx8g -jar JCSVEditor-<version>.jar`

> Maintainers can trigger a new release anytime from **GitHub Actions → Release Build → Run workflow**.

## Quick Start (Build from Source)

### Build

```bash
mvn package
```

This runs the full test suite and produces a self-contained executable JAR at `target/JCSVEditor.jar`.

### Run

```bash
java -Xmx8g -jar target/JCSVEditor.jar
```

You can also open files directly from the command line:

```bash
java -Xmx8g -jar target/JCSVEditor.jar sample/utf8_nobom.csv sample/employees.parquet
```

## Sample Files

The `sample/` directory includes test fixtures for quick verification:

- `sample/utf8_nobom.csv` — UTF-8 CSV without BOM
- `sample/utf8_bom.csv` — UTF-8 CSV with BOM (automatically stripped on load)
- `sample/utf8_multiple_line.csv` — UTF-8 CSV containing multiline quoted cells
- `sample/gbk.csv` — GBK-encoded CSV
- `sample/big5.csv` — Big5-encoded CSV
- `sample/employees.parquet` — Snappy-compressed Apache Parquet sample with strings, dates, decimals, booleans, and null values

## Development & Maintenance

- See [docs/ARCHITECTURE_AND_PERFORMANCE.md](docs/ARCHITECTURE_AND_PERFORMANCE.md) for the full architecture record, ADRs, and 3,000,000-row performance optimization knowledge base.
- See [Development.md](Development.md) for the developer guide and common commands.
- See [AGENTS.md](AGENTS.md) for repository conventions, invariants, and task recipes for AI coding agents and contributors.
