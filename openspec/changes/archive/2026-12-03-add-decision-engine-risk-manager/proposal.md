# Proposal

## Why

The bot detects swing highs/lows (`SwingDetector`) and narrates them
(`OllamaClient`), but never **decides**: it emits alerts without entry, stop,
target, size, or confidence, and its `sentiment` subsystem
(`SentimentAggregator.score()`) is standalone — nothing consumes it. A trader
receives a description, not an actionable trade decision. This change closes
that gap with a deterministic decision engine and a risk manager, both defined
by `docs/EARS-DECISION-SPEC.md` (Revision 2).

## What Changes

- **Add `DecisionEngine`** — a pure function that fuses swing event, trend, and
  sentiment into a confluence score (vote/veto rule) and emits a `TradeSignal`
  (`BUY`/`SELL`/`HOLD`) with confidence, rationale, and rejection reasons.
  Applies direction whitelist, cooldown, and confluence gates.
- **Add `RiskManager`** — a pure function that completes a signal with
  ATR-based stop (clamped to the last opposite swing extreme), target at a
  fixed reward:risk ratio, and fixed-fraction position size; rejects on
  invalid ATR, stop-too-tight, or sub-minimum size.
- **Wire into `NasdaqBot`** — on a confirmed swing event, evaluate a signal,
  attach risk, then deliver non-HOLD signals and persist the alert timestamp.
- **Extend `StateStore`** — persist `lastAlertAtMillis` via the existing
  `recordAlert(fingerprint)` so cooldown survives restarts (no second dedup
  mechanism).
- **Behavioral change**: `HOLD` signals are logged at INFO and never emailed.
  BUY/SELL emails now include entry, stop, target, size, confidence, R:R, and
  rationale.
- **Config**: new `DecisionConfig` / `RiskConfig` with flag/env/default
  precedence per field, following `BotConfig` conventions.

## Capabilities

### New Capabilities

- `decision-engine`: evaluates market events (swing, trend, sentiment) and
  emits trade signals with confidence and rejection rationale.
- `risk-manager`: computes stop, target, position size, and reward:risk for a
  signal, with structural and ATR-based guards.

### Modified Capabilities

None — the project has no existing specs (`openspec/specs/` is empty). The
`StateStore.lastAlertAtMillis` persistence is owned by the `decision-engine`
capability (cooldown state), not a separate spec.

## Impact

- **Code (new):** `com.openclaw.bot.decision.DecisionEngine`,
  `TradeSignal`, `DecisionConfig`; `com.openclaw.bot.risk.RiskManager`,
  `RiskConfig`; shared `IndicatorContext`.
- **Code (modified):** `NasdaqBot` (`handleEvent` wiring), `StateStore`
  (`lastAlertAtMillis`), `BotConfig` (decision/risk config fields).
- **Tests:** offline JUnit 5 unit tests per EARS verification matrix; the
  existing `DemoPipelineTest` remains green (decision path is opt-in via wiring).
- **Dependencies:** none new (JDK `HttpClient`, existing Jackson). ATR uses
  the `DAY_RANGE_PROXY` source until a candle feed exists (`TRUE_ATR` later).
- **Docs:** `docs/EARS-DECISION-SPEC.md` is the originating spec; this change
  implements it.
