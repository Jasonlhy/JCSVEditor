# JCSVEditor

A lightweight Java desktop viewer and editor for **CSV**, **plain text**, and **Apache Parquet** files.

Built to avoid common spreadsheet frustrations (such as silently stripping leading zeros, locking files on disk, or garbling UTF-8/GBK/Big5 encodings), while also letting you quickly inspect local Parquet datasets and export them to CSV.

## Features

- **CSV editing**:
  - Displays raw cell text without auto-formatting (preserves leading zeros like `00101`).
  - Supports UTF-8 (with or without BOM), GBK, Big5, ISO-8859-1, and UTF-16 encodings.
  - Supports RFC 4180 quoted values, escaped quotes (`""`), embedded line breaks, and Windows (`\r\n`), Unix (`\n`), and legacy Mac (`\r`) line endings.
  - Insert/remove rows and columns, clear cell ranges, and refresh files from disk without locking them.
- **Apache Parquet viewing**:
  - Open `.parquet` files directly from the File Explorer, **File → Open**, or the command line — no Hadoop cluster or `winutils.exe` required.
  - Displays Parquet schema column names in the table header.
  - Supports `UNCOMPRESSED`, `SNAPPY`, `GZIP`, `ZSTD`, `LZ4`, and `LZ4_RAW` compression.
  - Formats primitive types, logical types (`STRING`, `DATE`, `TIME`, `TIMESTAMP`, `DECIMAL`, `UUID`), legacy `INT96` timestamps, and nested structs/lists/maps.
  - Export any open Parquet file to CSV using **File → Save As**.
- **Plain text editing**:
  - Open, edit, and save `.txt` files.
- **Workspace**:
  - Built-in File Explorer sidebar, Opened Files list, Tab View / Internal Frame View switcher, and status bar with row/column counts.

## Requirements

- **Java 17 or newer** (tested on JDK 17 and JDK 21)
- **Maven 3.8+** (for building from source)

## Quick Start

### Build

```bash
mvn package
```

This runs the full test suite and produces a self-contained executable JAR at `target/JCSVEditor.jar`.

### Run

```bash
java -jar target/JCSVEditor.jar
```

You can also open files directly from the command line:

```bash
java -jar target/JCSVEditor.jar sample/utf8_nobom.csv sample/employees.parquet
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

- See [Development.md](Development.md) for the developer guide and architecture overview.
- See [AGENTS.md](AGENTS.md) for repository conventions, invariants, and task recipes for AI coding agents and contributors.
