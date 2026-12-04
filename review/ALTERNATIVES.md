# Alternatives — `SentimentCli` & `NewsPoller`

## 1. For the CLI (`SentimentCli`)

### a. picocli (recommended)
- **What:** de-facto standard modern Java CLI framework; annotation-driven (`@Command`, `@Option`, `@Parameters`).
- **Why:** kills the fragile hand-rolled `parseArgs()`; free type validation (`Integer`, `double`), automatic usage/help output, exit-code conventions, and subcommands (a natural fit for `single` / `file` / `batch` modes).
- **Cost:** one runtime dependency (shaded into the fat jar already).

### b. Eclipse JCommander
- **What:** lighter-weight, annotation-based alternative to picocli.
- **Why:** minimal API surface if you want fewer abstractions; also produces clean usage text.
- **Cost:** same as picocli (one small dependency).

### c. jbang
- **What:** run Java files as scripts; dependencies declared via `//DEPS` comments.
- **Why:** if the sentiment CLI should run without a Maven build (e.g., standalone ops tool), jbang turns `SentimentCli.java` into an executable script with zero project wiring.

### d. (Do nothing / refactor in place)
- Keep `parseArgs` but split boolean flags from value flags into two clearly separated passes; add a `Set<String> BOOLEAN_FLAGS` constant. Lowest effort; keeps zero new dependencies.

## 2. For the poller (`NewsPoller`)

### a. JDK `ScheduledExecutorService` (recommended, zero deps)
- **What:** `Executors.newSingleThreadScheduledExecutor()` + `scheduleAtFixedRate(...)`.
- **Why:** standard, no dependencies, and gives proper lifecycle: `shutdown()` + `awaitTermination()` handles graceful stop cleanly (fixes BUG-6). One line replaces the `while(true)` loop.

### b. Quartz Scheduler
- **What:** full-featured scheduler (cron expressions, misfire handling, durable job stores).
- **Why:** only needed if you want cron-driven polls (e.g., "every trading day 09:30") or scheduler state persisted across restarts.

### c. Spring Boot `@Scheduled`
- **What:** if the `docs/spring.md` migration proceeds, `@Scheduled(fixedDelay = 300000)` plus a `@Component` bean replaces the poller's `main()` entirely.
- **Why:** leverages the eventual Spring context, property injection (`@Value`), actuator health checks, and auto-restart.

### d. Micronaut `@Scheduled`
- **What:** lighter Spring-like alternative with `@Scheduled` and native-image support.
- **Why:** smaller footprint if you want a DI container but not full Spring.

### e. cron + `--once` style CLI
- **What:** keep a single-tick mode and let the OS scheduler (cron/systemd timer) drive repeats.
- **Why:** simplest possible operational model; no in-process scheduler at all; the repo already has a `--once` pattern on the bot (extend the same idea to the poller).

---

## Selection guidance

| Driver | Choice |
|--------|--------|
| Want a robust CLI with minimal code | **picocli** |
| Want zero new dependencies | JDK `ScheduledExecutorService` + in-place `parseArgs` cleanup |
| Spring migration is planned | Spring Boot `@Scheduled` + `@Value` config |
| Ops-driven polling with OS control | cron/systemd timer + single-tick mode |
| Enterprise scheduling needs | Quartz |
