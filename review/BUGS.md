# Bug List — `com.openclaw.bot.sentiment`

All line numbers reference `src/main/java/com/openclaw/bot/sentiment/` at review time (2026-11-29).

## Critical

### BUG-1 — Model reload per headline in batch mode
- **Class:** `SentimentCli`
- **Location:** `analyzeOne()` — `SentimentCli.java:171` (construction), `:232` (close in `finally`)
- **Issue:** `analyzeOne` creates a new `FinBertSentiment(modelPath)` per headline and calls `finbert.close()` in a `finally` block. Each new instance starts with `cachedModel = null`, so DJL reloads the entire PyTorch model from disk for **every** headline. With N headlines (batch mode), that's N full model loads.
- **Workaround exists:** `FinBertSentiment.analyzeBatch(List)` shares one predictor, but is never called by the CLI.
- **Impact:** Batch processing is orders of magnitude slower than necessary; wasted CPU/IO; GPU/CPU jitter on every reload.
- **Fix:** Share a single `FinBertSentiment` across the batch loop; use `analyzeBatch(List)` for the fast path.

### BUG-2 — Mismatched model name in human output
- **Class:** `SentimentCli`
- **Location:** `printHuman()` line 88 vs `analyzeOne()` line 165
- **Issue:** `printHuman` defaults the **display label** to `"qwen3.5:9b"`, but `analyzeOne` defaults the **actual Ollama call** to `"gemma4-e4b-64k:latest"`. When `--model` is omitted, output says *"Escalated to Ollama (qwen3.5:9b)"* while actually calling gemma4-e4b-64k.
- **Impact:** Misleading output; makes debugging harder; users may believe a different model ran.
- **Fix:** Pass the resolved model name into `printHuman` (single source of truth for the default).

## High

### BUG-3 — Hardcoded absolute paths
- **Class:** `NewsPoller`
- **Location:** `NewsPoller.java:33` (`/home/mloayzag/models/finbert`), `:35` (`/home/mloayzag/.finnhub_seen.json`)
- **Issue:** User-specific absolute paths baked into source.
- **Impact:** The poller fails on any other machine/user; cannot be shared or deployed.
- **Fix:** Env vars (`FINBERT_MODEL_PATH`, `SEEN_STORE_PATH`) with sensible defaults.

### BUG-4 — Unbounded memory growth in aggregator
- **Class:** `SentimentAggregator`
- **Location:** `SentimentAggregator.java:22-23` (maps), `:163-178` (`score()` skips but never removes stale entries)
- **Issue:** `scores` and `deepBySymbol` maps append an entry per scored article forever. `score()` filters stale entries but never evicts them.
- **Impact:** Linear memory growth in a long-running `NewsPoller`; eventual OOM (days/weeks).
- **Fix:** Prune entries older than `WINDOW` (24h) after each `ingest()`.

### BUG-5 — Inconsistent disagreement escalation
- **Class:** `SentimentAggregator` vs `SentimentCli`
- **Location:** `SentimentAggregator.java:121` (`!mapFinBertLabel(...).equals(crossCheck.sentiment())`) vs `SentimentCli.java:194-198` (switch over `positive/negative` / `negative/positive` only)
- **Issue:** The CLI escalates only on *opposite-side* disagreement (neutral never forces). The aggregator escalates on **any** label mismatch, including `neutral/positive` and `neutral/negative`.
- **Impact:** Spurious deep Ollama calls (cost, latency) from the poller; behavior contradicts documented design and the CLI.
- **Fix:** Extract a shared `oppositeSides(finbertLabel, fingptLabel)` utility; use it in both paths.

## Medium

### BUG-6 — No graceful shutdown in NewsPoller
- **Class:** `NewsPoller`
- **Location:** `NewsPoller.java:51-75`
- **Issue:** Infinite `while(true)` + `Thread.sleep(...)`; no shutdown hook, no `InterruptedException` handling.
- **Impact:** Ctrl+C / SIGTERM can kill mid-poll before `seen.save()` runs, losing the last cycle's dedupe state (re-processing headlines on restart).
- **Fix:** Shutdown hook with a `volatile boolean running`, interruptible sleep, and `seen.save()` on exit.

---

## Reproduction / verification notes

- **BUG-1:** Run `SentimentCli --batch big.txt --json` while watching model-load logs; each line triggers a reload. Compare with calling `analyzeBatch` once.
- **BUG-2:** Run `SentimentCli --text '...' --force-deep` (no `--model`) and observe the displayed model vs the model actually serving the request.
- **BUG-3:** Run `NewsPoller` on a machine without `/home/mloayzag` — fails immediately.
- **BUG-4:** Run `NewsPoller` for hours; sample heap growth.
- **BUG-5:** Feed the aggregator a headline FinBERT scores `neutral` while FinGPT scores `positive` — deep analysis runs (should not).
- **BUG-6:** Ctrl+C during a poll; check whether the seen-store was updated.
