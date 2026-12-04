/* (C)2026 */
package com.openclaw.bot.config;

import com.openclaw.bot.decision.DecisionConfig;
import com.openclaw.bot.decision.TradeSignal;
import com.openclaw.bot.risk.RiskConfig;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;

/** Runtime configuration for the bot. Precedence: JVM arg > environment variable > default. */
/**
 * Configuration holder for the entire bot.
 *
 * <p>Uses the Builder pattern to allow flexible configuration through CLI flags and environment
 * variables.
 *
 * <p>This class holds critical design choices, such as the swing detection parameters ({@link
 * #swingConfirm}, {@link #swingMinDeltaPct}) and the communication endpoints (Ollama, SMTP).
 *
 * @author OpenClaw Development Team
 */
public final class BotConfig {

  public enum MarketProvider {
    NASDAQ,
    YAHOO,
    FINNHUB,
    CSV
  }

  public final MarketProvider provider;
  public final String symbol;

  public final long intervalSeconds;
  public final boolean once; // run a single tick and exit
  public final boolean demo; // replay mode: fast paced, no real SMTP
  public final String replayFile; // CSV (millis,price) when provider == CSV
  public final long replayIntervalMillis;

  public final String ollamaBaseUrl;
  public final String ollamaModel;
  public final int ollamaTimeoutSeconds;
  public final double ollamaTemperature;

  public final String smtpHost; // empty => no real SMTP, alert is written to capture dir
  public final int smtpPort;
  public final String smtpUser;
  public final String smtpPassword;
  public final String mailFrom;
  public final String mailTo; // comma separated

  public final String finnhubApiKey; // required for provider == FINNHUB (env FINNHUB_API_KEY)

  public final Path stateFile;
  public final Path captureDir;

  public final int swingConfirm; // bars left/right to confirm a swing point
  public final double swingMinDeltaPct;

  public final DecisionConfig decision;
  public final RiskConfig risk;
  public final boolean decisionEnabled;

  private BotConfig(Builder b) {
    this.provider = b.provider;
    this.symbol = b.symbol;
    this.intervalSeconds = b.intervalSeconds;
    this.once = b.once;
    this.demo = b.demo;
    this.replayFile = b.replayFile;
    this.replayIntervalMillis = b.replayIntervalMillis;
    this.ollamaBaseUrl = b.ollamaBaseUrl;
    this.ollamaModel = b.ollamaModel;
    this.ollamaTimeoutSeconds = b.ollamaTimeoutSeconds;
    this.ollamaTemperature = b.ollamaTemperature;
    this.smtpHost = b.smtpHost;
    this.smtpPort = b.smtpPort;
    this.smtpUser = b.smtpUser;
    this.smtpPassword = b.smtpPassword;
    this.mailFrom = b.mailFrom;
    this.mailTo = b.mailTo;
    this.finnhubApiKey = b.finnhubApiKey;
    this.stateFile = b.stateFile;
    this.captureDir = b.captureDir;
    this.swingConfirm = b.swingConfirm;
    this.swingMinDeltaPct = b.swingMinDeltaPct;
    this.decision = b.decision.build();
    this.risk = b.risk.build();
    this.decisionEnabled = b.decisionEnabled;
  }

  public static BotConfig defaults() {
    return new Builder().build();
  }

  public static Builder builder() {
    return new Builder();
  }

  public String describe() {
    return "provider="
        + provider
        + " symbol="
        + symbol
        + " interval="
        + intervalSeconds
        + "s"
        + " ollama="
        + ollamaBaseUrl
        + " model="
        + ollamaModel
        + " smtp="
        + (smtpHost.isEmpty() ? "off(file-capture)" : smtpHost + ":" + smtpPort)
        + " state="
        + stateFile
        + " swingConfirm="
        + swingConfirm
        + " minDelta%="
        + swingMinDeltaPct
        + " decision="
        + decision.minConfluence()
        + "/"
        + decision.cooldownMillis()
        + "ms risk=atrMult:"
        + risk.atrMultiplier()
        + " rr:"
        + risk.targetRiskReward()
        + " risk%:"
        + risk.riskPercent();
  }

  /** Human-readable label for the active market-data source (used in alert emails). */
  public String marketLabel() {
    return switch (provider) {
      case FINNHUB -> "Finnhub";
      case YAHOO -> "Yahoo Finance";
      case CSV -> "CSV replay";
      default -> "Nasdaq public API";
    };
  }

  public static final class Builder {
    private MarketProvider provider = MarketProvider.FINNHUB;
    private String symbol = "COMP";
    private long intervalSeconds = 60;
    private boolean once = false;
    private boolean demo = false;
    private String replayFile = "data/replay.csv";
    private long replayIntervalMillis = 1500;
    private String ollamaBaseUrl =
        System.getenv().getOrDefault("OLLAMA_BASE_URL", "http://localhost:11434");
    private String ollamaModel =
        System.getenv().getOrDefault("OLLAMA_MODEL", "gemma4-e4b-64k:latest");
    private int ollamaTimeoutSeconds = 90;
    private double ollamaTemperature = 0.3;
    private String smtpHost = System.getenv().getOrDefault("SMTP_HOST", "");
    private int smtpPort = Integer.parseInt(System.getenv().getOrDefault("SMTP_PORT", "587"));
    private String smtpUser = System.getenv().getOrDefault("SMTP_USERNAME", "");
    private String smtpPassword = System.getenv().getOrDefault("SMTP_PASSWORD", "");
    private String mailFrom = System.getenv().getOrDefault("MAIL_FROM", "nasdaq-swing-bot@local");
    private String mailTo = System.getenv().getOrDefault("MAIL_TO", "");
    private String finnhubApiKey = System.getenv().getOrDefault("FINNHUB_API_KEY", "");
    private Path stateFile =
        Path.of(System.getenv().getOrDefault("BOT_STATE", "state/bot-state.json"));
    private Path captureDir = Path.of(System.getenv().getOrDefault("BOT_CAPTURE_DIR", "capture"));
    private int swingConfirm = 2;
    private double swingMinDeltaPct = 0.05;
    private DecisionConfig.Builder decision = DecisionConfig.builder();
    private RiskConfig.Builder risk = RiskConfig.builder();
    private boolean decisionEnabled = false;

    // env fallbacks for decision/risk (CC-034: per-field, not uniform)
    {
      String minConf = System.getenv("DECISION_MIN_CONFLUENCE");
      if (minConf != null && !minConf.isBlank()) {
        decision = decision.minConfluence(Double.parseDouble(minConf));
      }
      String cooldown = System.getenv("DECISION_COOLDOWN_MS");
      if (cooldown != null && !cooldown.isBlank()) {
        decision = decision.cooldownMillis(Long.parseLong(cooldown));
      }
      String dirs = System.getenv("DECISION_ALLOWED_DIRECTIONS");
      if (dirs != null && !dirs.isBlank()) {
        Set<TradeSignal.Direction> parsed = EnumSet.noneOf(TradeSignal.Direction.class);
        for (String d : dirs.split(",")) {
          parsed.add(TradeSignal.Direction.valueOf(d.trim().toUpperCase()));
        }
        decision = decision.allowedDirections(parsed);
      }
      String atrSource = System.getenv("RISK_ATR_SOURCE");
      if (atrSource != null && !atrSource.isBlank()) {
        risk = risk.atrSource(RiskConfig.AtrSource.valueOf(atrSource.trim().toUpperCase()));
      }
      String atrMult = System.getenv("RISK_ATR_MULTIPLIER");
      if (atrMult != null && !atrMult.isBlank()) {
        risk = risk.atrMultiplier(Double.parseDouble(atrMult));
      }
      String rr = System.getenv("RISK_TARGET_RR");
      if (rr != null && !rr.isBlank()) {
        risk = risk.targetRiskReward(Double.parseDouble(rr));
      }
      String pct = System.getenv("RISK_PERCENT");
      if (pct != null && !pct.isBlank()) {
        risk = risk.riskPercent(Double.parseDouble(pct));
      }
      String equity = System.getenv("RISK_EQUITY");
      if (equity != null && !equity.isBlank()) {
        risk = risk.equity(Double.parseDouble(equity));
      }
      String enabled = System.getenv("DECISION_ENABLED");
      if (enabled != null && !enabled.isBlank()) {
        decisionEnabled = Boolean.parseBoolean(enabled);
      }
    }

    public Builder provider(MarketProvider v) {
      this.provider = v;
      return this;
    }

    public Builder symbol(String v) {
      if (v != null && !v.isBlank()) this.symbol = v.trim().toUpperCase();
      return this;
    }

    public Builder intervalSeconds(long v) {
      if (v > 0) this.intervalSeconds = v;
      return this;
    }

    public Builder once(boolean v) {
      this.once = v;
      return this;
    }

    public Builder demo(boolean v) {
      this.demo = v;
      return this;
    }

    public Builder replayFile(String v) {
      if (v != null && !v.isBlank()) this.replayFile = v;
      return this;
    }

    public Builder replayIntervalMillis(long v) {
      if (v > 0) this.replayIntervalMillis = v;
      return this;
    }

    public Builder ollamaBaseUrl(String v) {
      if (v != null && !v.isBlank()) this.ollamaBaseUrl = v;
      return this;
    }

    public Builder ollamaModel(String v) {
      if (v != null && !v.isBlank()) this.ollamaModel = v;
      return this;
    }

    public Builder ollamaTimeoutSeconds(int v) {
      if (v > 0) this.ollamaTimeoutSeconds = v;
      return this;
    }

    public Builder ollamaTemperature(double v) {
      if (v >= 0) this.ollamaTemperature = v;
      return this;
    }

    public Builder smtpHost(String v) {
      if (v != null) this.smtpHost = v;
      return this;
    }

    public Builder smtpPort(int v) {
      if (v > 0) this.smtpPort = v;
      return this;
    }

    public Builder smtpUser(String v) {
      if (v != null) this.smtpUser = v;
      return this;
    }

    public Builder smtpPassword(String v) {
      if (v != null) this.smtpPassword = v;
      return this;
    }

    public Builder mailFrom(String v) {
      if (v != null && !v.isBlank()) this.mailFrom = v;
      return this;
    }

    public Builder mailTo(String v) {
      if (v != null) this.mailTo = v;
      return this;
    }

    public Builder finnhubApiKey(String v) {
      if (v != null) this.finnhubApiKey = v.trim();
      return this;
    }

    public Builder stateFile(String v) {
      if (v != null && !v.isBlank()) this.stateFile = Path.of(v);
      return this;
    }

    public Builder captureDir(String v) {
      if (v != null && !v.isBlank()) this.captureDir = Path.of(v);
      return this;
    }

    public Builder swingConfirm(int v) {
      if (v > 0) this.swingConfirm = v;
      return this;
    }

    public Builder swingMinDeltaPct(double v) {
      if (v >= 0) this.swingMinDeltaPct = v;
      return this;
    }

    // --- decision / risk configuration ---

    public Builder decisionEnabled(boolean v) {
      this.decisionEnabled = v;
      return this;
    }

    public Builder decisionMinConfluence(double v) {
      this.decision =
          DecisionConfig.builder()
              .minConfluence(v)
              .sentimentThreshold(decision.build().sentimentThreshold())
              .cooldownMillis(decision.build().cooldownMillis())
              .allowedDirections(decision.build().allowedDirections())
              .entryPolicy(decision.build().entryPolicy());
      return this;
    }

    public Builder decisionSentimentThreshold(double v) {
      this.decision =
          DecisionConfig.builder()
              .minConfluence(decision.build().minConfluence())
              .sentimentThreshold(v)
              .cooldownMillis(decision.build().cooldownMillis())
              .allowedDirections(decision.build().allowedDirections())
              .entryPolicy(decision.build().entryPolicy());
      return this;
    }

    public Builder decisionCooldownMillis(long v) {
      this.decision =
          DecisionConfig.builder()
              .minConfluence(decision.build().minConfluence())
              .sentimentThreshold(decision.build().sentimentThreshold())
              .cooldownMillis(v)
              .allowedDirections(decision.build().allowedDirections())
              .entryPolicy(decision.build().entryPolicy());
      return this;
    }

    public Builder decisionAllowedDirections(Set<TradeSignal.Direction> v) {
      this.decision =
          DecisionConfig.builder()
              .minConfluence(decision.build().minConfluence())
              .sentimentThreshold(decision.build().sentimentThreshold())
              .cooldownMillis(decision.build().cooldownMillis())
              .allowedDirections(v)
              .entryPolicy(decision.build().entryPolicy());
      return this;
    }

    public Builder decisionEntryPolicy(DecisionConfig.EntryPolicy v) {
      this.decision =
          DecisionConfig.builder()
              .minConfluence(decision.build().minConfluence())
              .sentimentThreshold(decision.build().sentimentThreshold())
              .cooldownMillis(decision.build().cooldownMillis())
              .allowedDirections(decision.build().allowedDirections())
              .entryPolicy(v);
      return this;
    }

    public Builder riskAtrSource(RiskConfig.AtrSource v) {
      this.risk =
          RiskConfig.builder()
              .atrSource(v)
              .atrMultiplier(risk.build().atrMultiplier())
              .targetRiskReward(risk.build().targetRiskReward())
              .riskPercent(risk.build().riskPercent())
              .equity(risk.build().equity())
              .minStopDistancePercent(risk.build().minStopDistancePercent())
              .minSize(risk.build().minSize());
      return this;
    }

    public Builder riskAtrMultiplier(double v) {
      this.risk =
          RiskConfig.builder()
              .atrSource(risk.build().atrSource())
              .atrMultiplier(v)
              .targetRiskReward(risk.build().targetRiskReward())
              .riskPercent(risk.build().riskPercent())
              .equity(risk.build().equity())
              .minStopDistancePercent(risk.build().minStopDistancePercent())
              .minSize(risk.build().minSize());
      return this;
    }

    public Builder riskTargetRiskReward(double v) {
      this.risk =
          RiskConfig.builder()
              .atrSource(risk.build().atrSource())
              .atrMultiplier(risk.build().atrMultiplier())
              .targetRiskReward(v)
              .riskPercent(risk.build().riskPercent())
              .equity(risk.build().equity())
              .minStopDistancePercent(risk.build().minStopDistancePercent())
              .minSize(risk.build().minSize());
      return this;
    }

    public Builder riskPercent(double v) {
      this.risk =
          RiskConfig.builder()
              .atrSource(risk.build().atrSource())
              .atrMultiplier(risk.build().atrMultiplier())
              .targetRiskReward(risk.build().targetRiskReward())
              .riskPercent(v)
              .equity(risk.build().equity())
              .minStopDistancePercent(risk.build().minStopDistancePercent())
              .minSize(risk.build().minSize());
      return this;
    }

    public Builder riskEquity(double v) {
      this.risk =
          RiskConfig.builder()
              .atrSource(risk.build().atrSource())
              .atrMultiplier(risk.build().atrMultiplier())
              .targetRiskReward(risk.build().targetRiskReward())
              .riskPercent(risk.build().riskPercent())
              .equity(v)
              .minStopDistancePercent(risk.build().minStopDistancePercent())
              .minSize(risk.build().minSize());
      return this;
    }

    public Builder riskMinStopDistancePercent(double v) {
      this.risk =
          RiskConfig.builder()
              .atrSource(risk.build().atrSource())
              .atrMultiplier(risk.build().atrMultiplier())
              .targetRiskReward(risk.build().targetRiskReward())
              .riskPercent(risk.build().riskPercent())
              .equity(risk.build().equity())
              .minStopDistancePercent(v)
              .minSize(risk.build().minSize());
      return this;
    }

    public Builder riskMinSize(double v) {
      this.risk =
          RiskConfig.builder()
              .atrSource(risk.build().atrSource())
              .atrMultiplier(risk.build().atrMultiplier())
              .targetRiskReward(risk.build().targetRiskReward())
              .riskPercent(risk.build().riskPercent())
              .equity(risk.build().equity())
              .minStopDistancePercent(risk.build().minStopDistancePercent())
              .minSize(v);
      return this;
    }

    public BotConfig build() {
      return new BotConfig(this);
    }
  }
}
