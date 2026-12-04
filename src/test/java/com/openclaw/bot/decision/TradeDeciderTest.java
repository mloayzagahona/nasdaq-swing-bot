/* (C)2026 */
package com.openclaw.bot.decision;

import static org.junit.jupiter.api.Assertions.*;

import com.openclaw.bot.market.Quote;
import com.openclaw.bot.risk.RiskConfig;
import com.openclaw.bot.swing.SwingEvent;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TradeDeciderTest {

  private static final long T0 = 1_700_000_000_000L;

  @Test
  void completedSignalForBuyWithStubInputs() {
    SwingEvent evt = new SwingEvent(SwingEvent.Type.HIGH, 105.0, T0, 100.0, 5.0);
    Quote q = new Quote("COMP", 104.2, 100.0, 106.0, 99.0, Instant.ofEpochMilli(T0), "Open");
    IndicatorContext ind = new IndicatorContext(2.0, 1); // ATR 2, trend up

    TradeSignal s =
        TradeDecider.decide(
            evt,
            q,
            0.8,
            ind,
            DecisionConfig.defaults(),
            RiskConfig.defaults(),
            -1,
            T0 + 1000,
            96.0);

    assertEquals(TradeSignal.Direction.BUY, s.direction());
    assertTrue(s.actionable());
    assertEquals(104.2, s.entry(), 1e-9);
    assertEquals(101.2, s.stop(), 1e-9); // 104.2 - 1.5*2 = 101.2, clamped max(101.2, 96)
    assertEquals(110.2, s.target(), 1e-9); // 104.2 + 2*3
    assertEquals(2.0, s.riskRewardRatio(), 1e-9);
    assertEquals(10000 * 1.0 / 100 / 3.0, s.size(), 1e-9);
    assertFalse(s.rationale().isEmpty());
  }

  @Test
  void holdPassesThroughWithoutRiskAttachment() {
    SwingEvent evt = new SwingEvent(SwingEvent.Type.HIGH, 105.0, T0, 100.0, 5.0);
    Quote q = new Quote("COMP", 104.2, 100.0, 106.0, 99.0, Instant.ofEpochMilli(T0), "Open");
    // flat trend + weak sentiment → HOLD
    TradeSignal s =
        TradeDecider.decide(
            evt,
            q,
            0.1,
            new IndicatorContext(2.0, 0),
            DecisionConfig.defaults(),
            RiskConfig.defaults(),
            -1,
            T0 + 1000,
            96.0);
    assertEquals(TradeSignal.Direction.HOLD, s.direction());
    assertEquals(0.0, s.stop(), 1e-9);
    assertEquals(0.0, s.size(), 1e-9);
    assertEquals("insufficient confluence", s.rejectedReason());
  }

  @Test
  void sentimentProviderAbsentBehavesAsZero() {
    // null provider == score 0.0 → sentiment vote NONE; flat trend → insufficient confluence
    SwingEvent evt = new SwingEvent(SwingEvent.Type.HIGH, 105.0, T0, 100.0, 5.0);
    Quote q = new Quote("COMP", 104.2, 100.0, 106.0, 99.0, Instant.ofEpochMilli(T0), "Open");
    TradeSignal s =
        TradeDecider.decide(
            evt,
            q,
            0.0,
            new IndicatorContext(2.0, 0),
            DecisionConfig.defaults(),
            RiskConfig.defaults(),
            -1,
            T0 + 1000,
            96.0);
    assertEquals(TradeSignal.Direction.HOLD, s.direction());
  }

  @Test
  void sentimentProviderStubDrivesDecision() {
    // score 0.9 + flat trend → BUY on sentiment alone
    SwingEvent evt = new SwingEvent(SwingEvent.Type.HIGH, 105.0, T0, 100.0, 5.0);
    Quote q = new Quote("COMP", 104.2, 100.0, 106.0, 99.0, Instant.ofEpochMilli(T0), "Open");
    TradeSignal s =
        TradeDecider.decide(
            evt,
            q,
            0.9,
            new IndicatorContext(2.0, 0),
            DecisionConfig.defaults(),
            RiskConfig.defaults(),
            -1,
            T0 + 1000,
            96.0);
    assertEquals(TradeSignal.Direction.BUY, s.direction());
    assertTrue(s.actionable());
  }
}
