/* (C)2026 */
package com.openclaw.bot.decision;

import com.openclaw.bot.market.Quote;
import com.openclaw.bot.risk.RiskConfig;
import java.util.List;

/**
 * Produces an {@link IndicatorContext} from the current {@link Quote} and the last N price samples.
 *
 * <p>ATR provenance follows {@link RiskConfig.AtrSource}: {@code DAY_RANGE_PROXY} (default) uses
 * {@code dayHigh - dayLow}; {@code ROLLING_STDEV} uses the sample standard deviation of recent
 * prices; {@code TRUE_ATR} requires a candle feed and is not yet supported.
 *
 * <p>Trend direction is the sign of the EMA slope over the recent samples, with a deadband that
 * yields {@code 0} (flat).
 */
public final class IndicatorProvider {

  /** Default lookback window for trend/volatility. */
  public static final int DEFAULT_WINDOW = 20;

  /** Default deadband for the EMA slope, as a fraction of the EMA level (e.g. 0.0005 = 0.05%). */
  public static final double DEFAULT_TREND_DEADBAND = 0.0005;

  private IndicatorProvider() {}

  /**
   * Computes the indicator context.
   *
   * @param quote current quote (day range used for DAY_RANGE_PROXY)
   * @param recentPrices last N observed prices, oldest first (may be fewer than N)
   * @param source ATR source
   * @param window lookback window (>= 2 for trend; clamped otherwise)
   * @param trendDeadband fraction of EMA level below which the trend is considered flat
   */
  public static IndicatorContext compute(
      Quote quote,
      List<Double> recentPrices,
      RiskConfig.AtrSource source,
      int window,
      double trendDeadband) {

    double atr =
        switch (source) {
          case DAY_RANGE_PROXY -> Math.max(0.0, quote.dayHigh() - quote.dayLow());
          case ROLLING_STDEV -> stdev(recentPrices);
          case TRUE_ATR ->
              throw new UnsupportedOperationException(
                  "TRUE_ATR requires a candle feed (not yet available)");
        };

    int trend = trendDirection(recentPrices, window, trendDeadband);
    return new IndicatorContext(atr, trend);
  }

  /** Convenience overload using {@link #DEFAULT_WINDOW} and {@link #DEFAULT_TREND_DEADBAND}. */
  public static IndicatorContext compute(
      Quote quote, List<Double> recentPrices, RiskConfig.AtrSource source) {
    return compute(quote, recentPrices, source, DEFAULT_WINDOW, DEFAULT_TREND_DEADBAND);
  }

  /** Sign of the EMA slope over the window; 0 when |slope| < deadband or fewer than 2 prices. */
  static int trendDirection(List<Double> prices, int window, double deadband) {
    if (prices == null || prices.size() < 2) return IndicatorContext.TREND_FLAT;
    int n = Math.min(window, prices.size());
    List<Double> sub = prices.subList(prices.size() - n, prices.size());

    double ema = sub.get(0);
    double alpha = 2.0 / (n + 1.0);
    for (int i = 1; i < sub.size(); i++) {
      ema = alpha * sub.get(i) + (1.0 - alpha) * ema;
    }
    double slope = ema - sub.get(0);
    double level = Math.abs(sub.get(0));
    if (level <= 0.0) return IndicatorContext.TREND_FLAT;
    if (Math.abs(slope) / level < deadband) return IndicatorContext.TREND_FLAT;
    return slope > 0 ? IndicatorContext.TREND_UP : IndicatorContext.TREND_DOWN;
  }

  private static double stdev(List<Double> prices) {
    if (prices == null || prices.isEmpty()) return 0.0;
    double mean = prices.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
    double variance = prices.stream().mapToDouble(p -> Math.pow(p - mean, 2)).average().orElse(0.0);
    return Math.sqrt(variance);
  }
}
