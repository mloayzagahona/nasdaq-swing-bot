/* (C)2026 */
package com.openclaw.bot.market;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class NasdaqApiClientTest {

  private HttpServer server;

  @AfterEach
  void tearDown() {
    if (server != null) server.stop(0);
  }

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

  @Test
  void fallsBackToEtfAssetClassWhenStockLookupFails() throws IOException {
    AtomicReference<String> stockPath = new AtomicReference<>();
    AtomicReference<String> etfPath = new AtomicReference<>();
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/api/quote/SPY/info",
        exchange -> {
          String q = exchange.getRequestURI().getQuery();
          byte[] body;
          if (q.contains("assetclass=stocks")) {
            stockPath.set(q);
            body =
                ("{\"data\":null,\"status\":{\"rCode\":400,\"bCodeMessage\":[{\"code\":1001,"
                        + "\"errorMessage\":\"Symbol not exists.\"}]}}")
                    .getBytes();
          } else {
            etfPath.set(q);
            body =
                ("{\"data\":{\"primaryData\":{\"lastSalePrice\":\"$728.68\"},\"keyStats\":{"
                        + "\"previousclose\":{\"value\":\"$725.12\"},\"dayrange\":{\"value\":"
                        + "\"$724.50 - $730.01\"}}}}")
                    .getBytes();
          }
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.start();

    NasdaqApiClient client =
        new NasdaqApiClient(
            "SPY", "http://127.0.0.1:" + server.getAddress().getPort(), HttpClient.newHttpClient());
    Quote q = client.quote();

    assertEquals(728.68, q.last(), 0.001);
    assertEquals(725.12, q.prevClose(), 0.001);
    assertEquals(724.50, q.dayLow(), 0.001);
    assertEquals(730.01, q.dayHigh(), 0.001);
    assertTrue(
        stockPath.get().contains("assetclass=stocks"), "stock lookup should be attempted first");
    assertTrue(etfPath.get().contains("assetclass=etf"), "should fall back to etf asset class");
  }
}
