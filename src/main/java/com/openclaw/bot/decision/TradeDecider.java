/* (C)2026 */
package com.openclaw.bot.decision;

import com.openclaw.bot.market.Quote;
import com.openclaw.bot.risk.RiskConfig;
import com.openclaw.bot.risk.RiskManager;
import com.openclaw.bot.swing.SwingEvent;

/**
 * Facade composing {@link DecisionEngine} → {@link RiskManager} into a single call. Produces a
 * final, completed {@link TradeSignal} (or a HOLD with a rejection reason).
 *
 * <p>Pure function — no I/O, no hidden state.
 */
public final class TradeDecider {

  private TradeDecider() {}

  /**
   * Runs the full decision + risk pipeline.
   *
   * @param event confirmed swing event (trigger)
   * @param quote current quote
   * @param sentimentScore aggregate sentiment in [-1,+1] (0.0 when absent)
   * @param ind indicator context (ATR, trend)
   * @param decisionCfg decision configuration
   * @param riskCfg risk configuration
   * @param lastSignalAtMillis last non-HOLD signal time (epoch ms; -1 if none)
   * @param nowMillis current time (epoch ms)
   * @param oppositeExtreme last confirmed opposite extreme ({@code SwingDetector.lastLow()} for
   *     BUY, {@code lastHigh()} for SELL); may be null
   * @return completed signal (BUY/SELL with stop/target/size) or HOLD with a reason
   */
  public static TradeSignal decide(
      SwingEvent event,
      Quote quote,
      double sentimentScore,
      IndicatorContext ind,
      DecisionConfig decisionCfg,
      RiskConfig riskCfg,
      long lastSignalAtMillis,
      long nowMillis,
      Double oppositeExtreme) {

    TradeSignal signal =
        DecisionEngine.evaluate(
            event, quote, sentimentScore, ind, decisionCfg, lastSignalAtMillis, nowMillis);
    if (signal.direction() == TradeSignal.Direction.HOLD) {
      return signal;
    }
    return RiskManager.attachRisk(signal, ind.atr(), oppositeExtreme, riskCfg);
  }
}
