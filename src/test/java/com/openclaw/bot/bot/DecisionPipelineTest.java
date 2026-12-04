/* (C)2026 */
package com.openclaw.bot.bot;

import static org.junit.jupiter.api.Assertions.*;

import com.openclaw.bot.ai.AiNarrator;
import com.openclaw.bot.config.BotConfig;
import com.openclaw.bot.email.EmailSender;
import com.openclaw.bot.market.MarketDataProvider;
import com.openclaw.bot.market.Quote;
import com.openclaw.bot.state.StateStore;
import com.openclaw.bot.swing.SwingDetector;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Decision path integration: HOLD sends no email; BUY email carries the full trade plan. */
class DecisionPipelineTest {

  @TempDir Path tmp;

  /** Minimal replay provider: yields one price per quote(); hasNext() false when exhausted. */
  private static final class StubMarket implements MarketDataProvider {
    private final List<Double> prices;
    private final String symbol;
    private int idx = 0;
    private double max;
    private double min;
    private final double first;

    StubMarket(List<Double> prices, String symbol) {
      this.prices = prices;
      this.symbol = symbol;
      this.first = prices.get(0);
      this.max = first;
      this.min = first;
    }

    @Override
    public Quote quote() {
      double p = prices.get(Math.min(idx, prices.size() - 1));
      idx++;
      max = Math.max(max, p);
      min = Math.min(min, p);
      return new Quote(symbol, p, first, max, min, Instant.now(), "Replay");
    }

    @Override
    public boolean hasNext() {
      return idx < prices.size();
    }
  }

  /** Captures emails in memory. */
  private static final class CaptureSender implements EmailSender {
    final List<String> subjects = new ArrayList<>();
    final List<String> bodies = new ArrayList<>();

    @Override
    public void send(String subject, String body) {
      subjects.add(subject);
      bodies.add(body);
    }
  }

  private static void drive(NasdaqBot bot, MarketDataProvider market) {
    int ticks = 0;
    while (market.hasNext() && ticks < 50) {
      try {
        bot.tick();
      } catch (Exception e) {
        throw new RuntimeException(e);
      }
      ticks++;
    }
  }

  @Test
  void buySignalEmailContainsAllTradeFields() throws Exception {
    // rising series → one confirmed swing HIGH; trend up → BUY
    List<Double> rising = List.of(100.0, 102.0, 104.0, 106.0, 108.0, 107.0, 106.0);
    StubMarket market = new StubMarket(rising, "COMP");
    CaptureSender sender = new CaptureSender();

    BotConfig cfg =
        BotConfig.builder()
            .symbol("COMP")
            .swingConfirm(2)
            .swingMinDeltaPct(0.05)
            .stateFile(tmp.resolve("state.json").toString())
            .captureDir(tmp.resolve("capture").toString())
            .decisionEnabled(true)
            .build();

    NasdaqBot bot =
        new NasdaqBot(
            cfg,
            market,
            new SwingDetector(cfg.swingConfirm, cfg.swingMinDeltaPct),
            (AiNarrator) p -> "unused",
            sender,
            new StateStore(cfg.stateFile));

    drive(bot, market);

    assertEquals(1, sender.subjects.size(), "expected exactly one BUY email");
    String body = sender.bodies.get(0);
    assertTrue(body.contains("Direction: BUY"), body);
    assertTrue(body.contains("Entry:"), body);
    assertTrue(body.contains("Stop:"), body);
    assertTrue(body.contains("Target:"), body);
    assertTrue(body.contains("Size:"), body);
    assertTrue(body.contains("Confidence:"), body);
    assertTrue(body.contains("Reward/Risk:"), body);
    assertTrue(body.contains("Rationale:"), body);
  }

  @Test
  void holdSignalSendsNoEmail() throws Exception {
    // declining series → confirmed swing LOW; allowedDirections={BUY} → HOLD "direction not
    // allowed"
    List<Double> declining = List.of(105.0, 104.0, 103.0, 102.0, 101.0, 102.0, 103.0);
    StubMarket market = new StubMarket(declining, "COMP");
    CaptureSender sender = new CaptureSender();

    BotConfig cfg =
        BotConfig.builder()
            .symbol("COMP")
            .swingConfirm(2)
            .swingMinDeltaPct(0.05)
            .stateFile(tmp.resolve("state.json").toString())
            .captureDir(tmp.resolve("capture").toString())
            .decisionEnabled(true)
            .decisionAllowedDirections(
                java.util.EnumSet.of(com.openclaw.bot.decision.TradeSignal.Direction.BUY))
            .build();

    NasdaqBot bot =
        new NasdaqBot(
            cfg,
            market,
            new SwingDetector(cfg.swingConfirm, cfg.swingMinDeltaPct),
            (AiNarrator) p -> "unused",
            sender,
            new StateStore(cfg.stateFile));

    drive(bot, market);

    assertEquals(0, sender.subjects.size(), "HOLD must not produce an email");
  }
}
