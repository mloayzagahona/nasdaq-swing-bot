/* (C)2026 */
package com.openclaw.bot;

import com.openclaw.bot.ai.AiNarrator;
import com.openclaw.bot.ai.OllamaClient;
import com.openclaw.bot.bot.NasdaqBot;
import com.openclaw.bot.config.BotConfig;
import com.openclaw.bot.decision.DecisionConfig;
import com.openclaw.bot.decision.TradeSignal;
import com.openclaw.bot.email.DebugSmtpSink;
import com.openclaw.bot.email.EmailSender;
import com.openclaw.bot.email.FileEmailSender;
import com.openclaw.bot.email.SmtpEmailSender;
import com.openclaw.bot.market.CsvReplayProvider;
import com.openclaw.bot.market.FinnhubClient;
import com.openclaw.bot.market.MarketDataProvider;
import com.openclaw.bot.market.NasdaqApiClient;
import com.openclaw.bot.market.YahooFinanceClient;
import com.openclaw.bot.risk.RiskConfig;
import com.openclaw.bot.state.StateStore;
import com.openclaw.bot.swing.SwingDetector;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;

/**
 * Entry point. Usage examples:
 *
 * <pre>
 *   # live mode: any US ticker via Finnhub (default provider) — needs FINNHUB_API_KEY
 *   java -jar target/nasdaq-swing-bot-0.1.0.jar --symbol AAPL --interval 60
 *
 *   # keyless live mode: Nasdaq public API (indexes or stocks, auto-detected)
 *   java -jar target/nasdaq-swing-bot-0.1.0.jar --provider NASDAQ --symbol AAPL
 *
 *   # one tick, then exit (good for cron / smoke test)
 *   java -jar target/nasdaq-swing-bot-0.1.0.jar --once
 *
 *   # offline demo over replay data using the built-in debug SMTP sink
 *   java -jar target/nasdaq-swing-bot-0.1.0.jar --demo
 *
 *   # real SMTP
 *   SMTP_HOST=smtp.gmail.com SMTP_PORT=587 SMTP_USERNAME=x SMTP_PASSWORD=... \
 *     MAIL_TO=me@corp.com java -jar target/nasdaq-swing-bot-0.1.0.jar
 * </pre>
 */
/**
 * Entry point for the OpenClaw Nasdaq Swing Bot.
 *
 * <p>This class is responsible for parsing command-line arguments, configuring all necessary
 * services (MarketDataProvider, AiNarrator, EmailSender, StateStore), and wiring them together to
 * start the main polling loop in {@link NasdaqBot}.
 *
 * <p>It supports three primary modes: live polling, single-tick execution, and offline demo mode
 * (using a loopback SMTP sink).
 *
 * @author OpenClaw Development Team
 */
public final class Main {

  public static void main(String[] args) throws Exception {
    BotConfig.Builder b = BotConfig.builder();
    for (int i = 0; i < args.length; i++) {
      switch (args[i]) {
        case "--symbol" -> b.symbol(args[++i]);
        case "--interval" -> b.intervalSeconds(Long.parseLong(args[++i]));
        case "--once" -> b.once(true);
        case "--demo" -> b.demo(true);
        case "--replay" -> b.replayFile(args[++i]);
        case "--model" -> b.ollamaModel(args[++i]);
        case "--ollama-url" -> b.ollamaBaseUrl(args[++i]);
        case "--confirm" -> b.swingConfirm(Integer.parseInt(args[++i]));
        case "--min-delta-pct" -> b.swingMinDeltaPct(Double.parseDouble(args[++i]));
        case "--smtp-host" -> b.smtpHost(args[++i]);
        case "--smtp-port" -> b.smtpPort(Integer.parseInt(args[++i]));
        case "--smtp-user" -> b.smtpUser(args[++i]);
        case "--from" -> b.mailFrom(args[++i]);
        case "--to" -> b.mailTo(args[++i]);
        case "--state" -> b.stateFile(args[++i]);
        case "--capture-dir" -> b.captureDir(args[++i]);
        case "--provider" -> b.provider(BotConfig.MarketProvider.valueOf(args[++i].toUpperCase()));
        case "--finnhub-key" -> b.finnhubApiKey(args[++i]);
        case "--decision-min-confluence" -> b.decisionMinConfluence(Double.parseDouble(args[++i]));
        case "--decision-enabled" -> b.decisionEnabled(true);
        case "--decision-sentiment-threshold" ->
            b.decisionSentimentThreshold(Double.parseDouble(args[++i]));
        case "--decision-cooldown-ms" -> b.decisionCooldownMillis(Long.parseLong(args[++i]));
        case "--decision-allowed-directions" ->
            b.decisionAllowedDirections(parseDirections(args[++i]));
        case "--decision-entry-policy" ->
            b.decisionEntryPolicy(
                DecisionConfig.EntryPolicy.valueOf(args[++i].toUpperCase().replace('-', '_')));
        case "--risk-atr-source" ->
            b.riskAtrSource(
                RiskConfig.AtrSource.valueOf(args[++i].toUpperCase().replace('-', '_')));
        case "--risk-atr-multiplier" -> b.riskAtrMultiplier(Double.parseDouble(args[++i]));
        case "--risk-target-rr" -> b.riskTargetRiskReward(Double.parseDouble(args[++i]));
        case "--risk-percent" -> b.riskPercent(Double.parseDouble(args[++i]));
        case "--risk-equity" -> b.riskEquity(Double.parseDouble(args[++i]));
        case "--risk-min-size" -> b.riskMinSize(Double.parseDouble(args[++i]));
        case "--risk-min-stop-distance-pct" ->
            b.riskMinStopDistancePercent(Double.parseDouble(args[++i]));
        case "-h", "--help" -> {
          usage();
          return;
        }
        default -> {
          System.err.println("Unknown argument: " + args[i]);
          usage();
          return;
        }
      }
    }
    BotConfig cfg = b.build();

    MarketDataProvider market;
    if (cfg.demo || cfg.provider == BotConfig.MarketProvider.CSV) {
      market = new CsvReplayProvider(Path.of(cfg.replayFile), cfg.symbol);
    } else if (cfg.provider == BotConfig.MarketProvider.YAHOO) {
      market = new YahooFinanceClient(cfg.symbol);
    } else if (cfg.provider == BotConfig.MarketProvider.FINNHUB) {
      if (cfg.finnhubApiKey.isEmpty()) {
        throw new IllegalStateException(
            "Provider FINNHUB (default) requires an API key: set FINNHUB_API_KEY or pass"
                + " --finnhub-key KEY. For a keyless run use --provider NASDAQ or --provider"
                + " YAHOO.");
      }
      market = new FinnhubClient(cfg.symbol, cfg.finnhubApiKey);
    } else {
      market = new NasdaqApiClient(cfg.symbol);
    }

    AiNarrator narrator =
        new OllamaClient(
            cfg.ollamaBaseUrl, cfg.ollamaModel, cfg.ollamaTimeoutSeconds, cfg.ollamaTemperature);

    EmailSender email;
    if (!cfg.smtpHost.isEmpty()) {
      email =
          new SmtpEmailSender(
              cfg.smtpHost, cfg.smtpPort, cfg.smtpUser, cfg.smtpPassword, cfg.mailFrom, cfg.mailTo);
    } else if (cfg.demo) {
      // Loopback SMTP sink + the real Jakarta Mail client talking to it,
      // so the demo exercises the actual SMTP delivery path end-to-end.
      DebugSmtpSink sink = new DebugSmtpSink(2525, cfg.captureDir.resolve("debug-smtp.log"));
      email =
          new SmtpEmailSender(
              "127.0.0.1", 2525, null, null, "nasdaq-swing-bot@local", "demo@local");
    } else {
      email = new FileEmailSender(cfg.captureDir, cfg.mailFrom, cfg.mailTo);
    }

    SwingDetector detector = new SwingDetector(cfg.swingConfirm, cfg.swingMinDeltaPct);
    StateStore state = new StateStore(cfg.stateFile);

    NasdaqBot bot = new NasdaqBot(cfg, market, detector, narrator, email, state);
    Runtime.getRuntime().addShutdownHook(new Thread(bot::stop));
    bot.run();
  }

  private static Set<TradeSignal.Direction> parseDirections(String csv) {
    String[] parts = csv.split(",");
    Set<TradeSignal.Direction> out = EnumSet.noneOf(TradeSignal.Direction.class);
    for (String p : parts) {
      out.add(TradeSignal.Direction.valueOf(p.trim().toUpperCase()));
    }
    return out;
  }

  private static void usage() {
    System.out.println(
        """
        Usage: java -jar nasdaq-swing-bot-0.1.0.jar [options]
          --symbol SYM          any ticker (COMP default; e.g. AAPL, MSFT, ^NDX)
          --interval SEC        polling interval (default 60)
          --once                run a single tick then exit
          --demo                replay mode + built-in SMTP sink (no real email)
          --replay FILE         CSV of millis,price for --demo / CSV provider
          --provider NAME       NASDAQ | YAHOO | FINNHUB | CSV (default FINNHUB)
          --finnhub-key KEY    Finnhub API key (env FINNHUB_API_KEY; required for FINNHUB)
          --model MODEL         local Ollama model tag
          --ollama-url URL      Ollama server base URL (default http://localhost:11434)
          --confirm N           swing confirmation bars (default 2)
          --min-delta-pct PCT   min % vs previous extreme to alert (default 0.05)
          --smtp-host HOST      SMTP server (env SMTP_HOST)
          --smtp-port PORT      SMTP port (env SMTP_PORT, default 587)
          --smtp-user USER      SMTP username (env SMTP_USERNAME)
          --to ADDR[,ADDR..]   recipients (env MAIL_TO)
          --from ADDR           sender (env MAIL_FROM)
          --state FILE          state file (default state/bot-state.json)
          --capture-dir DIR     offline alert capture dir (default capture)
          --decision-min-confluence D   min confidence to emit a trade (default 0.5)
          --decision-enabled            enable the trade decision pipeline (default off)
          --decision-sentiment-threshold D  |score| floor for a sentiment vote (default 0.2)
          --decision-cooldown-ms MS      min gap between signals (default 300000)
          --decision-allowed-directions CSV  BUY,SELL subset (default BUY,SELL)
          --decision-entry-policy P      AT_SIGNAL | AT_EXTREME (default AT_SIGNAL)
          --risk-atr-source S            DAY_RANGE_PROXY | ROLLING_STDEV | TRUE_ATR (default DAY_RANGE_PROXY)
          --risk-atr-multiplier M        stop = M × ATR (default 1.5)
          --risk-target-rr R             target = R × stop distance (default 2.0)
          --risk-percent P               % of equity risked per trade (default 1.0)
          --risk-equity E                account equity for sizing (default 10000)
          --risk-min-size S              minimum position size (default 1.0)
          --risk-min-stop-distance-pct P reject if stop < P% of entry (default 0.1)
        """);
  }
}
