# Improvement Backlog — `com.openclaw.bot.sentiment`

Priorities: **P0** (fixes critical/high bugs) → **P3** (feature completeness).

## P0 — Must do

| # | Improvement | Fixes |
|---|-------------|-------|
| IMP-1 | Share one `FinBertSentiment` across the batch loop; use `analyzeBatch(List)` for the fast path. | BUG-1 |
| IMP-2 | Make `printHuman` display the same resolved model as the actual call (single source of truth for the default). | BUG-2 |
| IMP-3 | Replace hardcoded paths in `NewsPoller` with env vars (`FINBERT_MODEL_PATH`, `SEEN_STORE_PATH`) + defaults. | BUG-3 |

## P1 — Should do

| # | Improvement | Fixes |
|---|-------------|-------|
| IMP-4 | Extract shared `oppositeSides(finbertLabel, fingptLabel)` utility; apply opposite-side-only rule in aggregator and CLI. | BUG-5 |
| IMP-5 | Evict stale entries (> 24h) from `scores` / `deepBySymbol` after each `ingest()`. | BUG-4 |
| IMP-6 | Add shutdown hook + interruptible sleep + `seen.save()` on exit to `NewsPoller`. | BUG-6 |

## P2 — Quality & efficiency

| # | Improvement |
|---|-------------|
| IMP-7 | Reuse `HttpClient`, `FinGptSentiment`, `OllamaSentimentAnalyzer` instances across batch/poll loops instead of creating per headline/article. |
| IMP-8 | Replace `long[]` in `SeenStore` with a record (`record SeenState(long maxId, long maxDatetime)`). |
| IMP-9 | Replace hand-rolled `parseArgs()` with picocli (or cleanly separate boolean vs value flags). |

## P3 — Feature completeness

| # | Improvement |
|---|-------------|
| IMP-10 | Blend deep-analysis scores into `SentimentAggregator.score()` (currently collected but unused). |
| IMP-11 | Implement `--concurrency N`, `--max-deep-per-batch`, `--file` Finnhub JSON auto-detection (spec'd in `addon.md` / `newfile.md` / `notes.md`, not in code). |
| IMP-12 | Extract `mapFinBertLabel()` into a shared utility (duplicated in `SentimentCli.java:237` and `SentimentAggregator.java:190`). |
