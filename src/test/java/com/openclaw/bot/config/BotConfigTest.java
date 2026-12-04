/* (C)2026 */
package com.openclaw.bot.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.openclaw.bot.config.BotConfig.MarketProvider;
import org.junit.jupiter.api.Test;

class BotConfigTest {

  @Test
  void defaultProviderIsFinnhub() {
    assertEquals(MarketProvider.FINNHUB, BotConfig.defaults().provider);
  }

  @Test
  void marketLabelMatchesProvider() {
    BotConfig.Builder b = BotConfig.builder();
    assertEquals("Finnhub", b.provider(MarketProvider.FINNHUB).build().marketLabel());
    assertEquals("Nasdaq public API", b.provider(MarketProvider.NASDAQ).build().marketLabel());
    assertEquals("Yahoo Finance", b.provider(MarketProvider.YAHOO).build().marketLabel());
    assertEquals("CSV replay", b.provider(MarketProvider.CSV).build().marketLabel());
  }

  @Test
  void symbolFlagUpperCasesAnyTicker() {
    assertEquals("AAPL", BotConfig.builder().symbol("aapl").build().symbol);
    assertEquals("SPY", BotConfig.builder().symbol(" spy ").build().symbol);
  }
}
