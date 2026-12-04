/* (C)2026 */
package com.openclaw.bot.decision;

import static org.junit.jupiter.api.Assertions.*;

import com.openclaw.bot.market.Quote;
import com.openclaw.bot.swing.SwingEvent;
import java.time.Instant;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;

class DecisionEngineTest {

  private static final long T0 = 1_700_000_000_000L;
  private static final DecisionConfig CFG = DecisionConfig.defaults();
  private static final Quote Q =
      new Quote("COMP", 104.2, 100.0, 106.0, 99.0, Instant.ofEpochMilli(T0), "Open");

  private static SwingEvent evt(SwingEvent.Type t, double price, long at) {
    return new SwingEvent(t, price, at, price * 0.95, 0.5);
  }

  @Test
  void fullAgreementEmitsBuy() {
    // trend up + sentiment positive → both AGREE for a BUY
    TradeSignal s =
        DecisionEngine.evaluate(
            evt(SwingEvent.Type.HIGH, 105.0, T0),
            Q,
            0.8,
            new IndicatorContext(1.0, 1),
            CFG,
            -1,
            T0 + 1000);
    assertEquals(TradeSignal.Direction.BUY, s.direction());
    assertEquals(1.0, s.confidence(), 1e-9);
    assertTrue(s.actionable());
    assertEquals(104.2, s.entry(), 1e-9); // AT_SIGNAL default
  }

  @Test
  void splitAgreementGivesHalfConfidence() {
    // trend down (DISAGREE for BUY) + sentiment positive (AGREE) → 1 of 2
    TradeSignal s =
        DecisionEngine.evaluate(
            evt(SwingEvent.Type.HIGH, 105.0, T0),
            Q,
            0.8,
            new IndicatorContext(1.0, -1),
            CFG,
            -1,
            T0 + 1000);
    assertEquals(0.5, s.confidence(), 1e-9);
    assertEquals(TradeSignal.Direction.BUY, s.direction());
  }

  @Test
  void noConfirmationsYieldsHoldInsufficientConfluence() {
    // flat trend + weak sentiment → available == 0
    TradeSignal s =
        DecisionEngine.evaluate(
            evt(SwingEvent.Type.HIGH, 105.0, T0),
            Q,
            0.1,
            new IndicatorContext(1.0, 0),
            CFG,
            -1,
            T0 + 1000);
    assertEquals(TradeSignal.Direction.HOLD, s.direction());
    assertEquals("insufficient confluence", s.rejectedReason());
    assertEquals(0.0, s.confidence(), 1e-9);
  }

  @Test
  void allVotesOpposeYieldsHold() {
    // trend down + sentiment negative both oppose a BUY
    TradeSignal s =
        DecisionEngine.evaluate(
            evt(SwingEvent.Type.HIGH, 105.0, T0),
            Q,
            -0.5,
            new IndicatorContext(1.0, -1),
            CFG,
            -1,
            T0 + 1000);
    assertEquals(TradeSignal.Direction.HOLD, s.direction());
    assertTrue(s.rejectedReason().contains("both oppose"));
  }

  @Test
  void belowMinConfluenceYieldsHold() {
    // trend down (DISAGREE) + sentiment positive (AGREE) → 2 available, 1 agree → confidence 0.5;
    // with minConfluence 0.6 the signal is rejected at the confluence gate
    DecisionConfig cfg =
        DecisionConfig.builder()
            .minConfluence(0.6)
            .allowedDirections(EnumSet.of(TradeSignal.Direction.BUY, TradeSignal.Direction.SELL))
            .build();
    TradeSignal s =
        DecisionEngine.evaluate(
            evt(SwingEvent.Type.HIGH, 105.0, T0),
            Q,
            0.8,
            new IndicatorContext(1.0, -1),
            cfg,
            -1,
            T0 + 1000);
    assertEquals(TradeSignal.Direction.HOLD, s.direction());
    assertEquals(0.5, s.confidence(), 1e-9);
    assertTrue(s.rejectedReason().contains("confluence below threshold"));
  }

  @Test
  void sentimentAloneCanBeDecisive() {
    // flat trend + strong sentiment → confidence 1.0 → BUY
    TradeSignal s =
        DecisionEngine.evaluate(
            evt(SwingEvent.Type.HIGH, 105.0, T0),
            Q,
            0.9,
            new IndicatorContext(1.0, 0),
            CFG,
            -1,
            T0 + 1000);
    assertEquals(TradeSignal.Direction.BUY, s.direction());
    assertEquals(1.0, s.confidence(), 1e-9);
  }

  @Test
  void directionWhitelistRejects() {
    DecisionConfig cfg =
        new DecisionConfig(
            0.5,
            0.2,
            300_000,
            EnumSet.of(TradeSignal.Direction.BUY),
            DecisionConfig.EntryPolicy.AT_SIGNAL);
    TradeSignal s =
        DecisionEngine.evaluate(
            evt(SwingEvent.Type.LOW, 98.0, T0),
            Q,
            0.5,
            new IndicatorContext(1.0, -1),
            cfg,
            -1,
            T0 + 1000);
    assertEquals(TradeSignal.Direction.HOLD, s.direction());
    assertEquals("direction not allowed", s.rejectedReason());
  }

  @Test
  void cooldownRejects() {
    TradeSignal s =
        DecisionEngine.evaluate(
            evt(SwingEvent.Type.HIGH, 105.0, T0),
            Q,
            0.8,
            new IndicatorContext(1.0, 1),
            CFG,
            T0,
            T0 + 1000); // 1s after last signal < 300s cooldown
    assertEquals(TradeSignal.Direction.HOLD, s.direction());
    assertEquals("cooldown", s.rejectedReason());
  }

  @Test
  void entryPolicyAtExtremeUsesEventPrice() {
    DecisionConfig cfg =
        new DecisionConfig(
            0.5,
            0.2,
            300_000,
            EnumSet.of(TradeSignal.Direction.BUY, TradeSignal.Direction.SELL),
            DecisionConfig.EntryPolicy.AT_EXTREME);
    TradeSignal s =
        DecisionEngine.evaluate(
            evt(SwingEvent.Type.HIGH, 105.0, T0),
            Q,
            0.8,
            new IndicatorContext(1.0, 1),
            cfg,
            -1,
            T0 + 1000);
    assertEquals(105.0, s.entry(), 1e-9);
  }

  @Test
  void pureFunctionProducesIdenticalOutputs() {
    // run twice with identical args → identical signals, and no files created
    SwingEvent e = evt(SwingEvent.Type.HIGH, 105.0, T0);
    IndicatorContext ind = new IndicatorContext(1.0, 1);
    TradeSignal a = DecisionEngine.evaluate(e, Q, 0.8, ind, CFG, -1, T0 + 1000);
    TradeSignal b = DecisionEngine.evaluate(e, Q, 0.8, ind, CFG, -1, T0 + 1000);
    assertEquals(a, b);
    assertTrue(a.rationale() != null && a.rationale().stream().noneMatch(x -> x == null));
  }
}
