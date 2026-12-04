# Design

## Context

See `proposal.md` for motivation. Current state that shapes this design:

- The tick loop is `NasdaqBot.tick()` → `SwingDetector.accept()` → `handleEvent()` (narrate + email + `state.recordAlert(fingerprint)`). Swing events carry `type`, `price`, `atMillis`, `previousExtreme`, `fingerprint` (timestamp embedded).
- `Quote` is a single snapshot (`last`, `prevClose`, `dayHigh`, `dayLow`, `status`) — there is **no bar series**; `FinnhubClient` fetches only `/quote`.
- `SentimentAggregator` is standalone; nothing calls `score(symbol)`.
- `StateStore` persists an atomic JSON file (extremes, fingerprint, tick counters); tolerant of missing/corrupt files.
- `BotConfig.Builder` implements flag > env > default per field (env only for a subset).
- Tests are offline (`mvn test`), no network/Ollama.

## Goals / Non-Goals

**Goals:**

- `DecisionEngine` and `RiskManager` as **pure, deterministic, offline-testable** stateless components over immutable records.
- Wire them into `NasdaqBot` with minimal disruption to the existing swing-alert flow.
- No new external dependencies; reuse Jackson, `StateStore`, `BotConfig` conventions.
- Make ATR usable today via a proxy source (no candle feed yet).

**Non-Goals:**

- Indicator computation (RSI/EMA/ATR formulas) — only the `IndicatorContext` contract is defined here; a future indicator module plugs in.
- Broker/order execution, paper trading, backtesting harness.
- Volume confirmation (`Quote` has no volume).

## Decisions

### D1. Package layout
- `com.openclaw.bot.decision`: `DecisionEngine`, `TradeSignal`, `IndicatorContext`, `DecisionConfig`, `TradeDecider` (facade).
- `com.openclaw.bot.risk`: `RiskManager`, `RiskConfig`.
- Rationale: mirrors the repo's subpackage discipline (`swing/`, `sentiment/`, `market/`). Alternative considered: a single `trade/` package — rejected to keep decision vs risk concerns separable.

### D2. Stateless components + facade seam
- `DecisionEngine.evaluate(...)` and `RiskManager.attachRisk(...)` are static-pure functions over immutable records; cooldown state is passed in (`lastSignalAtMillis`), never stored inside.
- A thin `TradeDecider` facade owns composition: given `(SwingEvent, Quote, double sentimentScore, IndicatorContext, DecisionConfig, RiskConfig, long lastSignalAtMillis, Double oppositeExtreme)`, it runs evaluate → attachRisk → returns final `TradeSignal`.
- Rationale: satisfies spec determinism/purity (DEC-039, RM-021) and keeps `NasdaqBot` wiring to one call. Alternative: a stateful service bean — rejected (hidden state harms testability).

### D3. IndicatorContext + ATR proxy
- `IndicatorContext` is a record `(double atr, int trendDirection)`.
- A small `IndicatorProvider` adapter computes values from the current `Quote` and the last N samples (the detector already keeps a bounded window):
  - `atrSource = DAY_RANGE_PROXY` → `atr = dayHigh - dayLow` (default);
  - `ROLLING_STDEV` → stdev of last N sample prices;
  - `TRUE_ATR` → reserved for a future candle feed (`MarketDataProvider` extension, e.g. Finnhub `/stock/candle`).
  - trendDirection: sign of EMA slope over last N samples (flat when |slope| below a deadband).
- Rationale: `RiskManager` is implementable today without a candle feed (CC-037). Alternative: add ta4j now — rejected (new dependency; indicator module out of scope).

### D4. Orchestration wiring in `NasdaqBot.handleEvent`
- After the existing fingerprint dedup, call `TradeDecider` once:
  - HOLD → `LOG.info` with `rejectedReason`; no email; still record extremes/tick as today.
  - BUY/SELL → build the email body from the completed `TradeSignal` (direction, entry, stop, target, size, confidence, R:R, rationale) and send; then `state.recordAlert(fingerprint)`.
- `sentimentScore` is supplied by owner wiring: `NasdaqBot` gets an optional `SentimentAggregator` (lazy, only if present); when absent, score is `0.0` (sentiment vote = NONE).
- Rationale: keeps the decision path opt-in and doesn't break the demo pipeline (which runs without sentiment).

### D5. StateStore extension
- Add field `lastAlertAtMillis` (long, default -1) to the existing JSON state; persisted exactly like `lastAlertFingerprint`.
- `recordAlert(String fingerprint)` additionally derives and stores the alert time; the fingerprint already embeds `#atMillis`, so no new dedup mechanism is introduced (CC-030).
- Rationale: one atomic file, backward compatible (old state files load with -1).

### D6. Configuration
- `DecisionConfig` / `RiskConfig` as immutable records with a builder each (mirroring `BotConfig.Builder`); factory methods validate (CFG-001/002).
- Env/flag wiring: add `--decision-min-confluence`, `--decision-cooldown-ms`, `--risk-atr-source`, `--risk-atr-multiplier`, `--risk-target-rr`, `--risk-percent`, `--risk-equity`, `--risk-min-size` flags in `Main`; env fallbacks (`DECISION_MIN_CONFLUENCE`, …) only for fields where it adds value, per CC-034.

### D7. Entry policy
- Default `AT_SIGNAL` (`q.last()`), per DEC-004/005; `AT_EXTREME` available via config.

## Risks / Trade-offs

- [Price at signal time differs from achievable fill] → documented and inherent to detection; `AT_SIGNAL` mitigates by using the live quote; future broker integration will use live fills.
- [DAY_RANGE_PROXY ATR is coarse for an index] → acceptable for PoC; `ROLLING_STDEV` is a finer alternative; `TRUE_ATR` once a candle feed exists.
- [Vote/confidence defaults are uncalibrated] → they implement the spec exactly; calibration belongs to a future backtester (out of scope).
- [Cooldown relies on event timestamp] → if no swing timestamp is available we fall back to wall-clock at record time; both are persisted in the same field.
- [NasdaqBot grows a second responsibility] → mitigated by the `TradeDecider` facade; the bot only calls one method.

## Migration Plan

1. Add new immutable records and pure classes (`decision/`, `risk/`) — additive, no existing code touched.
2. Extend `StateStore` (new JSON field, default -1) — old state files remain valid.
3. Add `DecisionConfig`/`RiskConfig` + `Main` flags/env.
4. Wire `NasdaqBot.handleEvent` through `TradeDecider`; keep HOLD non-emailing.
5. Add offline JUnit 5 tests per the EARS verification matrix (decision, risk, config validation, timestamp round-trip, HOLD suppression).

**Rollback:** revert step 4 wiring; classes remain dormant; behavior returns to today's swing alerts. State file is backward compatible.

## Open Questions

- Account equity source (default `10_000.0`): should it be an env override (`RISK_EQUITY`)? Deferrable — default is fine for a PoC.
- Whether HOLD signals should also be surfaced via a (non-email) capture file later — deferrable, not in spec.
