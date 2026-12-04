/* (C)2026 */
package com.openclaw.bot.decision;

import java.util.EnumSet;
import java.util.Set;

/**
 * Configuration for the {@link DecisionEngine}. Immutable record with a builder and fail-fast
 * validation per EARS CFG-001.
 *
 * @param minConfluence minimum confidence in [0,1] to emit BUY/SELL (default 0.5)
 * @param sentimentThreshold |score| below which sentiment abstains, in [0,1) (default 0.2)
 * @param cooldownMillis minimum gap between signals, >= 0 (default 5 min)
 * @param allowedDirections directions the strategy may act on (never empty; HOLD not permitted)
 * @param entryPolicy how the entry price is derived (default AT_SIGNAL)
 */
public record DecisionConfig(
    double minConfluence,
    double sentimentThreshold,
    long cooldownMillis,
    Set<TradeSignal.Direction> allowedDirections,
    EntryPolicy entryPolicy) {

  public enum EntryPolicy {
    AT_SIGNAL,
    AT_EXTREME
  }

  public DecisionConfig {
    if (minConfluence < 0.0 || minConfluence > 1.0) {
      throw new IllegalArgumentException("minConfluence must be in [0,1]: " + minConfluence);
    }
    if (sentimentThreshold < 0.0 || sentimentThreshold >= 1.0) {
      throw new IllegalArgumentException(
          "sentimentThreshold must be in [0,1): " + sentimentThreshold);
    }
    if (cooldownMillis < 0) {
      throw new IllegalArgumentException("cooldownMillis must be >= 0: " + cooldownMillis);
    }
    if (allowedDirections == null || allowedDirections.isEmpty()) {
      throw new IllegalArgumentException("allowedDirections must be non-empty");
    }
    if (allowedDirections.contains(TradeSignal.Direction.HOLD)) {
      throw new IllegalArgumentException("allowedDirections must not contain HOLD");
    }
    if (entryPolicy == null) {
      throw new IllegalArgumentException("entryPolicy must not be null");
    }
    allowedDirections = Set.copyOf(allowedDirections);
  }

  public static DecisionConfig defaults() {
    return new DecisionConfig(
        0.5,
        0.2,
        300_000L,
        EnumSet.of(TradeSignal.Direction.BUY, TradeSignal.Direction.SELL),
        EntryPolicy.AT_SIGNAL);
  }

  public static Builder builder() {
    return new Builder();
  }

  public static final class Builder {
    private double minConfluence = 0.5;
    private double sentimentThreshold = 0.2;
    private long cooldownMillis = 300_000L;
    private Set<TradeSignal.Direction> allowedDirections =
        EnumSet.of(TradeSignal.Direction.BUY, TradeSignal.Direction.SELL);
    private EntryPolicy entryPolicy = EntryPolicy.AT_SIGNAL;

    public Builder minConfluence(double v) {
      this.minConfluence = v;
      return this;
    }

    public Builder sentimentThreshold(double v) {
      this.sentimentThreshold = v;
      return this;
    }

    public Builder cooldownMillis(long v) {
      this.cooldownMillis = v;
      return this;
    }

    public Builder allowedDirections(Set<TradeSignal.Direction> v) {
      this.allowedDirections = v;
      return this;
    }

    public Builder entryPolicy(EntryPolicy v) {
      this.entryPolicy = v;
      return this;
    }

    public DecisionConfig build() {
      return new DecisionConfig(
          minConfluence, sentimentThreshold, cooldownMillis, allowedDirections, entryPolicy);
    }
  }
}
