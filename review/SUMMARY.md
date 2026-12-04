# Review Summary — `com.openclaw.bot.sentiment` (SentimentCli & NewsPoller)

- **Date:** 2026-11-29
- **Scope:** `SentimentCli`, `NewsPoller`, and supporting classes (`SentimentAggregator`, `FinBertSentiment`, `OllamaSentimentAnalyzer`, `FinGptSentiment`, `SeenStore`, `FinnhubNewsClient`)
- **Method:** CodeGraph-assisted review of `src/main/java/com/openclaw/bot/sentiment/`
- **Findings:** 6 bugs (2 critical, 3 high, 1 medium) · 12 improvements (P0–P3) · EARS spec · alternatives

## Contents

| File | Contents |
|------|----------|
| `BUGS.md` | Critical & high bugs, full detail |
| `IMPROVEMENTS.md` | Priority-ordered improvement backlog |
| `ALTERNATIVES.md` | Alternative implementations for `SentimentCli` & `NewsPoller` |
| `EARS-SPEC.md` | Formal EARS specification (replicable for any agent) |
| `README-EDITS.md` | Changes applied to the package README |

## Key outcomes

1. **README updated** — `src/main/java/com/openclaw/bot/sentiment/README.md` gained §8 Known Bugs, §9 Improvement Backlog, and updated §10 pitfalls.
2. **EARS spec created** — `src/main/java/com/openclaw/bot/sentiment/EARS-SPEC.md` (52 requirements, testable).
3. **Bugs found** — model reload per batch headline (critical), mismatched default model label (critical), hardcoded paths (high), unbounded memory growth (high), inconsistent disagreement escalation (high), no graceful shutdown (medium).
4. **Alternatives documented** — picocli / JCommander / jbang for the CLI; ScheduledExecutorService / Quartz / Spring / Micronaut for the poller.
