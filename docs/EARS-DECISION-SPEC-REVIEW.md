# Review — `EARS-DECISION-SPEC.md` (DecisionEngine + RiskManager)

**Date:** 2026-12-03
**Reviewed files:** `docs/EARS-DECISION-SPEC.md`, `review/EARS-DECISION-SPEC.md` (identical copies)
**Method:** CodeGraph + direct-read verification against `com.openclaw.bot.*`, `market/`, `swing/`, `state/`, `config/`, `sentiment/`.
**Verdict:** Sound shape and direction; **6 findings block implementation as written** (3 contract mismatches, 3 design flaws), plus data-provenance gaps and several concrete "better ways" called out below.

Severity legend: 🔴 Critical (blocks correct implementation) · 🟠 High · 🟡 Medium · ⚪ Low/nit.

---

## A. Contract mismatches — the spec contradicts the codebase it targets

### A1 🔴 `SwingEvent.type` is a nested enum, not a bare constant
- Spec: §1 and `DEC-002`/`DEC-003` write `SwingEvent.type == HIGH` / `LOW`, and the §6 matrix writes `SwingEvent(HIGH, 105.0, …)`.
- Code: `SwingEvent.Type` is a **nested** enum — `SwingEvent.Type.HIGH`, `SwingEvent.Type.LOW` (`swing/SwingEvent.java:11`). `type` is `Type`, not a String.
- Fix: rewrite `DEC-002`/`DEC-003` as `SwingEvent.type() == Type.HIGH`.

### A2 🔴 `previousExtreme` is the wrong stop anchor (semantic bug)
- Spec: `RM-001` sets the BUY stop to `max(entry − atrMultiplier×atr, entry − previousExtreme)` and calls it "never beyond the swing structure".
- Code: `previousExtreme` is the previous **same-type** extreme — for a HIGH event it is the *previous swing high* (`SwingDetector.accept`, lines 120–127), for a LOW the *previous swing low* (137–144). `SwingEvent.previousExtreme()` therefore reports the **distance already gained** (new high − old high), not a downside support level.
- Consequence: for a BUY at a new high, `entry − previousExtreme` = the *upside* move just completed, used as a stop distance. That is not a structural floor; it is a resistance that was just broken.
- Correct anchor already exists and is unused: the **opposite** extreme (`SwingDetector.lastLow()` for longs, `lastHigh()` for shorts — `SwingDetector.java:57,66`).
- Fix: re-spec `RiskManager.attachRisk` to take `oppositeExtreme` (lastLow for BUY / lastHigh for SELL), not `previousExtreme`. Optionally add a `preferStructuralStop` flag to choose ATR vs. swing-low stop.

### A3 🟠 Percent-unit convention is inconsistent
- Spec: `CC-033` mandates *decimal fractions* ("0.01 = 1%"; `riskPct = 0.01`).
- Code: existing pipeline uses **×100 percent** everywhere — `Quote.dayChangePct()` returns `(last−prevClose)/prevClose*100.0`; `SwingDetector.pctDiff()` multiplies by 100 and is compared against `swingMinDeltaPct = 0.05` (i.e. **0.05%**, not 5%).
- Consequence: two incompatible unit systems in one pipeline. Whoever reads `0.05` in config vs `0.05` in the spec will write the wrong stop/target by 100×.
- Fix: adopt **one** convention. Either (a) match the codebase (percent ×100; `riskPct=1` = 1%) or (b) migrate `dayChangePct`/`pctDiff` to fractions and rename the fields (`dayChange`, `deltaRatio`) — a wider refactor. Pick (a) for least churn, and state units explicitly per field in the config table.

### A4 🟡 "Matches BotConfig style" is not the guarantee you think
- Spec: `CC-034` says precedence `--flag > env > default`, "matching the existing `BotConfig` style".
- Code: `BotConfig.Builder` reads env only for a **subset** (Ollama, SMTP, mail, Finnhub key, state, capture — `BotConfig.java:129–144`); `intervalSeconds`, `demo`, `once`, `replay*`, `swingConfirm`, `swingMinDeltaPct` have hardcoded defaults with **no env lookup** (`:124,145–146`).
- Fix: in `DecisionConfig`/`RiskConfig`, enumerate per-field which layers exist (flag/env/default), and don't claim env support uniformly.

---

## B. Design flaws in the scoring/gating/state logic

### B1 🔴 Sentiment almost never changes the decision
- Spec intent (§0): "wire sentiment in." Reality with defaults `swingWeight=0.25, trendWeight=0.40, sentimentWeight=0.35, minConfluence=0.60`:
  - Swing always contributes `0.25`.
  - Trend agreement alone → `0.25 + 0.40 = 0.65 ≥ 0.60` ✅ (passes regardless of sentiment).
  - No trend → `0.25 + 0.35·|s| ≥ 0.60` ⇒ `|s| ≥ 1.0`, i.e. sentiment must be *exactly* ±1.0.
- Consequence: sentiment is a no-op; the engine is effectively a trend filter. This undermines the feature's raison d'être.
- Fix (see **D1**): prefer a confluence-count / veto rule over fixed additive weights, or split the "must have a swing trigger" from "confirmations".

### B2 🟠 "Bounded [0,1]" is misleading
- `DEC-013` says confidence is bounded `[0,1]`. With mandatory swing contribution, the true range is `[swingWeight, 1.0]` = `[0.25, 1.0]`. A flat trend + neutral sentiment still yields `0.25`.
- Fix: state the real range, or (better) replace with the D1 rule where confidence is a meaningfully normalized confluence measure.

### B3 🟠 `DEC-026` (pure function) contradicts `DEC-027` (records to StateStore)
- `DEC-026` requires `evaluate` to be pure (no I/O); `DEC-027` requires the engine to write `lastSignalAtMillis` to `StateStore`. A pure function cannot persist.
- Fix (see **D3**): make `evaluate` pure and return the data the caller needs; the orchestrator (`NasdaqBot`) persists — exactly how the existing `handleEvent` calls `state.recordAlert(...)` rather than the detector doing I/O.

### B4 🟡 Cooldown re-implements the existing fingerprint dedup
- `StateStore.lastAlertFingerprint` already suppresses duplicate alerts (`NasdaqBot.handleEvent:144–147`). The fingerprint embeds the timestamp: `fingerprint() = TYPE@price#atMillis` (`SwingEvent.java:16–22`).
- The proposed `lastSignalAtMillis` field (`CC-030`) is therefore largely redundant; cooldown can be derived from the fingerprint's `#atMillis`.
- Fix (see **D4**): derive cooldown from the existing timestamp, or keep the new field but explicitly document its relationship to `lastAlertFingerprint` to avoid double dedup.

### B5 🟡 RiskManager clamp direction is backwards given the anchor
- Even setting aside A2: for a long, a **lower** stop is a **wider** (more conservative) stop. `max(entry − atr×m, entry − X)` selects the **higher/tighter** stop. The comment "never beyond the swing structure" implies the opposite (don't let the stop go *too far below* structure).
- With the *correct* anchor (`lastLow`), the "don't go below support" clamp is `stop = max(atrStop, support)` — tight-to-support, which is a legitimate *choice*, but the semantics must be spelled out, and it must use `lastLow`/`lastHigh`, not `previousExtreme`.

### B6 🟡 `entry = SwingEvent.price()` assumes an impossible fill
- `DEC-004` sets entry to the swing extreme. A fractal swing is only confirmed `confirm` bars after the pivot (`SwingDetector`: window of `2·confirm+1`); by then `q.last()` has moved on. Filling at the already-printed, already-reversed extreme is unrealistic.
- Fix (see **D5**): add an `entryPolicy` (`AT_EXTREME` vs `AT_SIGNAL`), default `AT_SIGNAL` (`q.last()`).

### B7 ⚪ `minRiskReward` is a fixed target, not a minimum
- `RM-005`/`RM-006`: `target = entry + minRiskReward×stopDistance`, so the realized ratio is **always exactly** `minRiskReward` — it can never be "better than minimum".
- Fix: rename to `targetRiskReward` (or `riskRewardTarget`), and reserve "min" for a *gate* that rejects if the achievable ratio is below a floor.

---

## C. Data-provenance gaps — inputs the spec hard-depends on that do not exist

### C1 🔴 No ATR producer exists
- Every `RM-*` requirement consumes `IndicatorContext.atr`, but `Quote` is a single snapshot (`last/prevClose/dayHigh/dayLow`); there is **no bar series** anywhere, and `FinnhubClient` never calls `/stock/candle`. ATR is un-buildable as currently wired.
- §7 excludes indicator *computation* from scope, but does not call out that the *data* is also absent — so RiskManager cannot be implemented at all until a bar-series/ATR source is added.
- Fix (see **D7**): add an explicit `atrSource` decision with an interim price-range proxy (e.g. rolling `dayHigh−dayLow` or sample stdev) so RM is implementable today.

### C2 🟠 `sentimentScore` has no wired producer in the bot
- `SentimentAggregator` is a **standalone** subsystem — the tick loop (`NasdaqBot`) never calls `score(symbol)` (TECHNICAL.md §2; `NasdaqBot` references sentiment only inside the narrative prompt). The §0 diagram assumes wiring that doesn't exist.
- Fix: state the wiring prerequisite explicitly (a caller must own a `SentimentAggregator` and pass `score()` in), or keep DecisionEngine agnostic by accepting `sentimentScore` as a plain parameter (already done in `DEC-001`) and document who supplies it.

### C3 🟡 No volume, no historical bars
- `Quote` has no volume; there is no OHLC candle endpoint in use. Any volume/ATR/multi-timeframe won't work until `MarketDataProvider` is extended (Finnhub `/stock/candle`, `/quote` volume field).

---

## D. Better ways to build this (concrete improvements)

| ID | Replaces | Recommendation |
|----|----------|----------------|
| **D1** | `B1`, `DEC-010..015` | Replace additive fixed weights with a **confluence-count / veto rule**: `BUY ⇒ SwingEvent=HIGH` AND (`trend>0` OR `sentimentScore > +τ`); **veto** when trend and sentiment are both opposite; confidence = fraction of non-swing conditions that agree, clamped. Simpler, more testable, and sentiment actually moves outcomes. |
| **D2** | `DEC-012` | Make opposite-side sentiment a **reducer/veto** (subtract or reject), not just "neutral = 0". More decision-relevant than ignoring disagreement. |
| **D3** | `B3`, `DEC-026/027` | Keep `evaluate` pure; return `TradeSignal` + a `cooldownConsumed` flag; let `NasdaqBot` persist via `state.recordAlert(...)` (mirrors current `handleEvent`). |
| **D4** | `B4`, `CC-030` | Derive cooldown from `lastAlertFingerprint`'s `#atMillis` (or reuse `lastTickMillis`) instead of a new StateStore field; if a new field is kept, document its relation to the fingerprint. |
| **D5** | `B6`, `DEC-004` | Add `entryPolicy ∈ {AT_EXTREME, AT_SIGNAL}`, default `AT_SIGNAL`. |
| **D6** | — | Add `allowedDirections ⊆ {BUY,SELL}` to `DecisionConfig` (default both). The feed is index/equity oriented; long-only operators need to suppress SELL. |
| **D7** | `C1` | Add `atrSource ∈ {TRUE_ATR, DAY_RANGE_PROXY, ROLLING_STDEV}` with an interim proxy so RiskManager is implementable before a candle feed exists. |
| **D8** | `A3`, `CC-033` | Unify percent units. Recommend adopting the codebase convention (×100, with `riskPct=1` = 1%) and documenting per-field units in the config table. |
| **D9** | `DEC-014/015` | Complete validation: `minConfluence ∈ [0,1]`, `cooldown ≥ 0`, `atrMultiplier > 0`, `targetRiskReward ≥ 1`, `riskPct ∈ (0,1]`, and round `size` to whole units (lot/contract multiples). |
| **D10** | — | `TradeSignal` is a `record` (immutable); `RM-022` "fills" must be specified as "returns a **new** `TradeSignal` (copy) with stop/target/size/R:R added", not mutation. |
| **D11** | process | `docs/` and `review/` copies are byte-identical and will drift. Keep one canonical file and replace the other with a one-line pointer (or a symlink), and add a "Canonical: ..." header. |

---

## E. Minimal nits

- `RM-001` signature uses `prevExtreme`, body uses `previousExtreme` — inconsistent param naming.
- §6 matrix uses pseudo-constructor `SwingEvent(HIGH, 105.0, …)`; align with the record/type in §1 (see A1).
- §1 table doesn't note that `TradeSignal` is immutable, which matters to `RM-022` (see D10).
- `DEC-022`/`DEC-023` both describe the cooldown; consolidate into one Event-driven + one State-driven requirement to avoid ambiguity.

---

## F. Summary of required edits (priority order)

1. **A2 + B5** — redefine the stop anchor to the opposite extreme (`lastLow`/`lastHigh`); restate clamp semantics.
2. **B1 + D1** — replace the additive weight scheme with a confluence-count / veto rule.
3. **A1** — correct the enum type references.
4. **A3 + D8** — fix the percent-unit convention.
5. **C1 + D7** — add an ATR data source/provenance requirement.
6. **B3 + D3** — resolve the pure-function vs persistence contradiction.
7. **B4 + D4** — reconcile cooldown with existing fingerprint dedup.
8. **B6 + D5** — entry policy.
9. **D6, D9, D10, D11** — direction whitelist, full validation, immutable copy semantics, de-duplicate files.

No implementation code was changed; findings only.

---

## G. Resolution status (updated 2026-12-03)

All findings in section F were applied to the canonical spec
(`docs/EARS-DECISION-SPEC.md`, now revision 2):

| Section F item | Finding(s) | Applied as |
|----------------|-----------|------------|
| 1 | A2, B5 | `RM-001..RM-006` — stop anchor is the **opposite** extreme (`lastLow`/`lastHigh`), with `max`/`min` clamp to structure; `previousExtreme` removed |
| 2 | B1, D1, D2 | `DEC-010..DEC-036` — additive weights replaced by vote + veto + `agree/available` confidence |
| 3 | A1 | `SwingEvent.Type.HIGH`/`LOW` throughout |
| 4 | A3, D8 | `CC-033` + `§4` units column — ×100 percents adopted (codebase convention); `riskPercent=1.0` |
| 5 | C1, D7 | `CC-037` + `atrSource` config (`DAY_RANGE_PROXY` default) |
| 6 | B3, D3 | `DEC-039` (pure) + `CC-030` (orchestrator persists via extended `recordAlert`) |
| 7 | B4, D4 | `CC-030` — cooldown derives from `lastAlertAtMillis` already inside the fingerprint |
| 8 | B6, D5 | `DEC-004`/`DEC-005` — `entryPolicy AT_SIGNAL` default |
| 9 | D6, D9, D10, D11 | `allowedDirections`; `CFG-001`/`CFG-002` full validation; `RM-020` immutable copy; duplicate spec/review copies collapsed to pointers in `review/` |