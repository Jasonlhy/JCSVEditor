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
| Run application from packaged JAR | `java -jar target/JCSVEditor.jar` |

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

## Notes for Contributors

- **Parquet I/O**: `ParquetFileIO` uses `parquet-hadoop` with `LocalInputFile`, `PlainParquetConfiguration`, and `LocalCompressionCodecFactory`. Transitive Hadoop dependencies are intentionally excluded in `pom.xml` to keep the packaged JAR small and portable across OSes and JDK 17+.
- **Testing**: All tests run with `-Djava.awt.headless=true`. Keep parsing, I/O, and state logic outside Swing components so it remains fast and deterministic to test.
- **Compiler checks**: `maven-compiler-plugin` enables `-Xlint:all -Xlint:-serial`. Keep builds warning-free.
- **Agent guide**: See [AGENTS.md](AGENTS.md) for concise architecture invariants and step-by-step extension recipes.