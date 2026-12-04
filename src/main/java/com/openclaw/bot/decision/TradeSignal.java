/* (C)2026 */
package com.openclaw.bot.decision;

import java.util.List;

/**
 * Immutable outcome of the decision pipeline. Produced by {@link DecisionEngine} with
 * stop/target/size unfilled, then completed by {@code RiskManager.attachRisk}.
 *
 * <p>{@code rejectedReason} empty means the signal is actionable (BUY/SELL); a non-empty reason
 * means HOLD.
 */
public record TradeSignal(
    Direction direction,
    double entry,
    double stop,
    double target,
    double size,
    double confidence,
    double riskRewardRatio,
    List<String> rationale,
    String rejectedReason) {

  public enum Direction {
    BUY,
    SELL,
    HOLD
  }

  public TradeSignal {
    rationale = List.copyOf(rationale);
  }

  public boolean actionable() {
    return rejectedReason == null || rejectedReason.isEmpty();
  }
}
