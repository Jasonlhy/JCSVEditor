JCSVEditor (Lightweight — Requires Java 17+)
============================================

Requirements:
- Java 17 or newer installed and available on PATH
  (If you do not have Java installed, download the "-with-jre" release instead.)

How to Run:
- Windows: Double-click JCSVEditor.bat (launches with -Xmx8g for up to 3,000,000 rows;
           or run: java -Xmx8g -jar JCSVEditor.jar)
- macOS:   Double-click JCSVEditor.command (first launch: right-click -> Open;
           launches with -Xmx8g, or run in Terminal: java -Xmx8g -jar JCSVEditor.jar)

You can also pass files directly from the command line:
  java -Xmx8g -jar JCSVEditor.jar path/to/file.csv path/to/file.parquet
