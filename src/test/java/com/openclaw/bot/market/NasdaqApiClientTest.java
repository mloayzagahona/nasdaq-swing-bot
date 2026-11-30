/* (C)2026 */
package com.openclaw.bot.market;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class NasdaqApiClientTest {

  @Test
  void indexAliasesMapToIndexAssetClass() {
    assertEquals("index", NasdaqApiClient.assetClass("COMP"));
    assertEquals("index", NasdaqApiClient.assetClass("NDX"));
    assertEquals("index", NasdaqApiClient.assetClass("^IXIC"));
    assertEquals("index", NasdaqApiClient.assetClass("^NDX"));
    assertEquals("index", NasdaqApiClient.assetClass("^GSPC"));
  }

  @Test
  void stockTickersMapToStocksAssetClass() {
    assertEquals("stocks", NasdaqApiClient.assetClass("AAPL"));
    assertEquals("stocks", NasdaqApiClient.assetClass("MSFT"));
    assertEquals("stocks", NasdaqApiClient.assetClass("spy"));
    assertEquals("stocks", NasdaqApiClient.assetClass(""));
    assertEquals("stocks", NasdaqApiClient.assetClass(null));
  }
}
