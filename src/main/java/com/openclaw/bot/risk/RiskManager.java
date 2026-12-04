/* (C)2026 */
package com.openclaw.bot.risk;

import com.openclaw.bot.decision.TradeSignal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure risk manager: completes a {@link TradeSignal} with an ATR-based stop (clamped to the last
 * opposite swing extreme), a target at a fixed reward:risk ratio, and fixed-fraction position
 * sizing. Returns a <em>new</em> signal; never mutates the input.
 *
 * <p>Implements EARS RM-001..RM-025. {@link #attachRisk} performs no I/O.
 */
public final class RiskManager {

  private RiskManager() {}

  /**
   * Attaches stop/target/size to an actionable signal, or rejects it with a reason.
   *
   * @param signal the BUY/SELL signal from the decision engine (HOLD input passes through)
   * @param atr the current ATR (must be > 0)
   * @param oppositeExtreme last confirmed opposite swing extreme ({@code SwingDetector.lastLow()}
   *     for BUY, {@code lastHigh()} for SELL); {@code null} if none
   * @param cfg risk configuration
   * @return a new completed signal, or a HOLD with {@code rejectedReason} set on rejection
   */
  public static TradeSignal attachRisk(
      TradeSignal signal, double atr, Double oppositeExtreme, RiskConfig cfg) {

    if (signal.direction() == TradeSignal.Direction.HOLD) {
      return signal;
    }

    if (atr <= 0.0) {
      return reject(signal, "no valid ATR");
    }
    if (cfg.equity() <= 0.0 || cfg.riskPercent() <= 0.0) {
      return reject(signal, "invalid risk parameters");
    }
    if (signal.entry() <= 0.0) {
      return reject(signal, "invalid risk parameters");
    }

    double entry = signal.entry();
    double stop;
    if (signal.direction() == TradeSignal.Direction.BUY) {
      stop = entry - cfg.atrMultiplier() * atr;
      if (oppositeExtreme != null) stop = Math.max(stop, oppositeExtreme);
    } else {
      stop = entry + cfg.atrMultiplier() * atr;
      if (oppositeExtreme != null) stop = Math.min(stop, oppositeExtreme);
    }

    double stopDistance = Math.abs(entry - stop);
    if (stopDistance == 0.0) {
      return reject(signal, "stop too tight");
    }
    if (stopDistance / entry * 100.0 < cfg.minStopDistancePercent()) {
      return reject(signal, "stop too tight");
    }

    double target =
        signal.direction() == TradeSignal.Direction.BUY
            ? entry + cfg.targetRiskReward() * stopDistance
            : entry - cfg.targetRiskReward() * stopDistance;

    double size = cfg.equity() * (cfg.riskPercent() / 100.0) / stopDistance;
    if (size < cfg.minSize()) {
      return reject(signal, "position size below minimum");
    }

    List<String> rationale = new ArrayList<>(signal.rationale());
    rationale.add(
        "stop="
            + fmt(stop)
            + " target="
            + fmt(target)
            + " size="
            + String.format(Locale.ROOT, "%.2f", size));

    return new TradeSignal(
        signal.direction(),
        entry,
        stop,
        target,
        size,
        signal.confidence(),
        cfg.targetRiskReward(),
        rationale,
        "");
  }

  private static TradeSignal reject(TradeSignal s, String reason) {
    List<String> rationale = new ArrayList<>(s.rationale());
    rationale.add(reason);
    return new TradeSignal(
        TradeSignal.Direction.HOLD,
        s.entry(),
        0.0,
        0.0,
        0.0,
        s.confidence(),
        0.0,
        rationale,
        reason);
  }

  private static String fmt(double v) {
    return String.format(Locale.ROOT, "%.2f", v);
  }
}
