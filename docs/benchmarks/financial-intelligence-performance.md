# Financial intelligence performance

## Method

AMD Ryzen 7 5800H, Linux x86-64, OpenJDK 17.0.21.1, bundled SQLite. The Gradle test ran serially with five samples per operation. Values are medians in milliseconds. The synthetic expense rows span 1,460 days. Each database also has two wallets, an active budget, a debt, a savings pocket, a recurring schedule, 16 merchant aliases, and a draft. Fixture creation is outside the timed operations. Cold means a new store instance. The OS file cache is warm. Warm means a repeated overview on the same store and revision. The summary-only cache has its own timing.

```bash
BUDGETBUDDY_LEDGER_BENCHMARK=1 ./gradlew :composeApp:jvmTest \
  --tests '*IntelligencePerformanceTest' --max-workers=1 --console=plain
```

Read the `LedgerBenchmark` lines in the test XML. The baseline ran the same synthetic ledger and measurements before production changes. The combined baseline regression command exited 1 on the two new confirmation tests. Its benchmark and subscription corpus completed. The candidate combined command exited 0.

| Synthetic rows | Overview cold, before / after | Overview warm, before / after | Edit + refresh, before / after | Snapshot query, before / after | JVM heap sample, before / after MiB |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 1,000 | 15.2 / 9.5 | 11.2 / 5.2 | 15.2 / 7.7 | 3.9 / 2.6 | 119 / 70 |
| 10,000 | 45.1 / 20.3 | 38.2 / 12.7 | 41.8 / 17.2 | 7.4 / 8.1 | 148 / 161 |
| 50,000 | 180.6 / 57.8 | 162.1 / 47.1 | 166.2 / 45.8 | 38.4 / 41.7 | 85 / 25 |
| 100,000 | 329.4 / 87.0 | 322.6 / 82.6 | 330.3 / 84.9 | 76.5 / 71.6 | 110 / 92 |

At 100,000 rows, subscription detection went from 158.6 to 4.6 ms and anomalies from 83.5 to 1.1 ms. Timeline generation went from 0.45 to 0.56 ms and 1,000 merchant lookups from 1.52 to 1.59 ms. Ingestion went from 11.62 to 11.62 ms. The warm summary cache stayed around 0.002 ms. Exact weekly expense totals matched in all four databases, including 6,647,120 IDR at 100,000 rows.

SQLite `EXPLAIN QUERY PLAN` reported a scan of `transactions_date` for the optional filters and a bounded index search for the explicit date range. The snapshot now uses the bounded query. Date checks precede merchant normalization for anomalies, and each detector reuses local normalization results within the call. The normalization maps are discarded with the projection call. The observed snapshot latency varied at the smaller sizes. The tests measure sampled JVM heap use, which is sensitive to GC timing. They do not measure peak or retained allocation.

A proposed desktop regression target for this fixture is under 150 ms median for a repeated overview at 100,000 rows, with exact expense totals. The measured 82.6 ms leaves room for repeat-run variation. Measure p95 frame duration, peak memory and native inference separately before setting hardware-specific targets. Wasm and Android UI frame timing remain open.

## Native model smoke

The existing `ClosureNativeSmoke` probe reused the packaged Linux JNI resources, pinned local model packs, and synthetic Indonesian inputs. Qwen completed its cold request in **3.90 s** and its three warm requests in **2.30–2.78 s**, with peak process RSS around **1.87 GiB**. Each returned a valid typed tool within the existing 9 s deadline. Whisper transcribed a 3.34 s synthetic recording and recovered the exact amount in all five samples. Cold took **1.24 s**, subsequent samples took **1.13–1.23 s**, and peak RSS was **251 MiB**. The optional JNI grammar check and deterministic overlap, timeout and handle-ownership tests passed.

A live Linux JVM probe returned no result for concurrent inference in **0.4 ms** and for a **1 ms** request in **1.0 ms**. It recovered, unloaded its classifier handle after **60.10 s** idle, and returned valid output after reloading. This is one process run. Physical-device measurements remain open.
