/* (C)2026 */
package com.openclaw.bot.risk;

/**
 * Configuration for the {@code RiskManager}. Immutable record with a builder and fail-fast
 * validation per EARS CFG-002.
 *
 * @param atrSource where ATR comes from (default DAY_RANGE_PROXY)
 * @param atrMultiplier stop distance = multiplier × ATR (default 1.5)
 * @param targetRiskReward target = entry ± RR × stopDistance, >= 1 (default 2.0)
 * @param riskPercent percent of equity risked per trade in (0,100] (default 1.0 = 1%)
 * @param equity account equity for sizing (default 10_000.0)
 * @param minStopDistancePercent reject if stop < this % of entry (default 0.1)
 * @param minSize minimum position size (default 1.0)
 */
public record RiskConfig(
    AtrSource atrSource,
    double atrMultiplier,
    double targetRiskReward,
    double riskPercent,
    double equity,
    double minStopDistancePercent,
    double minSize) {

  public enum AtrSource {
    TRUE_ATR,
    DAY_RANGE_PROXY,
    ROLLING_STDEV
  }

  public RiskConfig {
    if (atrSource == null) {
      throw new IllegalArgumentException("atrSource must not be null");
    }
    if (atrMultiplier <= 0) {
      throw new IllegalArgumentException("atrMultiplier must be > 0: " + atrMultiplier);
    }
    if (targetRiskReward < 1.0) {
      throw new IllegalArgumentException("targetRiskReward must be >= 1: " + targetRiskReward);
    }
    if (riskPercent <= 0.0 || riskPercent > 100.0) {
      throw new IllegalArgumentException("riskPercent must be in (0,100]: " + riskPercent);
    }
    if (minStopDistancePercent < 0.0) {
      throw new IllegalArgumentException(
          "minStopDistancePercent must be >= 0: " + minStopDistancePercent);
    }
    if (minSize <= 0.0) {
      throw new IllegalArgumentException("minSize must be > 0: " + minSize);
    }
    if (equity <= 0.0) {
      throw new IllegalArgumentException("equity must be > 0: " + equity);
    }
  }

  public static RiskConfig defaults() {
    return new RiskConfig(AtrSource.DAY_RANGE_PROXY, 1.5, 2.0, 1.0, 10_000.0, 0.1, 1.0);
  }

  public static Builder builder() {
    return new Builder();
  }

  public static final class Builder {
    private AtrSource atrSource = AtrSource.DAY_RANGE_PROXY;
    private double atrMultiplier = 1.5;
    private double targetRiskReward = 2.0;
    private double riskPercent = 1.0;
    private double equity = 10_000.0;
    private double minStopDistancePercent = 0.1;
    private double minSize = 1.0;

    public Builder atrSource(AtrSource v) {
      this.atrSource = v;
      return this;
    }

    public Builder atrMultiplier(double v) {
      this.atrMultiplier = v;
      return this;
    }

    public Builder targetRiskReward(double v) {
      this.targetRiskReward = v;
      return this;
    }

    public Builder riskPercent(double v) {
      this.riskPercent = v;
      return this;
    }

    public Builder equity(double v) {
      this.equity = v;
      return this;
    }

    public Builder minStopDistancePercent(double v) {
      this.minStopDistancePercent = v;
      return this;
    }

    public Builder minSize(double v) {
      this.minSize = v;
      return this;
    }

    public RiskConfig build() {
      return new RiskConfig(
          atrSource,
          atrMultiplier,
          targetRiskReward,
          riskPercent,
          equity,
          minStopDistancePercent,
          minSize);
    }
  }
}
