/* (C)2026 */
package com.openclaw.bot.risk;

import static org.junit.jupiter.api.Assertions.*;

import com.openclaw.bot.decision.TradeSignal;
import java.util.List;
import org.junit.jupiter.api.Test;

class RiskManagerTest {

  private static final RiskConfig CFG = RiskConfig.defaults();

  private static TradeSignal buy(double entry, double confidence) {
    return new TradeSignal(
        TradeSignal.Direction.BUY,
        entry,
        0,
        0,
        0,
        confidence,
        0,
        List.of("swing high @ " + entry),
        "");
  }

  private static TradeSignal sell(double entry, double confidence) {
    return new TradeSignal(
        TradeSignal.Direction.SELL,
        entry,
        0,
        0,
        0,
        confidence,
        0,
        List.of("swing low @ " + entry),
        "");
  }

  @Test
  void buyAtrStopWithClamp() {
    TradeSignal out = RiskManager.attachRisk(buy(100, 1.0), 2.0, 96.0, CFG);
    assertEquals(97.0, out.stop(), 1e-9); // max(100-3, 96)
    assertEquals(100, out.entry(), 1e-9);
    assertEquals(3.0, Math.abs(out.entry() - out.stop()), 1e-9);
    assertEquals(106.0, out.target(), 1e-9); // 100 + 2*3
    assertEquals(2.0, out.riskRewardRatio(), 1e-9);
    assertEquals(10000 * 1.0 / 100 / 3.0, out.size(), 1e-9);
    assertTrue(out.actionable());
  }

  @Test
  void buyStopClampedToSwingLow() {
    // ATR stop 92.5 would be below swing low 96 → clamped up to 96
    TradeSignal out = RiskManager.attachRisk(buy(100, 1.0), 5.0, 96.0, CFG);
    assertEquals(96.0, out.stop(), 1e-9);
  }

  @Test
  void buyWithoutSwingLowUsesAtrStop() {
    TradeSignal out = RiskManager.attachRisk(buy(100, 1.0), 2.0, null, CFG);
    assertEquals(97.0, out.stop(), 1e-9);
  }

  @Test
  void sellAtrStopWithClamp() {
    TradeSignal out = RiskManager.attachRisk(sell(100, 1.0), 2.0, 104.0, CFG);
    assertEquals(103.0, out.stop(), 1e-9); // min(100+3, 104)
    assertEquals(94.0, out.target(), 1e-9); // 100 - 2*3
  }

  @Test
  void noValidAtrRejects() {
    TradeSignal out = RiskManager.attachRisk(buy(100, 1.0), 0.0, null, CFG);
    assertEquals(TradeSignal.Direction.HOLD, out.direction());
    assertEquals("no valid ATR", out.rejectedReason());
  }

  @Test
  void stopTooTightRejects() {
    // stop distance 0.02/100*100 = 0.02% < 0.1% default
    TradeSignal out = RiskManager.attachRisk(buy(100, 1.0), 0.01, null, CFG);
    assertEquals(TradeSignal.Direction.HOLD, out.direction());
    assertEquals("stop too tight", out.rejectedReason());
  }

  @Test
  void invalidRiskParametersRejects() {
    // entry <= 0 is the reachable "invalid risk parameters" path through the manager
    // (RiskConfig itself rejects non-positive equity/riskPercent at construction, CFG-002)
    TradeSignal out = RiskManager.attachRisk(buy(0.0, 1.0), 2.0, null, CFG);
    assertEquals(TradeSignal.Direction.HOLD, out.direction());
    assertEquals("invalid risk parameters", out.rejectedReason());
  }

  @Test
  void sizeBelowMinimumRejects() {
    RiskConfig tiny = RiskConfig.builder().minSize(1000.0).build();
    TradeSignal out = RiskManager.attachRisk(buy(100, 1.0), 2.0, null, tiny);
    assertEquals(TradeSignal.Direction.HOLD, out.direction());
    assertEquals("position size below minimum", out.rejectedReason());
  }

  @Test
  void holdPassesThroughUnchanged() {
    TradeSignal hold =
        new TradeSignal(
            TradeSignal.Direction.HOLD, 0, 0, 0, 0, 0.5, 0, List.of("cooldown"), "cooldown");
    assertSame(hold, RiskManager.attachRisk(hold, 2.0, null, CFG));
  }

  @Test
  void attachRiskIsPureAndImmutable() {
    TradeSignal in = buy(100, 1.0);
    TradeSignal out = RiskManager.attachRisk(in, 2.0, 96.0, CFG);
    assertNotSame(in, out);
    assertEquals(TradeSignal.Direction.BUY, in.direction());
    assertEquals(0.0, in.stop(), 1e-9); // input unchanged
    assertEquals(TradeSignal.Direction.BUY, out.direction());
    assertTrue(out.actionable());
  }
}
