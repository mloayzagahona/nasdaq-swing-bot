/* (C)2026 */
package com.openclaw.bot.decision;

import com.openclaw.bot.market.Quote;
import com.openclaw.bot.swing.SwingEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure decision engine: fuses a swing event, trend and sentiment votes into a confluence score and
 * emits a {@link TradeSignal}. Stateless — cooldown state is passed in, never stored.
 *
 * <p>Implements EARS DEC-001..DEC-039. {@link #evaluate} performs no I/O and has no hidden state.
 */
public final class DecisionEngine {

  private enum Vote {
    AGREE,
    DISAGREE,
    NONE
  }

  private DecisionEngine() {}

  /**
   * Evaluates a trade candidate.
   *
   * @param event the confirmed swing event (trigger)
   * @param quote the current quote (entry when AT_SIGNAL)
   * @param sentimentScore aggregate sentiment in [-1,+1] (0.0 = no signal)
   * @param ind indicator context (ATR, trend direction)
   * @param cfg decision configuration
   * @param lastSignalAtMillis timestamp of the last non-HOLD signal (epoch ms; -1 if none)
   * @param nowMillis current time (epoch ms) for the cooldown check
   * @return a BUY/SELL signal with stop/target/size unfilled, or a HOLD with a rejection reason
   */
  public static TradeSignal evaluate(
      SwingEvent event,
      Quote quote,
      double sentimentScore,
      IndicatorContext ind,
      DecisionConfig cfg,
      long lastSignalAtMillis,
      long nowMillis) {

    TradeSignal.Direction candidate =
        event.type() == SwingEvent.Type.HIGH
            ? TradeSignal.Direction.BUY
            : TradeSignal.Direction.SELL;

    double entry =
        cfg.entryPolicy() == DecisionConfig.EntryPolicy.AT_EXTREME ? event.price() : quote.last();

    // Gate: direction whitelist
    if (!cfg.allowedDirections().contains(candidate)) {
      return hold(candidate, entry, 0.0, List.of("direction not allowed"), "direction not allowed");
    }

    // Gate: cooldown
    if (nowMillis - lastSignalAtMillis < cfg.cooldownMillis()) {
      return hold(candidate, entry, 0.0, List.of("cooldown"), "cooldown");
    }

    Vote trend = trendVote(ind.trendDirection(), candidate);
    Vote sentiment = sentimentVote(sentimentScore, cfg.sentimentThreshold(), candidate);

    int available = 0;
    int agree = 0;
    if (trend != Vote.NONE) {
      available++;
      if (trend == Vote.AGREE) agree++;
    }
    if (sentiment != Vote.NONE) {
      available++;
      if (sentiment == Vote.AGREE) agree++;
    }

    double confidence = available == 0 ? 0.0 : (double) agree / available;

    List<String> rationale = new ArrayList<>();
    rationale.add(
        "swing " + event.type().name().toLowerCase(Locale.ROOT) + " @ " + fmt(event.price()));
    rationale.add("entry=" + fmt(entry) + " (" + cfg.entryPolicy() + ")");
    rationale.add("trend=" + voteText(trend));
    rationale.add(
        "sentiment="
            + voteText(sentiment)
            + " (score="
            + String.format(Locale.ROOT, "%.3f", sentimentScore)
            + ")");

    // Gate: insufficient confluence (no available confirmations)
    if (available == 0) {
      rationale.add("insufficient confluence");
      return hold(candidate, entry, confidence, rationale, "insufficient confluence");
    }

    // Gate: all available votes oppose
    if (agree == 0) {
      String reason = opposingReason(trend, sentiment);
      rationale.add(reason);
      return hold(candidate, entry, confidence, rationale, reason);
    }

    // Gate: minimum confluence
    if (confidence < cfg.minConfluence()) {
      String reason =
          String.format(
              Locale.ROOT,
              "confluence below threshold (confidence=%.3f, min=%.3f)",
              confidence,
              cfg.minConfluence());
      rationale.add(reason);
      return hold(candidate, entry, confidence, rationale, reason);
    }

    rationale.add("confidence=" + String.format(Locale.ROOT, "%.3f", confidence));
    return new TradeSignal(candidate, entry, 0.0, 0.0, 0.0, confidence, 0.0, rationale, "");
  }

  private static TradeSignal hold(
      TradeSignal.Direction candidate,
      double entry,
      double confidence,
      List<String> rationale,
      String reason) {
    return new TradeSignal(
        TradeSignal.Direction.HOLD, entry, 0.0, 0.0, 0.0, confidence, 0.0, rationale, reason);
  }

  private static Vote trendVote(int trendDirection, TradeSignal.Direction candidate) {
    if (trendDirection == IndicatorContext.TREND_FLAT) return Vote.NONE;
    boolean up = trendDirection == IndicatorContext.TREND_UP;
    boolean agree = (candidate == TradeSignal.Direction.BUY) == up;
    return agree ? Vote.AGREE : Vote.DISAGREE;
  }

  private static Vote sentimentVote(
      double score, double threshold, TradeSignal.Direction candidate) {
    if (score == 0.0 || Math.abs(score) < threshold) return Vote.NONE;
    boolean bullish = score > 0.0;
    boolean agree = (candidate == TradeSignal.Direction.BUY) == bullish;
    return agree ? Vote.AGREE : Vote.DISAGREE;
  }

  private static String voteText(Vote v) {
    return switch (v) {
      case AGREE -> "agree";
      case DISAGREE -> "oppose";
      case NONE -> "none";
    };
  }

  private static String opposingReason(Vote trend, Vote sentiment) {
    boolean t = trend == Vote.DISAGREE;
    boolean s = sentiment == Vote.DISAGREE;
    if (t && s) return "trend and sentiment both oppose";
    if (t) return "trend opposes";
    if (s) return "sentiment opposes";
    return "all available confirmations oppose";
  }

  private static String fmt(double v) {
    return String.format(Locale.ROOT, "%.2f", v);
  }
}
