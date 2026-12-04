# Tasks

## 1. Shared types & configuration

- [x] 1.1 Create `com.openclaw.bot.decision.TradeSignal` (immutable record: `direction`, `entry`, `stop`, `target`, `size`, `confidence`, `riskRewardRatio`, `rationale`, `rejectedReason`) and `Direction` enum (`BUY`, `SELL`, `HOLD`); verify `mvn -q compile` succeeds and a unit test asserts getters and immutability (no setters, final fields)
- [x] 1.2 Create `IndicatorContext` record (`atr`, `trendDirection`); verify compilation and a constructor/getter unit test
- [x] 1.3 Implement `DecisionConfig` record + builder validating per CFG-001 (minConfluence ∈ [0,1], sentimentThreshold ∈ [0,1), cooldownMillis ≥ 0) and provide `defaults()`; verify unit tests: each invalid value throws `IllegalArgumentException`, defaults build successfully
- [x] 1.4 Implement `RiskConfig` record + builder validating per CFG-002 (atrMultiplier > 0, targetRiskReward ≥ 1, riskPercent ∈ (0,100], minStopDistancePercent ≥ 0, minSize > 0, equity > 0) and provide `defaults()`; verify unit tests: each invalid value throws `IllegalArgumentException`, defaults build successfully

## 2. DecisionEngine

- [x] 2.1 Implement `DecisionEngine.evaluate(...)` as a pure function (DEC-001..039): direction from swing type, entry policy, trend/sentiment votes, `agree/available` confidence, whitelist/cooldown/confluence gates, rationale; verify unit tests mirror the EARS matrix §6 decision rows (full agreement → 1.0, split → 0.5, none → 0.0, below threshold, all-veto, whitelist rejection, cooldown rejection)
- [x] 2.2 Verify purity (DEC-039): no I/O, no hidden state, no persistence; verify via a test that runs `evaluate` twice with identical args and asserts identical signals and that no files are created/touched

## 3. RiskManager

- [x] 3.1 Implement `RiskManager.attachRisk(...)` returning a **new** completed `TradeSignal` (RM-001..025): ATR stop with opposite-extreme clamp for BUY/SELL, target = entry ± targetRiskReward × stopDistance, size = equity × riskPercent/100 ÷ stopDistance; verify unit tests for buy/sell stops, clamps (present/absent opposite extreme), targets, sizing, and all four rejection reasons (no valid ATR, stop too tight, invalid risk parameters, size below minimum)
- [x] 3.2 Verify immutability and purity (RM-020/021): test asserts input signal unchanged and a distinct instance returned, and that no I/O occurs

## 4. IndicatorProvider (ATR proxy)

- [x] 4.1 Implement `IndicatorProvider` producing `IndicatorContext` from a `Quote` and the last N samples: `DAY_RANGE_PROXY` (default) → atr = dayHigh − dayLow; `ROLLING_STDEV` → stdev of sample prices; trendDirection = sign of EMA slope with flat deadband; verify unit tests: exact day-range value, flat slope → 0, up/down slope → +1/−1

## 5. StateStore extension

- [x] 5.1 Add `lastAlertAtMillis` field (default −1) to state JSON; derive and persist it in `recordAlert(fingerprint)` from the fingerprint's `#atMillis`; verify unit test: save/reload round-trip restores value, and a legacy state file without the field loads with −1; `SeenStoreTest` and existing state tests stay green

## 6. Config wiring

- [x] 6.1 Add `DecisionConfig`/`RiskConfig` to `BotConfig.Builder` (defaults from §4 of the EARS spec) with `--decision-min-confluence`, `--decision-sentiment-threshold`, `--decision-cooldown-ms`, `--decision-allowed-directions`, `--decision-entry-policy`, `--risk-atr-source`, `--risk-atr-multiplier`, `--risk-target-rr`, `--risk-percent`, `--risk-equity`, `--risk-min-size`, `--risk-min-stop-distance-pct` flags in `Main` (env fallbacks where defined per CC-034); verify `mvn -q compile` and `java -jar target/nasdaq-swing-bot-0.1.0.jar --help` lists the new flags and `BotConfig.describe()` includes decision/risk values

## 7. Orchestration wiring

- [x] 7.1 Implement `TradeDecider` facade composing `DecisionEngine` + `RiskManager` + `IndicatorProvider` into a single call; verify unit test with stubbed inputs returns a completed `TradeSignal`
- [x] 7.2 Wire `NasdaqBot.handleEvent` through `TradeDecider`: HOLD → INFO log with `rejectedReason` and no email; BUY/SELL → email containing direction, entry, stop, target, size, confidence, R:R, rationale, then `state.recordAlert(...)`; verify `DemoPipelineTest` stays green and a new integration test asserts HOLD sends nothing and BUY email contains all trade fields
- [x] 7.3 Wire optional `SentimentAggregator.score(symbol)` into the decider (absent → 0.0, sentiment vote NONE); verify tests with an aggregator stub and with null aggregator produce the expected sentiment vote

## 8. Integration verification

- [x] 8.1 Run full `mvn test` suite; all existing + new tests green; `mvn spotless:check` passes (run `mvn spotless:apply` if formatting drift)

## Workflow follow-up

- Archive the change after review requirements are satisfied.
- Verify the archived result and sync main specs if applicable.
