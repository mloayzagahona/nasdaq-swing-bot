/* (C)2026 */
package com.openclaw.bot.decision;

import static org.junit.jupiter.api.Assertions.*;

import com.openclaw.bot.market.Quote;
import com.openclaw.bot.risk.RiskConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class IndicatorProviderTest {

  private static Quote quote(double last, double high, double low) {
    return new Quote("COMP", last, last, high, low, Instant.EPOCH, "Open");
  }

  @Test
  void dayRangeProxyUsesDayHighMinusDayLow() {
    IndicatorContext c =
        IndicatorProvider.compute(
            quote(100, 110, 95), List.of(100.0, 101.0), RiskConfig.AtrSource.DAY_RANGE_PROXY);
    assertEquals(15.0, c.atr(), 1e-9);
  }

  @Test
  void rollingStdevComputesSampleDeviation() {
    IndicatorContext c =
        IndicatorProvider.compute(
            quote(100, 110, 95),
            List.of(100.0, 102.0, 98.0, 104.0, 96.0),
            RiskConfig.AtrSource.ROLLING_STDEV);
    // stdev of [100,102,98,104,96]: mean 100, variance 8, stdev ~2.828
    assertEquals(2.8284271, c.atr(), 1e-4);
  }

  @Test
  void trueAtrThrowsUntilCandleFeedExists() {
    assertThrows(
        UnsupportedOperationException.class,
        () ->
            IndicatorProvider.compute(
                quote(100, 110, 95), List.of(100.0), RiskConfig.AtrSource.TRUE_ATR));
  }

  @Test
  void flatTrendIsZero() {
    assertEquals(
        IndicatorContext.TREND_FLAT,
        IndicatorProvider.trendDirection(List.of(100.0, 100.0, 100.0, 100.0), 4, 0.0005));
  }

  @Test
  void upTrendIsPositive() {
    assertEquals(
        IndicatorContext.TREND_UP,
        IndicatorProvider.trendDirection(List.of(100.0, 101.0, 102.0, 103.0), 4, 0.0005));
  }

  @Test
  void downTrendIsNegative() {
    assertEquals(
        IndicatorContext.TREND_DOWN,
        IndicatorProvider.trendDirection(List.of(103.0, 102.0, 101.0, 100.0), 4, 0.0005));
  }

  @Test
  void tooFewPricesIsFlat() {
    assertEquals(
        IndicatorContext.TREND_FLAT, IndicatorProvider.trendDirection(List.of(100.0), 4, 0.0005));
    assertEquals(IndicatorContext.TREND_FLAT, IndicatorProvider.trendDirection(null, 4, 0.0005));
  }
}
