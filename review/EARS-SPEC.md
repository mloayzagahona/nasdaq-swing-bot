# EARS Specification — `com.openclaw.bot.sentiment`

> **EARS** = Easy Approach to Requirements Syntax. Each requirement is classified as:
> - **U** (Ubiquitous) — always true
> - **E** (Event-driven) — triggered by an event
> - **S** (State-driven) — while in a state
> - **Uw** (Unwanted behavior) — if condition, then response
> - **O** (Optional) — where feature is present

Replicate this spec with any agent. Each requirement is testable in isolation.

---

## 1. SentimentCli

### 1.1 Input Modes

| ID | Type | Requirement |
|----|------|-------------|
| CLI-001 | **E** | When `--text "<headline>"` is provided, `SentimentCli` shall analyze exactly one headline and emit output in the requested format (human or JSON). |
| CLI-002 | **E** | When `--file <path>` is provided, `SentimentCli` shall read the entire file content as a single text string and analyze it as one headline. |
| CLI-003 | **E** | When `--batch <path>` is provided, `SentimentCli` shall read each non-blank line as a separate headline, analyze all, and emit a JSON array. |
| CLI-004 | **Uw** | If neither `--text`, `--file`, nor `--batch` is provided, `SentimentCli` shall print usage to stderr and exit with code `2`. |
| CLI-005 | **Uw** | If `--file` or `--batch` points to a non-existent or unreadable file, `SentimentCli` shall log the error and exit with code `2`. |

### 1.2 Analysis Pipeline (per headline)

| ID | Type | Requirement |
|----|------|-------------|
| CLI-010 | **U** | Every headline shall first be analyzed by `FinBertSentiment.analyze()` producing a `SentimentResult` with `sentiment ∈ {BULLISH, BEARISH, NEUTRAL}`, `score ∈ [-1.0, +1.0]`, and `confidence ∈ [0.0, 1.0]`. |
| CLI-011 | **U** | The FinBERT score shall equal `+confidence` for `BULLISH`, `-confidence` for `BEARISH`, and `0.0` for `NEUTRAL`. |
| CLI-012 | **O** | Where `--cross-check` or `--voting` is set, `FinGptSentiment.analyze()` shall run after FinBERT on the same headline. Failure of the cross-check shall be non-fatal (logged only if `--verbose`). |
| CLI-013 | **U** | Disagreement between FinBERT and FinGPT shall be defined as **opposite-side only**: `(positive, negative)` or `(negative, positive)`. Any pair involving `neutral` shall NOT be considered a disagreement. |
| CLI-014 | **U** | Escalation to Ollama deep analysis shall trigger when: `(deepEnabled AND (forceDeep OR confidence < minConfidence)) OR (useCrossCheck AND disagree)`. |
| CLI-015 | **U** | `deepEnabled` shall be `true` when `--deep` or `--force-deep` is set. |
| CLI-016 | **U** | `forceDeep` shall be `true` only when `--force-deep` is set. |
| CLI-017 | **U** | `minConfidence` shall default to `0.65` and be overridable via `--min-confidence <d>`. |
| CLI-018 | **Uw** | If Ollama deep analysis fails (exception, empty content after retry, HTTP error), `SentimentCli` shall fall back to the FinBERT result and record the error in `ollama_error`. Exit code shall remain `0`. |
| CLI-019 | **Uw** | If FinBERT itself fails, `SentimentCli` shall set `error` on the result and, in JSON mode, emit `{"headline": "...", "error": "..."}`. In human mode, it shall log the error and exit `1`. |

### 1.3 Ollama Deep Analysis

| ID | Type | Requirement |
|----|------|-------------|
| CLI-020 | **E** | When escalation triggers, `OllamaSentimentAnalyzer.analyze()` shall send a chat request with `temperature=0.1`, `format=json`, `think=false`, and a structured-JSON system prompt. |
| CLI-021 | **U** | The initial `num_predict` shall be `2048`. |
| CLI-022 | **Uw** | If the model returns blank/empty content, one retry shall be attempted with `num_predict=8192` before throwing `OllamaException`. |
| CLI-023 | **U** | `num_ctx` shall be: explicit `--num-ctx` value if ≥ 2048; else `65536` for models tagged `64k` in their name; else `8192`. |
| CLI-024 | **Uw** | If `--num-ctx` is provided and `< 2048`, `SentimentCli` shall print an error and exit `2`. |
| CLI-025 | **U** | The DeepAnalysis result shall contain: `sentiment` (bullish/bearish/neutral), `score` (-1..+1), `confidence` (0..1), `entities` (List<Entity>), `keyDrivers` (List<String>), `caveats` (List<String>), `rawModelOutput` (String). |

### 1.4 Output

| ID | Type | Requirement |
|----|------|-------------|
| CLI-030 | **O** | Where `--json` is set, output shall be a single JSON object (single mode) or a JSON array (batch mode) on stdout. The schema shall match the README §2 JSON schema: `headline`, `source` ("finbert"\|"both"), `ollama_error` (optional), `cross_check`, `finbert`, `ollama`. |
| CLI-031 | **O** | Where `--json` is NOT set (human mode), single-mode output shall print FinBERT result, optional escalation message, optional deep analysis detail, and optional cross-check result to stdout. |
| CLI-032 | **U** | In batch mode, output shall always be JSON regardless of `--json` flag. |
| CLI-033 | **U** | Batch output shall preserve input line order. |
| CLI-034 | **Uw** | If a batch line fails analysis, a JSON object `{"headline": "...", "error": "..."}` shall appear in its position; the batch shall continue. |

---

## 2. NewsPoller

### 2.1 Startup

| ID | Type | Requirement |
|----|------|-------------|
| POL-001 | **E** | When `NewsPoller.main()` starts, it shall read `FINNHUB_API_KEY` from the environment. |
| POL-002 | **Uw** | If `FINNHUB_API_KEY` is null or blank, `NewsPoller` shall print an error to stderr and exit with code `2`. |
| POL-003 | **U** | The FinBERT model path shall be configurable (via env `FINBERT_MODEL_PATH`, default `~/models/finbert`). |
| POL-004 | **U** | The seen-store file path shall be configurable (via env `SEEN_STORE_PATH`, default `~/.finnhub_seen.json`). |

### 2.2 Poll Loop

| ID | Type | Requirement |
|----|------|-------------|
| POL-010 | **U** | `NewsPoller` shall poll every `POLL_INTERVAL_MINUTES` (default 5). |
| POL-011 | **U** | Each poll cycle shall fetch news for all symbols in `SYMBOLS` with a lookback of `LOOKBACK_DAYS` (default 2). |
| POL-012 | **U** | The watchlist `SYMBOLS` shall be configurable via env `NEWS_SYMBOLS` (comma-separated, default `NVDA,MSFT,AAPL,AMZN,META,GOOGL,TSLA`). |
| POL-013 | **E** | For each symbol, `FinnhubNewsClient.companyNews(symbol, from, to)` shall be called. |
| POL-014 | **E** | Each poll's articles shall be ingested via `SentimentAggregator.ingest(symbol, articles, cfg)`. |
| POL-015 | **U** | After each symbol's ingestion, a summary line shall be printed: `SYM: new=N deep=N skipped=N disagreements=N score=±d.ddd`. |
| POL-016 | **Uw** | If a per-symbol poll fails (exception), the error shall be printed to stderr and the loop shall continue to the next symbol. |

### 2.3 Shutdown

| ID | Type | Requirement |
|----|------|-------------|
| POL-020 | **E** | When the JVM receives SIGTERM or SIGINT (Ctrl+C), `NewsPoller` shall: (a) complete the current poll cycle or interrupt it within 10 seconds, (b) call `seen.save()`, (c) exit cleanly. |
| POL-021 | **S** | While the shutdown flag is set, no new poll cycles shall start. |

---

## 3. SentimentAggregator

### 3.1 Ingest

| ID | Type | Requirement |
|----|------|-------------|
| AGG-001 | **E** | When `ingest(symbol, articles, cfg)` is called, each article shall be checked against `SeenStore.alreadySeen()`. Previously-seen articles shall be skipped. |
| AGG-002 | **E** | Each unseen article shall be scored by `FinBertSentiment.analyze()` and added to the rolling score window. |
| AGG-003 | **U** | If FinBERT fails for an article, the article shall be skipped (logged if verbose); ingestion shall continue. |
| AGG-004 | **O** | Where `cfg.useCrossCheck()`, `FinGptSentiment.analyze()` shall run on the article. Failure is non-fatal. |
| AGG-005 | **U** | Disagreement shall be defined identically to CLI-013: **opposite-side only**. Any mismatch involving `neutral` is NOT a disagreement. |
| AGG-006 | **U** | Escalation logic shall be identical to CLI-014: `(deepEnabled AND (forceDeep OR confidence < minConfidence)) OR (useCrossCheck AND disagree)`. |
| AGG-007 | **O** | Where `cfg.maxDeepPerBatch() > 0`, a `DeepBudget` counter shall gate deep calls. Once exhausted, further escalations are skipped (recorded as `deepSkipped`). |
| AGG-008 | **E** | After processing all articles, `seen.save()` shall be called. |
| AGG-009 | **U** | `IngestResult` shall return counts: `newScored`, `deepUsed`, `deepSkipped`, `disagreements`. |

### 3.2 Rolling Score

| ID | Type | Requirement |
|----|------|-------------|
| AGG-010 | **U** | `score(symbol)` shall return the time-decayed weighted average of all FinBERT scores for that symbol. |
| AGG-011 | **U** | The half-life shall be 60 minutes: weight = `0.5^(ageMinutes / 60)`. |
| AGG-012 | **U** | Articles older than 24 hours shall be excluded from scoring. |
| AGG-013 | **Uw** | If no articles exist for a symbol (or all are stale), `score()` shall return `0.0`. |
| AGG-014 | **U** | Stale entries (age > 24h) shall be evicted from the scores map after each `ingest()` to prevent unbounded memory growth. |

### 3.3 Deep Analysis Storage

| ID | Type | Requirement |
|----|------|-------------|
| AGG-020 | **U** | Deep analyses (when run) shall be stored per-symbol and retrievable via `deepAnalyses(symbol)`. |
| AGG-021 | **U** | Deep analysis entries older than 24 hours shall be evicted alongside score eviction. |

---

## 4. FinBertSentiment

| ID | Type | Requirement |
|----|------|-------------|
| FB-001 | **U** | `analyze(String)` shall return a `SentimentResult` with sentiment label, float score, and float confidence by running a DJL PyTorch FinBERT model. |
| FB-002 | **U** | `analyzeBatch(List<String>)` shall process multiple headlines sharing one `Predictor` instance and return results in input order. |
| FB-003 | **U** | Model loading shall be lazy and thread-safe (double-checked locking on volatile fields). |
| FB-004 | **U** | `close()` shall release the cached model; subsequent calls to `analyze()` shall reload. |
| FB-005 | **U** | The translator shall use a WordPiece tokenizer backed by `vocab.txt` with max sequence length 512. |

---

## 5. OllamaSentimentAnalyzer

| ID | Type | Requirement |
|----|------|-------------|
| OLL-001 | **U** | `analyze(String)` shall send a chat completion request to Ollama `/api/chat` with `stream=false`, `format=json`, `think=false`, `temperature=0.1`. |
| OLL-002 | **U** | The system prompt shall instruct the model to return a single JSON object with fields: `sentiment`, `score`, `confidence`, `entities[]`, `key_drivers[]`, `caveats[]`. |
| OLL-003 | **U** | On blank content, one retry with `num_predict=8192` shall be attempted. |
| OLL-004 | **Uw** | If content is blank after the retry, `OllamaException` shall be thrown. |
| OLL-005 | **U** | HTTP timeout shall be 120 seconds. |
| OLL-006 | **U** | `num_ctx` auto-selection: explicit override > 0 wins; models tagged `64k` get 65536; others get 8192. |

---

## 6. FinGptSentiment

| ID | Type | Requirement |
|----|------|-------------|
| FG-001 | **U** | `analyze(String)` shall send to Ollama `/api/chat` with `temperature=0.0`, `num_predict=8`. |
| FG-002 | **U** | The output shall be normalized via substring match to `positive`, `negative`, or `neutral`. |
| FG-003 | **Uw** | If the output matches none of the three, `OllamaException` shall be thrown. |
| FG-004 | **U** | Confidence shall be fixed at `1.0`. |

---

## 7. SeenStore

| ID | Type | Requirement |
|----|------|-------------|
| SS-001 | **U** | `alreadySeen(symbol, id, datetime)` shall return `true` when `id <= maxId` OR `datetime <= maxDatetime`. |
| SS-002 | **U** | `mark(symbol, id, datetime)` shall update max bounds for the symbol. |
| SS-003 | **U** | State shall be persisted as JSON `{symbol: {max_id, max_datetime}}` on `save()`. |
| SS-004 | **U** | `load()` shall be tolerant of missing files (start empty) and corrupt JSON (start empty, log warning). |
| SS-005 | **U** | All public methods shall be `synchronized` for thread safety. |

---

## 8. FinnhubNewsClient

| ID | Type | Requirement |
|----|------|-------------|
| FN-001 | **U** | `companyNews(symbol, from, to)` shall call `GET /api/v1/company-news?symbol=X&from=Y&to=Z` with header `X-Finnhub-Token`. |
| FN-002 | **Uw** | Non-200 responses shall throw `IOException` with status code and body. |
| FN-003 | **U** | The response JSON array shall be parsed into `List<FinNewsArticle>` with fields: `id`, `datetime`, `headline`, `summary`, `source`, `url`, `related`. |
| FN-004 | **U** | HTTP timeout shall be 20 seconds. |

---

## Cross-Cutting Requirements

| ID | Type | Requirement |
|----|------|-------------|
| CC-001 | **U** | All Ollama interactions shall use `tools.jackson` (Jackson 3), not `com.fasterxml.jackson` (Jackson 2). |
| CC-002 | **U** | Environment variable names shall use `UPPER_SNAKE_CASE`. |
| CC-003 | **U** | No API keys, passwords, or credentials shall appear in source code, comments, or committed files. |
| CC-004 | **U** | `OllamaException` is a checked exception extending `Exception` (shared across `OllamaSentimentAnalyzer` and `FinGptSentiment` via separate inner classes — refactor to a shared top-level class). |

---

## Verification Matrix

Each requirement above maps to one or more test scenarios. The README §7 scenario matrix covers CLI-001 through CLI-034. `SeenStoreTest` covers SS-001 through SS-004. The NewsPoller integration test covers POL-001 through POL-021.

| Requirement Group | Test Location |
|-------------------|---------------|
| CLI-001..CLI-034 | README §7.1 scenarios A–E |
| POL-001..POL-021 | README §7.3 (manual integration) |
| AGG-001..AGG-021 | Not yet covered — needs unit tests |
| FB-001..FB-005 | `mvn test` + manual CLI |
| OLL-001..OLL-006 | README §7.1 scenario B |
| FG-001..FG-004 | README §7.1 scenario C |
| SS-001..SS-005 | `SeenStoreTest` |
| FN-001..FN-004 | Manual (requires API key) |
