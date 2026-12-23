# JCSVEditor User Manual

Welcome to **JCSVEditor** — a lightweight Java desktop viewer, editor, and VS Code Data Wrangler-style explorer for **CSV**, **Plain Text**, and **Apache Parquet** files.

---

## Table of Contents

1. [System Requirements & Launch](#1-system-requirements--launch)
2. [Workspace Overview & Data Wrangler View](#2-workspace-overview--data-wrangler-view)
3. [Inspecting Apache Parquet Files](#3-inspecting-apache-parquet-files)
   - [Column Summary & Profiles](#column-summary--profiles)
   - [Parquet Schema Viewer](#parquet-schema-viewer)
   - [Parquet Metadata & Row Groups](#parquet-metadata--row-groups)
4. [SQL Query Editor & Field Autocompletion](#4-sql-query-editor--field-autocompletion)
5. [Light & Dark Themes](#5-light--dark-themes)
6. [Editing CSV, Large Files (Fast Mode) & Copying Data](#6-editing-csv-large-files-fast-mode--copying-data)
7. [Keyboard Shortcuts](#7-keyboard-shortcuts)

---

## 1. System Requirements & Launch

- **Java 17 or newer** (tested on JDK 17 and JDK 21)

### Build from Source

```bash
mvn package
```

This creates a self-contained runnable JAR at `target/JCSVEditor.jar`.

### Start JCSVEditor

```bash
java -Xmx8g -jar target/JCSVEditor.jar
```

You can also pass one or more `.csv`, `.parquet`, or `.txt` files directly on the command line to open them immediately:

```bash
java -Xmx8g -jar target/JCSVEditor.jar sample/utf8_multiple_line.csv sample/employees.parquet
```

---

## 2. Workspace Overview & Data Wrangler View

When you open a CSV or Parquet file, JCSVEditor opens a **Data Wrangler-style tabular workspace**:

![JCSVEditor Data Wrangler Workspace](screenshots/01-parquet-data-wrangler.png)

### Key Interface Regions

1. **Left Sidebar**:
   - **File Explorer**: Lazy-loading filesystem tree showing folders and supported `.csv`, `.parquet`, and `.txt` files. Double-click any supported file to open it (or focus it if already open).
   - **Opened Files**: Quick list of all currently open tabs.
2. **Quick Filter & Action Strip** (top of each tabular tab):
   - **Filter**: Instant, case-insensitive substring search across all visible columns.
   - **Clear Filter**: Resets active row filters and column sorting.
   - **Row/Column Badge**: Shows `Showing X of Y rows · N cols` (or `[Query]` when displaying a SQL query result).
   - **Quick Toggles**: Jump directly to **Schema**, **Metadata**, toggle the **SQL Query** bar (`Ctrl+Q`), or toggle the **Inspector** panel (`Ctrl+I`).
3. **Data Grid**:
   - **Multi-layer Column Headers**: Each header displays the column name, sort direction (`▲`/`▼`), data type badge (`STRING`, `DATE`, `DECIMAL(10,2)`, etc.), distinct or missing count, and a completeness fill bar (green = populated, coral = missing).
   - **Click Column Header**: Sorts rows (numeric-aware for numbers, case-insensitive for strings) and highlights that column in the right-hand Inspector.
   - **Row Index Gutter**: 1-based row numbers along the left edge.
   - **Null Indicator**: Read-only/Parquet null values render cleanly as muted italic `null`.
4. **Status Bar** (bottom): Shows full file path, format, encoding (for CSV/TXT), row & column counts, and read-only / query state.

---

## 3. Inspecting Apache Parquet Files

Apache Parquet files open locally with zero Hadoop setup and support `UNCOMPRESSED`, `SNAPPY`, `GZIP`, `ZSTD`, `LZ4`, and `LZ4_RAW` compression, plus logical types (`STRING`, `DATE`, `TIME`, `TIMESTAMP`, `DECIMAL`, `UUID`), legacy `INT96` timestamps, and nested structs/lists/maps.

### Column Summary & Profiles

In the **Summary** tab of the right-hand Inspector (shown in the screenshot above):

- View dataset-wide metrics: total rows, total columns, and overall missing cell percentage.
- Click any column in the Inspector list (or click a column header/cell in the grid) to view:
  - **Valid vs. Missing bar** with counts and percentages.
  - **Distinct count**, **Non-Null**, and **Missing** counts.
  - **Numeric Statistics** (for integer, float, double, and decimal columns): **Min**, **Max**, **Mean**, **Median**, and **Std Dev**.
  - **Distribution Histogram** (numeric columns) and **Top Values** horizontal frequency bar chart.

### Parquet Schema Viewer

Switch to the **Schema** tab (or click the **Schema** button / **View → Inspect Schema**) to examine the full Parquet schema:

![Parquet Schema Inspector](screenshots/02-parquet-schema.png)

- **Structured Schema Table**: Lists each column's index, name, display type, physical type (`BINARY`, `INT32`, `INT64`, `BOOLEAN`, `GROUP`), logical type, repetition (`REQUIRED` / `OPTIONAL` / `REPEATED`), max definition/repetition levels, compression codec, and encodings.
- **Raw Schema Definition**: Displays the exact Parquet `message ... { ... }` schema text with a one-click **Copy Schema** button.

### Parquet Metadata & Row Groups

Switch to the **Metadata** tab (or click the **Metadata** button / **View → Inspect Parquet Metadata**) to inspect footer details:

![Parquet Metadata Inspector](screenshots/03-parquet-metadata.png)

- **File Metadata**: Format, file size, total rows, column count, row group count, `Created By`, total compressed/uncompressed bytes, and compression ratio.
- **Key-Value Metadata**: Every custom key-value pair embedded in the Parquet footer (such as `created_by`, Arrow/Pandas metadata, or pipeline tags).
- **Row Groups**: Per-row-group row counts, compressed/uncompressed sizes, compression ratios, and codecs.

---

## 4. SQL Query Editor & Field Autocompletion

Click **SQL Query** (or press `Ctrl+Q`) to open the interactive ANSI SQL query bar powered by an isolated, read-only in-memory SQL engine.

### Field-Name Autocompletion

![SQL Query Field Autocompletion](screenshots/04-sql-autocomplete.png)

- **Automatic suggestions**: Start typing any field/column name (or table name after `FROM`) and a completion popup appears right beneath the caret showing color-coded badges:
  - `COL` — Dataset field/column names with their data type (e.g., `salary  DECIMAL(10,2)`). Column names containing spaces or special characters are automatically double-quoted when inserted.
  - `TBL` — Available table names (`data` and the sanitized file alias, e.g., `employees`).
  - `FN` — SQL aggregate & scalar functions (`COUNT(*)`, `SUM(`, `AVG(`, `MIN(`, `MAX(`, `COALESCE(`, etc.).
  - `KW` — SQL keywords (`SELECT`, `WHERE`, `GROUP BY`, `ORDER BY`, `LIMIT`, etc.).
- **Manual trigger**: Press **`Ctrl+Space`** anywhere in the SQL editor (including after `SELECT `, `WHERE `, or `FROM `) to view all available fields or tables.
- **Accepting & Navigating**:
  - `Up` / `Down` arrows to select an item.
  - **`Tab`** or **`Enter`** (or click) to insert the selected suggestion.
  - **`Escape`** to close the popup.
  - **`Ctrl+Enter`** to execute the query immediately.

### Supported Query Forms

Every open Parquet or CSV file is exposed as table **`data`** as well as a sanitized alias matching its filename (e.g., `employees` for `employees.parquet`).

- **Full ANSI SQL**:
  ```sql
  SELECT department, COUNT(*) AS headcount, AVG(salary) AS avg_salary
  FROM employees
  WHERE department IS NOT NULL
  GROUP BY department
  ORDER BY avg_salary DESC
  ```
- **Bare `WHERE` Filter Shorthand**: Omit `SELECT * FROM data WHERE` and type a condition directly:
  ```sql
  salary > 120000 AND active = true
  ```
- **Common Table Expressions (CTEs)**, `DISTINCT`, `HAVING`, `CASE WHEN`, `IS NULL` / `IS NOT NULL`, `LIKE` / `ILIKE`, `LIMIT`, and `OFFSET` are all supported.
- **Templates Dropdown**: Use **Templates…** to insert ready-to-run starter queries for the active dataset.
- **Reset & Export CSV**: Click **Reset** to return to the full original dataset, or click **Export CSV** (or **File → Save As / Export CSV**) to save the query result or full Parquet table as a standard UTF-8 CSV file.

> **Note**: Queries run in strict read-only mode — write statements (`DROP`, `DELETE`, `UPDATE`, `INSERT`), multi-statement batches, and filesystem functions are blocked.

---

## 5. Light & Dark Themes

Switch anytime between **Light Theme** and **Dark Theme** via **View → Dark Theme** or **View → Light Theme**.

![Dark Theme with SQL Query Results](screenshots/05-sql-query-result-dark.png)

In the screenshot above, JCSVEditor is running in **Dark Theme** displaying an aggregated SQL query result (`2 row(s) returned`) with live re-profiled column statistics in the Summary Inspector.

---

## 6. Editing CSV, Large Files (Fast Mode) & Copying Data

### CSV Header Auto-Detection & Toggle
- **Automatic Header Detection**: When opening a `.csv` file whose first row looks like column headers, JCSVEditor automatically promotes row 1 to the grid's column names (and uses those names in the Data Inspector and SQL Query autocomplete).
- **First Row is Header Checkbox**: Toggle **First Row is Header** in the top filter bar anytime to promote row 1 to column names or demote column names back into row 1. Saving a CSV with explicit headers writes the header row automatically.

### Large Files (Up to 3,000,000 Rows & Fast Mode)
- Both **CSV** and **Apache Parquet** files load up to **3,000,000 rows** using compact `String[][]` storage and per-column bounded string deduplication (pass `-Xmx8g` when launching the standalone JAR; prebuilt installers and launcher scripts include `-Xmx8g` automatically).
- When a file exceeds **50,000 rows**, JCSVEditor automatically activates **Fast Mode**:
  - Disables rich cell highlighting and multi-line `JTextArea` rendering in favor of a lightweight single-line renderer for smooth scrolling.
  - Switches Data Inspector column profiling to fast 50,000-row stride sampling (indicated by `(50,000 sampled)`).
  - Runs quick filters when you press **`Enter`** instead of on every keystroke.
  - Use **Edit → Go to Row… (`Ctrl+G`)** to jump straight to any row number.

### Selecting & Copying Cells and Rows (CSV & Parquet)
- **Single Cell**: Click any cell and press **`Ctrl+C` (`Cmd+C`)** to copy the exact raw cell value (without extra quotes or trailing newlines).
- **Rectangular Block**: Click and drag across cells (or `Shift+Click`) and press **`Ctrl+C` (`Cmd+C`)** to copy as tab-separated values (TSV), ready to paste directly into Excel, Google Sheets, or text editors.
- **Full Row(s)**: Click or drag along the left **row-number gutter** (or choose **Edit → Select Entire Row**) to select entire row(s) across all columns.
- **Right-Click & Edit Menu**: Both CSV and read-only Parquet grids provide:
  - **Copy Cell Value**
  - **Copy Selected Cells (TSV)**
  - **Copy Row (TSV)** / **Copy Row (CSV)** / **Copy Row with Headers (CSV)**
  - **Copy Column Values**
  - **Select Entire Row** / **Select All** / **Go to Row… (`Ctrl+G`)**
- Copying more than 200,000 cells prompts for confirmation to protect against accidental huge clipboard allocations.

### CSV & Plain Text Editing
- **Leading Zeros & Raw Text**: CSV cells are always edited and saved as raw text — values like `00101` are never silently converted to numbers.
- **Character Encodings**: Choose the encoding (`UTF-8`, `GBK`, `Big5`, `ISO-8859-1`, `UTF-16`) from the **Encoding** selector in the toolbar before opening legacy CSV/TXT files. UTF-8 BOM headers are automatically stripped on load.
- **Multiline Quoted Fields**: Cells containing line breaks, commas, or quotes are rendered cleanly and escaped automatically per RFC 4180 on save.
- **Table Operations** (**Table** menu or toolbar):
  - Insert rows above/below or columns left/right.
  - Remove selected rows or columns.
  - Clear selected cell ranges or reset the table grid.
  - Press **`F5`** (**Table → Refresh**) to reload the current file from disk without locking it.
- **Plain Text Formatting**: `.txt` files open in a styled text editor with font size, Bold, Italic, and Underline toolbar controls.
- **View Modes**: Switch between **Tab View** and **InternalFrame View** from the toolbar dropdown.

---

## 7. Keyboard Shortcuts

| Shortcut | Action |
| --- | --- |
| `Ctrl+O` (`Cmd+O` on macOS) | Open file (`.csv`, `.parquet`, `.txt`) |
| `Ctrl+S` (`Cmd+S`) | Save active CSV/TXT file (or export Parquet as CSV) |
| `Ctrl+W` (`Cmd+W`) | Close active tab |
| `Ctrl+C` (`Cmd+C`) | Copy selected cell (raw value), cell block (TSV), or text selection |
| `Ctrl+A` (`Cmd+A`) | Select all cells in active grid (or all text in focused editor) |
| `Ctrl+G` (`Cmd+G`) | Go to Row… (jump to a specific 1-based row number) |
| `F5` | Refresh active file from disk |
| `Ctrl+Q` (`Cmd+Q`) | Toggle SQL Query bar |
| `Ctrl+I` (`Cmd+I`) | Toggle Data Wrangler Inspector panel |
| `Ctrl+Space` | Trigger SQL field-name & keyword autocompletion |
| `Tab` / `Enter` | Accept selected SQL autocompletion item |
| `Esc` | Dismiss SQL autocompletion popup |
| `Ctrl+Enter` (`Cmd+Enter`) | Execute SQL query |
