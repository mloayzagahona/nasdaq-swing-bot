/* (C)2026 */
package com.openclaw.bot.bot;

import com.openclaw.bot.ai.AiNarrator;
import com.openclaw.bot.config.BotConfig;
import com.openclaw.bot.decision.IndicatorContext;
import com.openclaw.bot.decision.IndicatorProvider;
import com.openclaw.bot.decision.SentimentProvider;
import com.openclaw.bot.decision.TradeDecider;
import com.openclaw.bot.decision.TradeSignal;
import com.openclaw.bot.email.EmailSender;
import com.openclaw.bot.market.MarketDataProvider;
import com.openclaw.bot.market.Quote;
import com.openclaw.bot.market.Sample;
import com.openclaw.bot.state.StateStore;
import com.openclaw.bot.swing.SwingDetector;
import com.openclaw.bot.swing.SwingEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The polling bot. Every interval it:
 *
 * <ol>
 *   <li>fetches the latest index quote,
 *   <li>feeds it to the {@link SwingDetector},
 *   <li>if a new swing high/low just occurred, asks the local LLM ({@link AiNarrator}) to write a
 *       short narrative,
 *   <li>emails the alert and persists state.
 * </ol>
 */
public final class NasdaqBot {

  private static final Logger LOG = LoggerFactory.getLogger(NasdaqBot.class);
  private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  /** Recent price history fed to {@link IndicatorProvider} for ATR/trend computation. */
  private static final int PRICE_HISTORY = 40;

  private final BotConfig cfg;
  private final MarketDataProvider market;
  private final SwingDetector detector;
  private final AiNarrator narrator;
  private final EmailSender email;
  private final StateStore state;
  private final SentimentProvider sentiment; // nullable: 0.0 when absent

  private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
  private final AtomicBoolean started = new AtomicBoolean(false);
  private final ArrayDeque<Double> recentPrices = new ArrayDeque<>();
  private volatile Quote lastQuote;
  private volatile SwingEvent lastEvent;

  public NasdaqBot(
      BotConfig cfg,
      MarketDataProvider market,
      SwingDetector detector,
      AiNarrator narrator,
      EmailSender email,
      StateStore state) {
    this(cfg, market, detector, narrator, email, state, null);
  }

  public NasdaqBot(
      BotConfig cfg,
      MarketDataProvider market,
      SwingDetector detector,
      AiNarrator narrator,
      EmailSender email,
      StateStore state,
      SentimentProvider sentiment) {
    this.cfg = cfg;
    this.market = market;
    this.detector = detector;
    this.narrator = narrator;
    this.email = email;
    this.state = state;
    this.sentiment = sentiment;
    this.detector.restore(
        state.lastSwingHigh(),
        state.lastSwingHighAt(),
        state.lastSwingLow(),
        state.lastSwingLowAt());
  }

  public void run() {
    if (!started.compareAndSet(false, true)) return;
    System.out.println("[bot] starting: " + cfg.describe());
    if (cfg.once) {
      try {
        tick();
      } catch (Exception e) {
        System.err.println("[bot] ERROR single tick failed: " + e);
      }
      stop();
      return;
    }
    long periodMillis =
        (cfg.demo || cfg.provider == BotConfig.MarketProvider.CSV)
            ? cfg.replayIntervalMillis
            : cfg.intervalSeconds * 1000L;
    scheduler.scheduleAtFixedRate(this::safeTick, 0, periodMillis, TimeUnit.MILLISECONDS);
  }

  public void stop() {
    started.set(false);
    scheduler.shutdownNow();
    state.recordTick(System.currentTimeMillis());
  }

  private void safeTick() {
    try {
      tick();
    } catch (Throwable t) {
      System.err.println("[bot] WARN tick failed: " + t);
    }
  }

  void tick() throws Exception {
    Quote q = market.quote();
    lastQuote = q;
    // keep a bounded price history for the indicator provider
    recentPrices.addLast(q.last());
    while (recentPrices.size() > PRICE_HISTORY) recentPrices.removeFirst();

    Optional<SwingEvent> evt = detector.accept(new Sample(System.currentTimeMillis(), q.last()));
    System.out.println(
        "[bot] "
            + TS.withZone(ZoneId.systemDefault()).format(Instant.now())
            + " "
            + q.symbol()
            + " last="
            + fmt(q.last())
            + " dayHigh="
            + fmt(q.dayHigh())
            + " dayLow="
            + fmt(q.dayLow())
            + " dayChange="
            + String.format(Locale.ROOT, "%.2f%%", q.dayChangePct())
            + (evt.isPresent()
                ? "  >>> " + evt.get().description() + " @ " + fmt(evt.get().price())
                : "")
            + " [samples="
            + stateSamples()
            + "]");

    evt.ifPresent(e -> handleEvent(e, q));
    state.recordExtremes(
        detector.lastHigh(), detector.lastHighAt(), detector.lastLow(), detector.lastLowAt());
    state.recordTick(System.currentTimeMillis());

    // demo mode: stop when replay is exhausted
    if (cfg.demo && !market.hasNext()) {
      System.out.println("[bot] replay exhausted — stopping demo");
      stop();
    }
  }

  private long stateSamples() {
    return 0; // samples count is tracked in state; cosmetic field in log
  }

  private void handleEvent(SwingEvent e, Quote q) {
    if (e.fingerprint().equals(state.lastAlertFingerprint())) {
      System.out.println("[bot] duplicate event suppressed (" + e.fingerprint() + ")");
      return;
    }
    lastEvent = e;
    try {
      if (cfg.decisionEnabled) {
        handleDecision(e, q);
        return;
      }
      String narrative = narrator.narrate(buildPrompt(e, q));
      System.out.println(
          "[ai] narrative ("
              + narrative.length()
              + " chars): "
              + narrative.replace('\n', ' ').substring(0, Math.min(160, narrative.length()))
              + "...");
      String subject =
          "[NASDAQ Swing Alert] "
              + e.description().toUpperCase(Locale.ROOT)
              + " "
              + q.symbol()
              + " @ "
              + fmt(e.price());
      String body =
          narrative
              + "\n\n---\n"
              + "Symbol: "
              + q.symbol()
              + "\n"
              + "Event: "
              + e.description()
              + " at "
              + fmt(e.price())
              + "\n"
              + "Previous extreme: "
              + fmt(e.previousExtreme())
              + (e.deltaPct() > 0
                  ? " (" + String.format(Locale.ROOT, "%.2f%%", e.deltaPct()) + ")"
                  : "")
              + "\n"
              + "Detected at: "
              + TS.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(e.atMillis()))
              + "\n"
              + "Day range: "
              + fmt(q.dayLow())
              + " – "
              + fmt(q.dayHigh())
              + "\n"
              + "Prev close: "
              + fmt(q.prevClose())
              + " ("
              + String.format(Locale.ROOT, "%.2f%%", q.dayChangePct())
              + ")\n"
              + "Source: "
              + cfg.marketLabel()
              + ", local Ollama LLM ("
              + cfg.ollamaModel
              + ")\n"
              + "Generated by OpenClaw Nasdaq Swing Bot PoC — for demonstration only, not"
              + " investment advice.\n";
      email.send(subject, body);
      state.recordAlert(e.fingerprint());
      System.out.println("[bot] ✓ alert sent for " + e.description() + " @ " + fmt(e.price()));
    } catch (Exception ex) {
      System.err.println("[bot] WARN alert delivery failed: " + ex);
      // fallback: still record the event so we don't spam-retry a stuck SMTP
      state.recordAlert(e.fingerprint());
    }
  }

  private void handleDecision(SwingEvent e, Quote q) {
    double sentimentScore = (sentiment == null) ? 0.0 : sentiment.score(q.symbol());
    IndicatorContext ind =
        IndicatorProvider.compute(q, new ArrayList<>(recentPrices), cfg.risk.atrSource());
    Double oppositeExtreme =
        e.type() == SwingEvent.Type.HIGH ? detector.lastLow() : detector.lastHigh();

    TradeSignal signal =
        TradeDecider.decide(
            e,
            q,
            sentimentScore,
            ind,
            cfg.decision,
            cfg.risk,
            state.lastAlertAtMillis(),
            System.currentTimeMillis(),
            oppositeExtreme);

    if (signal.direction() == TradeSignal.Direction.HOLD) {
      // Do NOT record the alert: cooldown only advances on non-HOLD signals (EARS CC-030).
      LOG.info(
          "[bot] HOLD {} {} — reason: {}", q.symbol(), e.description(), signal.rejectedReason());
      return;
    }

    String subject =
        "[NASDAQ Trade Signal] "
            + signal.direction()
            + " "
            + q.symbol()
            + " @ "
            + fmt(signal.entry());
    String body = buildTradeEmail(signal, q);
    try {
      email.send(subject, body);
    } catch (Exception ex) {
      System.err.println("[bot] WARN signal delivery failed: " + ex);
      // still record so we don't spam-retry a stuck SMTP
      state.recordAlert(e.fingerprint());
      return;
    }
    state.recordAlert(e.fingerprint());
    System.out.println(
        "[bot] ✓ signal sent: "
            + signal.direction()
            + " "
            + q.symbol()
            + " entry="
            + fmt(signal.entry())
            + " stop="
            + fmt(signal.stop())
            + " target="
            + fmt(signal.target())
            + " size="
            + String.format(Locale.ROOT, "%.2f", signal.size()));
  }

  private String buildTradeEmail(TradeSignal s, Quote q) {
    StringBuilder b = new StringBuilder();
    b.append("Direction: ").append(s.direction()).append('\n');
    b.append("Symbol: ").append(q.symbol()).append('\n');
    b.append("Entry: ").append(fmt(s.entry())).append('\n');
    b.append("Stop: ").append(fmt(s.stop())).append('\n');
    b.append("Target: ").append(fmt(s.target())).append('\n');
    b.append("Size: ").append(String.format(Locale.ROOT, "%.2f", s.size())).append('\n');
    b.append("Confidence: ")
        .append(String.format(Locale.ROOT, "%.3f", s.confidence()))
        .append('\n');
    b.append("Reward/Risk: ")
        .append(String.format(Locale.ROOT, "%.2f", s.riskRewardRatio()))
        .append('\n');
    b.append("Rationale:\n");
    for (String line : s.rationale()) {
      b.append("  - ").append(line).append('\n');
    }
    b.append("\n---\n");
    b.append("Source: ").append(cfg.marketLabel()).append(", rule-based decision engine\n");
    b.append("Generated by OpenClaw Nasdaq Swing Bot PoC — for demonstration only, not")
        .append(" investment advice.\n");
    return b.toString();
  }

  private String buildPrompt(SwingEvent e, Quote q) {
    return "You are the analyst module of an automated market-monitoring bot.\n"
        + "A rule-based detector just confirmed a "
        + e.description()
        + " on "
        + q.symbol()
        + ".\n"
        + "Event details:\n"
        + "  type: "
        + e.description()
        + "\n"
        + "  level: "
        + fmt(e.price())
        + "\n"
        + "  previous confirmed extreme: "
        + fmt(e.previousExtreme())
        + "\n"
        + "  move from previous extreme: "
        + String.format(Locale.ROOT, "%.2f%%", e.deltaPct())
        + "\n"
        + "Market context:\n"
        + "  current price: "
        + fmt(q.last())
        + "\n"
        + "  day range: "
        + fmt(q.dayLow())
        + " - "
        + fmt(q.dayHigh())
        + "\n"
        + "  previous close: "
        + fmt(q.prevClose())
        + " (day change "
        + String.format(Locale.ROOT, "%.2f%%", q.dayChangePct())
        + ")\n"
        + "Write a concise market alert (4-6 sentences) for a trader: state what happened, "
        + "the exact level, how it compares to the previous extreme, and one or two plausible "
        + "causes (e.g., macro news, sector rotation, sentiment) — clearly labeled as speculation. "
        + "Do not give financial advice. Plain text, no markdown.";
  }

  private static String fmt(double v) {
    return String.format(Locale.ROOT, "%,.2f", v);
  }

  public Quote lastQuote() {
    return lastQuote;
  }

  public SwingEvent lastEvent() {
    return lastEvent;
  }
}
