/* (C)2026 */
package com.openclaw.bot.decision;

/** Indicator inputs for the decision engine: volatility (ATR) and trend direction. */
public record IndicatorContext(double atr, int trendDirection) {

  /** Trend constants: {@code +1} up, {@code -1} down, {@code 0} flat. */
  public static final int TREND_UP = 1;

  public static final int TREND_DOWN = -1;
  public static final int TREND_FLAT = 0;
}
