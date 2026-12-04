/* (C)2026 */
package com.openclaw.bot.decision;

import static org.junit.jupiter.api.Assertions.*;

import com.openclaw.bot.risk.RiskConfig;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;

class ConfigValidationTest {

  @Test
  void decisionDefaultsBuild() {
    DecisionConfig d = DecisionConfig.defaults();
    assertEquals(0.5, d.minConfluence(), 1e-9);
    assertEquals(0.2, d.sentimentThreshold(), 1e-9);
    assertEquals(300_000L, d.cooldownMillis());
    assertEquals(
        EnumSet.of(TradeSignal.Direction.BUY, TradeSignal.Direction.SELL), d.allowedDirections());
    assertEquals(DecisionConfig.EntryPolicy.AT_SIGNAL, d.entryPolicy());
  }

  @Test
  void decisionRejectsInvalidMinConfluence() {
    assertThrows(
        IllegalArgumentException.class, () -> DecisionConfig.builder().minConfluence(1.5).build());
    assertThrows(
        IllegalArgumentException.class, () -> DecisionConfig.builder().minConfluence(-0.1).build());
  }

  @Test
  void decisionRejectsInvalidSentimentThreshold() {
    assertThrows(
        IllegalArgumentException.class,
        () -> DecisionConfig.builder().sentimentThreshold(1.0).build());
    assertThrows(
        IllegalArgumentException.class,
        () -> DecisionConfig.builder().sentimentThreshold(-0.1).build());
  }

  @Test
  void decisionRejectsNegativeCooldown() {
    assertThrows(
        IllegalArgumentException.class, () -> DecisionConfig.builder().cooldownMillis(-1).build());
  }

  @Test
  void decisionRejectsEmptyAllowedDirections() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            DecisionConfig.builder()
                .allowedDirections(EnumSet.noneOf(TradeSignal.Direction.class))
                .build());
  }

  @Test
  void riskDefaultsBuild() {
    RiskConfig r = RiskConfig.defaults();
    assertEquals(RiskConfig.AtrSource.DAY_RANGE_PROXY, r.atrSource());
    assertEquals(1.5, r.atrMultiplier(), 1e-9);
    assertEquals(2.0, r.targetRiskReward(), 1e-9);
    assertEquals(1.0, r.riskPercent(), 1e-9);
    assertEquals(10_000.0, r.equity(), 1e-9);
    assertEquals(0.1, r.minStopDistancePercent(), 1e-9);
    assertEquals(1.0, r.minSize(), 1e-9);
  }

  @Test
  void riskRejectsInvalidMultiplier() {
    assertThrows(
        IllegalArgumentException.class, () -> RiskConfig.builder().atrMultiplier(0).build());
    assertThrows(
        IllegalArgumentException.class, () -> RiskConfig.builder().atrMultiplier(-1).build());
  }

  @Test
  void riskRejectsSubUnityRewardTarget() {
    assertThrows(
        IllegalArgumentException.class, () -> RiskConfig.builder().targetRiskReward(0.9).build());
  }

  @Test
  void riskRejectsInvalidRiskPercent() {
    assertThrows(IllegalArgumentException.class, () -> RiskConfig.builder().riskPercent(0).build());
    assertThrows(
        IllegalArgumentException.class, () -> RiskConfig.builder().riskPercent(101).build());
  }

  @Test
  void riskRejectsNonPositiveEquityOrMinSize() {
    assertThrows(IllegalArgumentException.class, () -> RiskConfig.builder().equity(0).build());
    assertThrows(IllegalArgumentException.class, () -> RiskConfig.builder().minSize(-1).build());
  }
}
