# EARS Specification — `DecisionEngine` + `RiskManager`

> **EARS** = Easy Approach to Requirements Syntax. Each requirement is classified as:
> - **U** (Ubiquitous) — always true
> - **E** (Event-driven) — triggered by an event
> - **S** (State-driven) — while in a state
> - **Uw** (Unwanted behavior) — if condition, then response
> - **O** (Optional) — where feature is present
>
> These two components are **proposed** (not yet in the codebase) and close the gap
> between *detection* and *decision*. Replicate this spec with any agent; every
> requirement is testable in isolation, offline (no Ollama/network).
>
> **Revision 2 (2026-12-03)** — applied review fixes A1–D11 (see
> `EARS-DECISION-SPEC-REVIEW.md`). Notable changes: stop anchor is now the
> **opposite** swing extreme (not `previousExtreme`); additive weights replaced by a
> **confluence-count / veto** rule; `evaluate` is pure (the orchestrator persists);
> percent units match the codebase (×100); entry policy and direction whitelist added.

---

## 0. Position in the pipeline

Today the bot detects (`SwingDetector`) and narrates (`OllamaClient`), but never
*decides*. The `sentiment` subsystem produces `SentimentAggregator.score(symbol)`
that nothing consumes. These two components fix that:

```
Quote ─────────────────┐
SwingEvent ────────────┼─► DecisionEngine.evaluate(e, q, sentiment, ind, cfg, lastSignalAtMillis)
SentimentAggregator.score() ┘        │            (pure — no I/O)
IndicatorContext (ATR, trend) ───────┼─► TradeSignal (BUY/SELL/HOLD,
                                      │      entry, confidence; stop/target/size UNFILLED)
SwingDetector.lastLow()/lastHigh() ─┐ │
      (opposite swing extreme)      │ │
        ▼                            ▼ ▼
   RiskManager.attachRisk(sig, ind.atr, oppositeExtreme, q, cfg)
        │
        ▼
   TradeSignal (completed: entry/stop/target/size, confidence, R:R, rationale)
        │
        ▼
   Orchestrator (NasdaqBot): forwards non-HOLD → email/paper + StateStore.recordAlert(...)
```

Wiring prerequisites (proposed, not yet present): a caller must own a
`SentimentAggregator` and pass `score(symbol)` in; `NasdaqBot` does **not** call it
today (the sentiment package is standalone).

---

## 1. Shared types (contracts)

| Type | Fields | Notes |
|------|--------|-------|
| `TradeSignal.Direction` | `BUY`, `SELL`, `HOLD` | enum |
| `TradeSignal` | `Direction direction`, `double entry`, `double stop`, `double target`, `double size`, `double confidence`, `double riskRewardRatio`, `List<String> rationale`, `String rejectedReason` | **immutable**; `rejectedReason` empty ⇒ actionable; non-empty ⇒ HOLD/rejected |
| `IndicatorContext` | `double atr`, `int trendDirection` | `trendDirection ∈ {+1, -1, 0}` (up/down/flat); ATR provenance governed by `RiskConfig.atrSource` (see §4) |
| `DecisionConfig` | see §4 | immutable, `defaults()`, fail-fast validation |
| `RiskConfig` | see §4 | immutable, `defaults()`, fail-fast validation |

Existing inputs reused verbatim: `SwingEvent` (`type() ∈ {Type.HIGH, Type.LOW}`,
`price()`, `previousExtreme()`, `deltaPct()`, `atMillis()`, `fingerprint()` —
`fingerprint()` embeds the timestamp as `TYPE@price#atMillis`), `Quote`
(`last()`, `dayHigh()`, `dayLow()`, `prevClose()`, `dayChangePct()`), and
`SwingDetector.lastLow()` / `lastHigh()` (the last confirmed **opposite** extremes).

---

## 2. DecisionEngine

### 2.1 Input, direction, entry

| ID | Type | Requirement |
|----|------|-------------|
| DEC-001 | **U** | `DecisionEngine.evaluate(...)` shall consume exactly: one `SwingEvent`, one `Quote`, one `double sentimentScore ∈ [-1,+1]`, one `IndicatorContext`, one `DecisionConfig`, and one `long lastSignalAtMillis` (cooldown reference, epoch ms). |
| DEC-002 | **E** | When `SwingEvent.type() == Type.HIGH`, the candidate direction shall be `BUY`. |
| DEC-003 | **E** | When `SwingEvent.type() == Type.LOW`, the candidate direction shall be `SELL`. |
| DEC-004 | **O** | Where `entryPolicy == AT_EXTREME` (default `AT_SIGNAL`), `entry` shall be `SwingEvent.price()`. |
| DEC-005 | **U** | Where `entryPolicy == AT_SIGNAL`, `entry` shall be `Quote.last()` (the current price at confirmation, not the already-reversed extreme). |

### 2.2 Confirmation votes (replaces additive weights)

Each of the two available confirmations yields a vote ∈ {AGREE, DISAGREE, NONE}:

| ID | Type | Requirement |
|----|------|-------------|
| DEC-010 | **U** | Trend vote: `AGREE` when `trendDirection` matches the candidate (`+1` for `BUY`, `-1` for `SELL`); `DISAGREE` when it is opposite; `NONE` when `trendDirection == 0`. |
| DEC-011 | **U** | Sentiment vote: `AGREE` when `sign(sentimentScore)` matches the candidate and `|sentimentScore| ≥ sentimentThreshold`; `DISAGREE` when the sign is opposite and `|sentimentScore| ≥ sentimentThreshold`; `NONE` when `|sentimentScore| < sentimentThreshold`. |
| DEC-012 | **U** | `available` shall be the count of votes that are not `NONE` (0, 1, or 2). |
| DEC-013 | **U** | `agree` shall be the count of votes equal to `AGREE`. |

### 2.3 Confidence

| ID | Type | Requirement |
|----|------|-------------|
| DEC-020 | **U** | `confidence` shall equal `0.0` when `available == 0`, otherwise `agree / available`. |
| DEC-021 | **U** | `confidence` shall therefore always be in `[0.0, 1.0]`, inclusive. |

### 2.4 Gating & emission

| ID | Type | Requirement |
|----|------|-------------|
| DEC-030 | **Uw** | If the candidate direction is not in `allowedDirections`, the engine shall emit `HOLD` with `rejectedReason = "direction not allowed"`. |
| DEC-031 | **E** | When `nowMillis − lastSignalAtMillis < cooldownMillis`, the engine shall emit `HOLD` with `rejectedReason = "cooldown"`, regardless of confidence. |
| DEC-032 | **S** | While within the cooldown window (elapsed since `lastSignalAtMillis` < `cooldownMillis`), the cooldown gate shall reject candidate signals. |
| DEC-033 | **E** | When `confidence ≥ minConfluence` AND no gate rejects, the engine shall emit `direction = candidate`, `rejectedReason = ""`. |
| DEC-034 | **Uw** | If `confidence < minConfluence`, the engine shall emit `HOLD` with `rejectedReason` stating the shortfall: `"confluence below threshold (confidence=X, min=Y)"`. |
| DEC-035 | **Uw** | If `available == 0`, the engine shall emit `HOLD` with `rejectedReason = "insufficient confluence"` (flat trend AND sub-threshold sentiment). |
| DEC-036 | **Uw** | If `agree == 0` while `available > 0` (all available confirmations oppose), the engine shall emit `HOLD` with `rejectedReason` enumerating the opposing votes (e.g. `"trend opposes"`, `"sentiment opposes"`, `"trend and sentiment both oppose"`). |
| DEC-037 | **U** | `confidence` shall be set on the `TradeSignal` for ALL outcomes (including `HOLD`). |
| DEC-038 | **U** | `rationale` shall contain, in order: swing type + price, entry policy and value, trend vote, sentiment vote (score + sign), and the `rejectedReason` when HOLD. |
| DEC-039 | **U** | `DecisionEngine.evaluate` shall be a **pure** function of its arguments — no I/O, no hidden global market state, no persistence. |

> `evaluate` does NOT write to `StateStore`. Persisting the cooldown
> reference (and the alert) is the orchestrator's job — see `CC-030`.

---

## 3. RiskManager

`RiskManager` consumes a `TradeSignal` produced upstream and returns a **new**
completed `TradeSignal` (copy). It never mutates the input (records are immutable).

### 3.1 Stop — BUY

| ID | Type | Requirement |
|----|------|-------------|
| RM-001 | **E** | When the signal is `BUY`, the ATR stop shall be `entry − atrMultiplier × atr`. |
| RM-002 | **U** | When `oppositeExtreme` (the last swing low, `SwingDetector.lastLow()`) is present, the stop shall be clamped **up** to it: `stop = max(entry − atrMultiplier × atr, oppositeExtreme)`. |
| RM-003 | **U** | When `oppositeExtreme` is absent (no swing low confirmed yet), `stop` shall be the unclamped ATR stop. |

### 3.2 Stop — SELL

| ID | Type | Requirement |
|----|------|-------------|
| RM-004 | **E** | When the signal is `SELL`, the ATR stop shall be `entry + atrMultiplier × atr`. |
| RM-005 | **U** | When `oppositeExtreme` (the last swing high, `SwingDetector.lastHigh()`) is present, the stop shall be clamped **down** to it: `stop = min(entry + atrMultiplier × atr, oppositeExtreme)`. |
| RM-006 | **U** | When `oppositeExtreme` is absent, `stop` shall be the unclamped ATR stop. |

> The clamp means "do not place the stop *beyond* the last opposite swing
> extreme" (structure-aware). It is a hard floor/ceiling, not `previousExtreme`.

### 3.3 Target & size

| ID | Type | Requirement |
|----|------|-------------|
| RM-010 | **U** | `stopDistance` shall be `|entry − stop|`. |
| RM-011 | **E** | For `BUY`, `target` shall be `entry + targetRiskReward × stopDistance`. |
| RM-012 | **E** | For `SELL`, `target` shall be `entry − targetRiskReward × stopDistance`. |
| RM-013 | **U** | `riskRewardRatio` shall equal `targetRiskReward` (the ratio is fixed by construction from the target, so `targetRiskReward` is a *target*, not a minimum). |
| RM-014 | **U** | `size` shall equal `equity × (riskPercent / 100) / stopDistance` (`riskPercent` uses ×100 units — `1.0` = 1%). |

### 3.4 Validation, immutability, rejection

| ID | Type | Requirement |
|----|------|-------------|
| RM-020 | **U** | `RiskManager.attachRisk` shall return a **new** `TradeSignal` (copied fields plus filled `stop`/`target`/`size`/`riskRewardRatio`); it shall never change `direction` or the input instance. |
| RM-021 | **U** | `RiskManager.attachRisk` shall be a pure function of its arguments — no I/O. |
| RM-022 | **Uw** | If `atr ≤ 0`, the manager shall reject with `rejectedReason = "no valid ATR"`. |
| RM-023 | **Uw** | If `stopDistance / entry × 100 < minStopDistancePercent`, the manager shall reject with `rejectedReason = "stop too tight"`. |
| RM-024 | **Uw** | If `equity ≤ 0` or `riskPercent <= 0`, the manager shall reject with `rejectedReason = "invalid risk parameters"`. |
| RM-025 | **Uw** | If computed `size < minSize`, the manager shall reject with `rejectedReason = "position size below minimum"`. |

---

## 4. Configuration defaults

Units are explicit: `%` = ×100 percent (matches `Quote.dayChangePct()` /
`SwingDetector`); `0..1` = fraction; `×` = dimensionless ratio; `ms` = milliseconds.

### DecisionConfig

| Field | Default | Units | Meaning |
|-------|---------|-------|---------|
| `minConfluence` | `0.5` | 0..1 | Minimum `confidence` (agree/available) to emit BUY/SELL |
| `sentimentThreshold` | `0.2` | 0..1 | `|score|` below which sentiment is `NONE` (too weak to vote) |
| `cooldownMillis` | `300_000` | ms | 5 min between signals |
| `allowedDirections` | `{BUY, SELL}` | — | Directions the feed/strategy may act on |
| `entryPolicy` | `AT_SIGNAL` | — | `AT_SIGNAL` (`q.last()`) or `AT_EXTREME` (`e.price()`) |

### RiskConfig

| Field | Default | Units | Meaning |
|-------|---------|-------|---------|
| `atrSource` | `DAY_RANGE_PROXY` | — | `TRUE_ATR` (needs candle feed) · `DAY_RANGE_PROXY` (`dayHigh−dayLow`, available now) · `ROLLING_STDEV` |
| `atrMultiplier` | `1.5` | × | Stop distance = 1.5 × ATR |
| `targetRiskReward` | `2.0` | × | Target = 2 × stop distance (2:1) |
| `riskPercent` | `1.0` | % | 1% of equity at risk per trade |
| `equity` | `10_000.0` | price | Account equity for sizing |
| `minStopDistancePercent` | `0.1` | % | Reject if stop < 0.1% of entry |
| `minSize` | `1.0` | units | Minimum position size |

### Validation (both configs)

| ID | Type | Requirement |
|----|------|-------------|
| CFG-001 | **Uw** | If `minConfluence ∉ [0,1]`, `sentimentThreshold ∉ [0,1)`, or `cooldownMillis < 0`, `DecisionConfig` construction shall throw `IllegalArgumentException`. |
| CFG-002 | **Uw** | If `atrMultiplier ≤ 0`, `targetRiskReward < 1`, `riskPercent ∉ (0,100]`, `minStopDistancePercent < 0`, `minSize ≤ 0`, or `equity ≤ 0`, `RiskConfig` construction shall throw `IllegalArgumentException`. |

---

## 5. Cross-cutting requirements

| ID | Type | Requirement |
|----|------|-------------|
| CC-030 | **U** | The orchestrator (not the engine) shall persist the alert on a non-HOLD signal by extending the existing `StateStore.recordAlert(String fingerprint)` to also store `lastAlertAtMillis` (the `SwingEvent.atMillis()` already embedded in the fingerprint), exposed via `lastAlertAtMillis()`. Cooldown reads this single timestamp — no second dedup mechanism. |
| CC-031 | **U** | `direction == HOLD` signals shall be dropped silently by the delivery layer (no email) but logged at INFO with the `rejectedReason`. |
| CC-032 | **U** | Emitted BUY/SELL emails shall include: direction, entry, stop, target, size, confidence, riskRewardRatio, and the full `rationale` list. |
| CC-033 | **U** | Percent fields shall use ×100 units (matching `Quote.dayChangePct()` and `SwingDetector`); scores/confidence/probabilities shall use 0..1 fractions; ratios are dimensionless. Every config field shall document its units (§4). |
| CC-034 | **U** | Config precedence shall be `--flag > env > default`, **per field** — env support is not uniform (mirroring `BotConfig`, where only a subset of fields read env). The field table shall list which layers apply. |
| CC-035 | **U** | Both components shall be deterministic given identical inputs — unit-testable offline without Ollama or network, consistent with the existing `mvn test` suite. |
| CC-036 | **U** | `sentimentScore` shall be supplied by a caller owning a `SentimentAggregator` and passing `score(symbol)`. When the symbol has no news (`score == 0.0`), the sentiment vote is `NONE` (|score| < threshold); the trade may still emit on trend agreement alone. This is intentional and documented. |
| CC-037 | **U** | ATR provenance shall follow `atrSource`: `TRUE_ATR` requires a candle/bar feed (not yet present — future `MarketDataProvider` extension such as Finnhub `/stock/candle`); `DAY_RANGE_PROXY` and `ROLLING_STDEV` are computable from the current `Quote`/sample stream today. |
| CC-038 | **U** | No API keys or credentials in code — environment-only, matching the repository convention. |

---

## 6. Verification matrix

| Requirement group | Test scenario (offline, deterministic) |
|-------------------|----------------------------------------|
| DEC-002..DEC-005 | `SwingEvent(Type.HIGH, 105.0, …)` + `entryPolicy=AT_EXTREME` → `BUY`, `entry=105.0`; with `AT_SIGNAL` and `q.last()=104.2` → `entry=104.2`. |
| DEC-010..DEC-013 | HIGH, `trend=+1`, `score=+0.8` → `available=2`, `agree=2`. HIGH, `trend=0`, `score=+0.1` (τ=0.2) → `available=0`. |
| DEC-020..DEC-021 | `available=2, agree=1` → `confidence=0.5`; `available=0` → `confidence=0.0`. |
| DEC-033 / DEC-034 | `confidence=1.0 ≥ 0.5` → `BUY`, empty `rejectedReason`. `confidence=0.5 ≥ 0.5` (borderline) → `BUY`. `confidence<minConfluence` → `HOLD`. |
| DEC-035 | `available=0` → `HOLD "insufficient confluence"`. |
| DEC-036 | HIGH, `trend=−1`, `score=−0.5` → `agree=0`, `available=2` → `HOLD "trend and sentiment both oppose"`. HIGH, `trend=−1`, `score=+0.1` → `available=1(agree=0)` → `HOLD "trend opposes"`. |
| Sentiment now decisive (B1 fix) | HIGH, `trend=0`, `score=+0.9` → `available=1, agree=1 → confidence=1.0 → BUY` on sentiment alone. |
| DEC-030 | `allowedDirections={BUY}`, LOW event → `HOLD "direction not allowed"`. |
| DEC-031 / DEC-032 | emit at `t=0` with `lastSignalAtMillis=0`, `now=1000`, `cooldown=300000` → `HOLD "cooldown"`. |
| RM-001..RM-003 | `BUY`, `entry=100`, `atr=2`, `mult=1.5`, `lastLow=96` → ATR stop `97`, clamp `max(97,96)=97`. `atr=5` → ATR stop `92.5` → clamped to `96`. `lastLow=null` → `97`. |
| RM-004..RM-006 | `SELL`, `entry=100`, `atr=2`, `lastHigh=104` → ATR stop `103`, clamp `min(103,104)=103`. |
| RM-010..RM-014 | `BUY`, `stop=97` → `stopDistance=3`, `target=106` (R:R 2.0), `size=10000×(1.0/100)/3≈33.3`. |
| RM-022 | `atr=0` → reject "no valid ATR". |
| RM-023 | `entry=100`, `stopDistance=0.05` (`minStopDistancePercent=0.1` → threshold 0.1%) → reject "stop too tight". |
| RM-025 | `size=0.4 < minSize=1.0` → reject "position size below minimum". |
| CFG-001 / CFG-002 | `minConfluence=1.5` → throws; `atrMultiplier=0` → throws. |
| CC-030 | Save state → reload `StateStore` → `lastAlertAtMillis()` restored. |
| CC-031 | `HOLD` passed to delivery stub → no send, INFO log present. |

---

## 7. Non-goals (out of scope for this spec)

- Indicator *computation* (RSI/EMA/ATR formulas) — only the `IndicatorContext`
  **contract** is in scope; the indicator module has its own spec. ATR *data
  provenance* is in scope via `atrSource` (CC-037).
- Volume confirmation — `Quote` carries no volume; a useful next step but
  requires a `MarketDataProvider` extension first.
- Order execution / broker integration / paper-trading ledger.
- Backtesting infrastructure (though both components are designed to be usable
  from the existing `CsvReplayProvider`).