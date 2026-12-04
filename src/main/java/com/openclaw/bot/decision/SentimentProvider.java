/* (C)2026 */
package com.openclaw.bot.decision;

/**
 * Supplies the per-symbol sentiment score (in [-1,+1]) to the decision pipeline.
 *
 * <p>Implemented by an adapter over {@code SentimentAggregator} in production; a stub in tests. A
 * null provider (or a provider returning 0.0) means "no sentiment signal" — the sentiment vote is
 * NONE.
 */
@FunctionalInterface
public interface SentimentProvider {

  /**
   * @return sentiment in [-1,+1]; 0.0 means neutral/absent
   */
  double score(String symbol);
}
