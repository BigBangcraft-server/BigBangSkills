package com.bigbangcraft.bigbangskills.common.persistence;

import com.bigbangcraft.bigbangskills.common.progression.ProgressionScale;
import com.bigbangcraft.bigbangskills.api.ProgressionScope;
import com.bigbangcraft.bigbangskills.api.SkillId;
import com.bigbangcraft.bigbangskills.common.config.PilotAccess;
import com.bigbangcraft.bigbangskills.common.leaderboard.Rankings;
import com.bigbangcraft.bigbangskills.api.XpSource;
import com.bigbangcraft.bigbangskills.common.config.RuntimePersistenceConfig;
import com.bigbangcraft.bigbangskills.common.progression.PlayerProgress;
import com.bigbangcraft.bigbangskills.common.progression.SkillProgress;
import com.bigbangcraft.bigbangskills.common.skill.BlockBreakAction;
import com.bigbangcraft.bigbangskills.common.skill.GameplayService;
import com.bigbangcraft.bigbangskills.common.skill.SkillRegistry;
import com.bigbangcraft.bigbangskills.common.skill.SkillAwardAction;
import com.bigbangcraft.bigbangskills.common.skill.SkillRelationships;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** MAIN THREAD API; repository continuations return here through mainExecutor. */
public final class PlayerProgressService implements AutoCloseable {
    public enum State { LOADING, READY, DIRTY, SAVING, FAILED, UNLOADING }
    public record AdminResult(boolean accepted, UUID playerId, com.bigbangcraft.bigbangskills.api.SkillId skillId, BigDecimal oldXp, BigDecimal newXp, int oldLevel, int newLevel, String reason) {}
    private record PendingAction(BlockBreakAction action, BigDecimal miningXp, BigDecimal woodcuttingXp, SkillAwardAction award) {}
    record PendingSave(UUID eventId, UUID playerId, com.bigbangcraft.bigbangskills.api.SkillId skillId, ProgressionScope scope, BigDecimal amount, XpSource source, String reason) {
        CompletionStage<Void> persist(ProgressRepository repository) {
            return repository.applyOrConfirmDelta(eventId, playerId, skillId, scope, amount, source, reason).thenAccept(saved -> {
                if (!Boolean.TRUE.equals(saved)) throw new IllegalStateException("Unconfirmed XP write " + eventId);
            });
        }
    }
    private record LeaderboardCache(List<LeaderboardRow> rows, Instant refreshedAt) {}
    private static final class Entry {
        private final UUID playerId;
        private final ProgressionScope scope;
        private final ArrayDeque<PendingAction> preload = new ArrayDeque<>();
        private final ArrayDeque<PendingSave> saves = new ArrayDeque<>();
        private PlayerProgress progress;
        private State state = State.LOADING;
        private boolean loadStarted;
        private boolean unloading;
        private boolean reloadRequested;
        private boolean flushInFlight;
        private CompletionStage<Void> writing;
        private int writingCount;
        private Instant warnAfter = Instant.MIN;
        private int retryAttempt;
        private Instant retryAt = Instant.MIN;
        private CompletableFuture<Void> unload = new CompletableFuture<>();

        private Entry(UUID playerId, ProgressionScope scope) { this.playerId = playerId; this.scope = scope; }
    }

    private final ProgressRepository repository;
    private final SkillRegistry registry;
    private final GameplayService gameplay;
    private final RuntimePersistenceConfig config;
    private final Executor mainExecutor;
    private final ScheduledExecutorService scheduler;
    private final Consumer<String> log;
    private final Clock clock;
    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();
    private final Map<String, LeaderboardCache> leaderboardCache = new ConcurrentHashMap<>();
    private record RankingCache(ProgressionScope scope, PilotAccess access, Instant started, CompletableFuture<Rankings> result) {}
    private volatile RankingCache rankingCache;
    private boolean rankingsDisabled;

    public void disableRankings() { rankingsDisabled = true; }
    private java.util.Set<UUID> rankingExclusions = java.util.Set.of();

    /** Configure once at startup. Exclusions affect ranking editions only, never persisted balances. */
    public void setRankingExclusions(java.util.Set<UUID> excluded) {
        rankingExclusions = java.util.Set.copyOf(excluded);
        rankingCache = null;
    }
    private final AtomicLong loads = new AtomicLong();
    private final AtomicLong loadFailures = new AtomicLong();
    private final AtomicLong saves = new AtomicLong();
    private final AtomicLong saveFailures = new AtomicLong();
    private volatile boolean accepting = true;
    // A failed operation is a health signal. Only schema initialization gates new profiles.
    private boolean initialized;
    private volatile boolean databaseHealthy;
    private volatile String databaseDriver = "unknown";
    private volatile Instant lastSuccessfulFlush;
    private volatile String lastFailedFlush = "none";
    private volatile long lastDatabaseLatencyMillis;
    private ScheduledFuture<?> periodicFlush;
    private PendingXpLog recovery;
    private java.util.function.ToIntBiFunction<UUID, String> headRate = (player, skill) -> 0;

    public void setHeadRate(java.util.function.ToIntBiFunction<UUID, String> rate) {
        if (periodicFlush != null) throw new IllegalStateException("Already started");
        headRate = java.util.Objects.requireNonNull(rate);
    }

    private int rate(UUID player, com.bigbangcraft.bigbangskills.api.SkillId skill) {
        if (skill == null || !"bigbangskills".equals(skill.namespace()) || SkillRelationships.isChild(skill)) return 0;
        try { return headRate.applyAsInt(player, skill.path()); }
        catch (RuntimeException | LinkageError unavailable) { return 0; }
    }
    private java.util.function.Predicate<UUID> gameplayAllowed = id -> true;

    /** Live game input only. Replay, SQL confirmations and explicit administration are not new gameplay. */
    public void setGameplayGate(java.util.function.Predicate<UUID> gate) {
        if (periodicFlush != null) throw new IllegalStateException("Already started");
        gameplayAllowed = java.util.Objects.requireNonNull(gate);
    }
    private CompletableFuture<Void> stop;
    private volatile boolean drainExpired;

    // Minecraft may execute callbacks inline on the caller during shutdown.
    private void postWhileRunning(Runnable task) {
        if (accepting) mainExecutor.execute(() -> {
            if (accepting) task.run();
        });
    }

    /** Bind before start. Both game loaders use a world-local log tied to the server and database. */
    public void enableRecovery(java.nio.file.Path directory, String partition) {
        if (periodicFlush != null || recovery != null) throw new IllegalStateException("Already started");
        recovery = new PendingXpLog(directory, partition);
    }

    public PlayerProgressService(ProgressRepository repository, SkillRegistry registry, GameplayService gameplay, RuntimePersistenceConfig config, Executor mainExecutor, ScheduledExecutorService scheduler, Consumer<String> log) {
        this(repository, registry, gameplay, config, mainExecutor, scheduler, log, Clock.systemUTC());
    }

    public PlayerProgressService(ProgressRepository repository, SkillRegistry registry, GameplayService gameplay, RuntimePersistenceConfig config, Executor mainExecutor, ScheduledExecutorService scheduler, Consumer<String> log, Clock clock) {
        this.repository = repository;
        this.registry = registry;
        this.gameplay = gameplay;
        this.config = config;
        this.mainExecutor = mainExecutor;
        this.scheduler = scheduler;
        this.log = log;
        this.clock = clock;
    }

    public void start(Supplier<CompletionStage<Void>> initializer) {
        periodicFlush = scheduler.scheduleAtFixedRate(() -> postWhileRunning(this::flush), config.flushIntervalSeconds(), config.flushIntervalSeconds(), TimeUnit.SECONDS);
        attemptInitialization(initializer, 0);
    }

    private void attemptInitialization(Supplier<CompletionStage<Void>> initializer, int attempt) {
        if (!accepting) return;
        CompletionStage<Void> result;
        try { result = initializer.get(); } catch (Throwable failure) { result = CompletableFuture.failedFuture(failure); }
        if (recovery != null) result = result.thenRunAsync(() -> recovery.recover(repository), scheduler);
        result.whenComplete((ignored, failure) -> postWhileRunning(() -> {
            if (!accepting) return;
            if (failure == null) {
                initialized = true;
                databaseHealthy = true;
                entries.values().forEach(this::startLoad);
                return;
            }
            databaseHealthy = false;
            log.accept("BigBangSkills database unavailable during startup: " + message(failure) + "; gameplay remains queued with bounded limits");
            var next = Math.min(attempt + 1, config.retryBackoff().size() - 1);
            scheduler.schedule(() -> attemptInitialization(initializer, next), config.retryBackoff().get(next).toSeconds(), TimeUnit.SECONDS);
        }));
    }

    public void setDatabaseDriver(String driver) { databaseDriver = driver == null || driver.isBlank() ? "unknown" : driver; }

    public void load(UUID playerId, ProgressionScope scope) {
        if (!accepting) return;
        var entry = entries.computeIfAbsent(playerId, id -> new Entry(id, scope));
        if (!entry.scope.equals(scope)) throw new IllegalStateException("Progression scope changed while player is cached");
        if (entry.unloading) {
            // A second disconnect can cancel this request while the previous save is outstanding.
            entry.reloadRequested = true;
            return;
        }
        if (initialized) startLoad(entry);
    }

    private void startLoad(Entry entry) {
        if (entry.progress != null || !initialized || entry.loadStarted || entry.state == State.READY || entry.state == State.DIRTY || entry.state == State.SAVING) return;
        entry.loadStarted = true;
        entry.state = State.LOADING;
        repository.loadAll(entry.playerId, registry.snapshot().keySet(), entry.scope).whenComplete((rows, failure) -> postWhileRunning(() -> finishLoad(entry, rows, failure)));
    }

    private void finishLoad(Entry entry, List<ProgressRow> rows, Throwable failure) {
        entry.loadStarted = false;
        if (failure != null) {
            loadFailures.incrementAndGet();
            databaseHealthy = false;
            entry.state = State.FAILED;
            entry.retryAt = clock.instant().plus(nextBackoff(entry.retryAttempt++));
            lastFailedFlush = "load: " + message(failure);
            log.accept("BigBangSkills profile load failed for " + entry.playerId + ": " + message(failure));
            scheduler.schedule(() -> postWhileRunning(() -> { if (entries.get(entry.playerId) == entry) { databaseHealthy = true; startLoad(entry); } }), Math.max(1, Duration.between(clock.instant(), entry.retryAt).toSeconds()), TimeUnit.SECONDS);
            return;
        }
        var unloading = entry.unloading;
        var progress = new PlayerProgress(entry.playerId);
        registry.snapshot().forEach((id, definition) -> progress.put(new SkillProgress(id, BigDecimal.ZERO, definition.curve().initialLevel(), 0)));
        rows.forEach(row -> registry.get(row.skillId()).ifPresent(definition -> progress.put(new SkillProgress(row.skillId(), row.totalXp(), definition.curve().levelAt(row.totalXp(), definition.maxLevel()), row.revision()))));
        progress.refreshDerived();
        entry.progress = progress;
        loads.incrementAndGet();
        databaseHealthy = true;
        entry.state = unloading ? State.UNLOADING : State.READY;
        while (!entry.preload.isEmpty()) {
            var pending = entry.preload.removeFirst();
            var result = processAction(entry, pending);
            if ("persistence_queue_full".equals(result.reason())) { entry.preload.addFirst(pending); break; }
        }
        if (entry.saves.isEmpty()) {
            if (unloading) finishUnload(entry); else entry.state = State.READY;
        } else if (unloading) startFlush(entry);
    }

    public GameplayService.Outcome blockBreak(BlockBreakAction action, BigDecimal miningXp, BigDecimal woodcuttingXp) {
        var entry = entries.get(action.playerId());
        if (entry == null) return rejected("profile_not_loaded");
        if (entry.unloading || !accepting) return rejected("profile_unloading");
        if (!gameplayAllowed.test(action.playerId())) return rejected("protected_activity");
        if (entry.progress == null || (recovery == null && entry.state == State.FAILED)) {
            if (entry.preload.size() >= config.maxPreloadXpPerPlayer()) return queueFull(entry, "profile_loading_queue_full");
            entry.preload.addLast(new PendingAction(action, miningXp, woodcuttingXp, null));
            return rejected("profile_loading_queued");
        }
        if (entry.saves.size() >= config.maxPendingSaveEventsPerPlayer()) return queueFull(entry, "persistence_queue_full");
        return processAction(entry, new PendingAction(action, miningXp, woodcuttingXp, null));
    }

    public GameplayService.Outcome blockBreak(BlockBreakAction action) {
        var entry = entries.get(action.playerId());
        if (entry == null) return rejected("profile_not_loaded");
        if (entry.unloading || !accepting) return rejected("profile_unloading");
        if (!gameplayAllowed.test(action.playerId())) return rejected("protected_activity");
        if (entry.progress == null || (recovery == null && entry.state == State.FAILED)) {
            if (entry.preload.size() >= config.maxPreloadXpPerPlayer()) return queueFull(entry, "profile_loading_queue_full");
            entry.preload.addLast(new PendingAction(action, null, null, null));
            return rejected("profile_loading_queued");
        }
        if (entry.saves.size() >= config.maxPendingSaveEventsPerPlayer()) return queueFull(entry, "persistence_queue_full");
        return processAction(entry, new PendingAction(action, null, null, null),
                rate(action.playerId(), GameplayService.skillFor(action)));
    }

    public GameplayService.Outcome award(SkillAwardAction action) {
        var entry = entries.get(action.playerId());
        if (entry == null) return rejected("profile_not_loaded");
        if (entry.unloading || !accepting) return rejected("profile_unloading");
        if (!gameplayAllowed.test(action.playerId())) return rejected("protected_activity");
        if (entry.progress == null || (recovery == null && entry.state == State.FAILED)) {
            if (entry.preload.size() >= config.maxPreloadXpPerPlayer()) return queueFull(entry, "profile_loading_queue_full");
            entry.preload.addLast(new PendingAction(null, null, null, action));
            return rejected("profile_loading_queued");
        }
        if (entry.saves.size() >= config.maxPendingSaveEventsPerPlayer()) return queueFull(entry, "persistence_queue_full");
        return processAction(entry, new PendingAction(null, null, null, action),
                com.bigbangcraft.bigbangskills.common.xp.HeadBonus.eligible(action) ? rate(action.playerId(), action.skillId()) : 0);
    }

    private GameplayService.Outcome queueFull(Entry entry, String reason) {
        var now = clock.instant();
        if (!now.isBefore(entry.warnAfter)) {
            entry.warnAfter = now.plusSeconds(10);
            log.accept("BigBangSkills XP rejected " + reason + " for " + entry.playerId
                    + ", pending=" + entry.saves.size() + ", preload=" + entry.preload.size());
        }
        return rejected(reason);
    }

    private GameplayService.Outcome processAction(Entry entry, PendingAction pending) {
        // Preloaded actions and externally supplied block amounts never inherit a later selection.
        return processAction(entry, pending, 0);
    }

    private GameplayService.Outcome processAction(Entry entry, PendingAction pending, int percent) {
        var started = SkillMetrics.start();
        try {
            return recordAction(entry, pending, percent);
        } finally {
            SkillMetrics.ACCEPT.finish(started);
        }
    }

    private GameplayService.Outcome recordAction(Entry entry, PendingAction pending, int percent) {
        if (recovery == null) return audit(evaluate(entry, pending, percent));
        int count = entry.saves.size();
        var previousState = entry.state;
        var skill = pending.award() == null ? GameplayService.skillFor(pending.action()) : pending.award().skillId();
        if (skill == null) return rejected("block_not_configured");
        // Copy the affected state only, not the entire profile on every gathering event.
        var before = entry.progress.get(skill);
        var parents = SkillRelationships.isChild(skill) ? SkillRelationships.parents(skill).stream()
                .map(entry.progress::get).toList() : List.<SkillProgress>of();
        var result = evaluate(entry, pending, percent);
        if (!result.accepted()) return result;
        var events = new java.util.ArrayList<PendingSave>(2);
        var iterator = entry.saves.descendingIterator();
        for (int i = count; i < entry.saves.size(); i++) events.addFirst(iterator.next());
        var started = SkillMetrics.start();
        boolean appended = recovery.append(events);
        SkillMetrics.JOURNAL.finish(started);
        if (appended) return audit(result);
        // Every registry skill is initialized at load.
        if (before != null) entry.progress.put(before);
        for (var parent : parents) if (parent != null) entry.progress.put(parent);
        while (entry.saves.size() > count) entry.saves.removeLast();
        entry.state = previousState;
        return rejected("recovery_unavailable");
    }

    private static GameplayService.Outcome audit(GameplayService.Outcome result) {
        if (result.accepted() && result.headExtra().signum() > 0)
            System.getLogger("bigbangskills.head").log(System.Logger.Level.INFO,
                    "accepted event={0} skill={1} base={2} extra={3}", result.requestId(), result.skillId(),
                    result.amount().subtract(result.headExtra()).toPlainString(), result.headExtra().toPlainString());
        return result;
    }

    private GameplayService.Outcome evaluate(Entry entry, PendingAction pending, int percent) {
        if (entry.saves.size() >= config.maxPendingSaveEventsPerPlayer()) return queueFull(entry, "persistence_queue_full");
        if (pending.award() != null && !entry.scope.equals(pending.award().scope())) return rejected("scope_mismatch");
        if (pending.award() != null && SkillRelationships.isChild(pending.award().skillId())) return processChildAward(entry, pending.award());
        var result = pending.award() != null
                ? gameplay.award(entry.progress, pending.award(), percent)
                : pending.miningXp() == null
                    ? gameplay.blockBreak(entry.progress, pending.action(), entry.scope, percent)
                    : gameplay.blockBreak(entry.progress, pending.action(), pending.miningXp(), pending.woodcuttingXp(), entry.scope);
        if (result.accepted()) {
            var playerId = pending.award() == null ? pending.action().playerId() : pending.award().playerId();
            entry.saves.addLast(new PendingSave(result.requestId(), playerId, result.skillId(), result.scope(), result.amount(), pending.award() == null ? XpSource.BLOCK_BREAK : pending.award().source(), pending.award() == null ? pending.action().blockId() : pending.award().reason()));
            entry.state = State.DIRTY;
        }
        return result;
    }

    private GameplayService.Outcome processChildAward(Entry entry, SkillAwardAction child) {
        var configurationRejection = gameplay.configurationRejection(child);
        if (configurationRejection != null) return rejected(configurationRejection);
        var parents = SkillRelationships.parents(child.skillId());
        if (entry.saves.size() + parents.size() > config.maxPendingSaveEventsPerPlayer()) return queueFull(entry, "persistence_queue_full");
        var before = entry.progress.get(child.skillId()) == null ? ProgressionScale.CURRENT.initialLevel : entry.progress.get(child.skillId()).level();
        var split = child.amount().divide(BigDecimal.valueOf(parents.size()), 8, java.math.RoundingMode.DOWN);
        var total = BigDecimal.ZERO;
        UUID requestId = null;
        String reason = "zero_xp";
        for (var parent : parents) {
            var parentAction = new SkillAwardAction(child.playerId(), parent, split, child.source(), child.reason(), child.scope(), child.realPlayer(), child.eventCancelled(), child.pvp(), child.pve());
            var result = gameplay.award(entry.progress, parentAction);
            reason = result.reason();
            if (!result.accepted()) continue;
            if (requestId == null) requestId = result.requestId();
            total = total.add(result.amount());
            entry.saves.addLast(new PendingSave(result.requestId(), child.playerId(), parent, child.scope(), result.amount(), child.source(), child.reason()));
        }
        entry.progress.refreshDerived();
        var after = entry.progress.get(child.skillId()) == null ? before : entry.progress.get(child.skillId()).level();
        if (total.signum() > 0) entry.state = State.DIRTY;
        return new GameplayService.Outcome(total.signum() > 0, child.skillId(), total, total.signum() > 0 ? "accepted" : reason, requestId, child.scope(), before, after);
    }

    public Optional<PlayerProgress> progress(UUID playerId) {
        var entry = entries.get(playerId);
        if (entry == null || entry.progress == null || entry.state == State.LOADING) return Optional.empty();
        entry.progress.refreshDerived();
        return Optional.of(entry.progress);
    }

    public Map<UUID, PlayerProgress> progressSnapshot() {
        return entries.values().stream().filter(entry -> entry.progress != null).peek(entry -> entry.progress.refreshDerived()).collect(java.util.stream.Collectors.toUnmodifiableMap(entry -> entry.playerId, entry -> entry.progress));
    }

    public State state(UUID playerId) { var entry = entries.get(playerId); return entry == null ? State.FAILED : entry.state; }

    public record ResetSummary(int accepted, int requested) {}

    /** Reports per-skill acceptance. Online writes still need their normal flush. */
    public CompletionStage<ResetSummary> adminReset(UUID playerId, com.bigbangcraft.bigbangskills.api.SkillId requested,
                                                     ProgressionScope scope) {
        var ids = requested == null ? registry.snapshot().keySet().stream().filter(id -> !SkillRelationships.isChild(id))
                : java.util.stream.Stream.of(requested);
        var outcomes = ids.map(id -> adminSet(playerId, id, BigDecimal.ZERO, scope, "admin_reset")
                .toCompletableFuture()).toList();
        return CompletableFuture.allOf(outcomes.toArray(CompletableFuture[]::new)).thenApply(ignored ->
                new ResetSummary((int) outcomes.stream().filter(result -> result.join().accepted()).count(), outcomes.size()));
    }

    /** MAIN THREAD API; offline reads/writes stay on the repository executor. */
    public CompletionStage<AdminResult> adminSet(UUID playerId, com.bigbangcraft.bigbangskills.api.SkillId skillId, BigDecimal totalXp, ProgressionScope scope, String reason) {
        if (!accepting || !validAdminAmount(totalXp) || totalXp.signum() < 0) return CompletableFuture.completedFuture(adminRejected(playerId, skillId, "invalid_xp"));
        if (SkillRelationships.isChild(skillId)) return CompletableFuture.completedFuture(adminRejected(playerId, skillId, "derived_skill"));
        var definition = registry.get(skillId).orElse(null);
        if (definition == null) return CompletableFuture.completedFuture(adminRejected(playerId, skillId, "unknown_skill"));
        var entry = entries.get(playerId);
        if (entry != null) {
            if (entry.unloading || !entry.scope.equals(scope) || entry.progress == null || entry.state == State.LOADING || entry.state == State.FAILED) return CompletableFuture.completedFuture(adminRejected(playerId, skillId, "profile_not_ready"));
            return CompletableFuture.completedFuture(applyAdmin(entry, skillId, totalXp, reason));
        }
        return offlineAdmin(playerId, skillId, totalXp, scope, reason, false);
    }

    public CompletionStage<AdminResult> adminAdjust(UUID playerId, com.bigbangcraft.bigbangskills.api.SkillId skillId, BigDecimal delta, ProgressionScope scope, String reason) {
        if (!accepting || !validAdminAmount(delta)) return CompletableFuture.completedFuture(adminRejected(playerId, skillId, "invalid_xp"));
        var entry = entries.get(playerId);
        if (entry != null) {
            if (entry.progress == null) return CompletableFuture.completedFuture(adminRejected(playerId, skillId, "profile_not_ready"));
            var current = entry.progress.get(skillId);
            return adminSet(playerId, skillId, (current == null ? BigDecimal.ZERO : current.totalXp()).add(delta), scope, reason);
        }
        return offlineAdmin(playerId, skillId, delta, scope, reason, true);
    }

    private CompletionStage<AdminResult> offlineAdmin(UUID playerId, com.bigbangcraft.bigbangskills.api.SkillId skillId,
            BigDecimal value, ProgressionScope scope, String reason, boolean relative) {
        if (recovery != null && !initialized) return CompletableFuture.completedFuture(adminRejected(playerId, skillId, "recovery_pending"));
        if (SkillRelationships.isChild(skillId)) return CompletableFuture.completedFuture(adminRejected(playerId, skillId, "derived_skill"));
        var definition = registry.get(skillId).orElse(null);
        if (definition == null) return CompletableFuture.completedFuture(adminRejected(playerId, skillId, "unknown_skill"));
        return repository.load(playerId, skillId, scope).thenComposeAsync(row -> {
            // Login during the read owns the cache. Never apply a stale offline value to it.
            if (!accepting || entries.containsKey(playerId)) return CompletableFuture.completedFuture(adminRejected(playerId, skillId, "profile_changed"));
            var oldXp = row.map(ProgressRow::totalXp).orElse(BigDecimal.ZERO);
            var totalXp = relative ? oldXp.add(value) : value;
            if (!validAdminAmount(totalXp) || totalXp.signum() < 0) return CompletableFuture.completedFuture(adminRejected(playerId, skillId, "invalid_xp"));
            var oldLevel = definition.curve().levelAt(oldXp, definition.maxLevel());
            var newLevel = definition.curve().levelAt(totalXp, definition.maxLevel());
            var delta = totalXp.subtract(oldXp);
            if (delta.signum() == 0) return CompletableFuture.completedFuture(new AdminResult(true, playerId, skillId, oldXp, totalXp, oldLevel, newLevel, "unchanged"));
            return repository.applyAdminDelta(UUID.randomUUID(), playerId, skillId, scope, delta, reason,
                    row.map(ProgressRow::revision).orElse(0L)).thenApply(saved -> {
                if (saved) {
                    leaderboardCache.remove(skillId + "|" + scope);
                    rankingCache = null;
                }
                return saved ? new AdminResult(true, playerId, skillId, oldXp, totalXp, oldLevel, newLevel, "accepted")
                        : new AdminResult(false, playerId, skillId, oldXp, oldXp, oldLevel, oldLevel, "persistence_rejected");
            });
        }, mainExecutor);
    }

    /** Main thread. Share a refresh among all readers and copy only unflushed balances for the worker. */
    public CompletionStage<Rankings> rankings(ProgressionScope scope, PilotAccess access) {
        if (rankingsDisabled) return CompletableFuture.failedFuture(new IllegalStateException("Invalid exclusions"));
        if (!accepting || !initialized) return CompletableFuture.failedFuture(new IllegalStateException("Profiles unavailable"));
        var now = clock.instant();
        var cache = rankingCache;
        if (cache != null && cache.scope().equals(scope) && cache.access().equals(access)
                && !cache.result().isCompletedExceptionally()
                && (!cache.result().isDone() || now.isBefore(cache.started().plusSeconds(30)))) return cache.result();
        var started = SkillMetrics.start();
        var pending = new java.util.HashMap<UUID, Map<SkillId, BigDecimal>>();
        for (var entry : entries.values()) {
            if (!entry.scope.equals(scope) || entry.progress == null || entry.saves.isEmpty() || entry.state == State.FAILED) continue;
            var balances = new java.util.HashMap<SkillId, BigDecimal>();
            for (var save : entry.saves) balances.put(save.skillId(), entry.progress.get(save.skillId()).totalXp());
            pending.put(entry.playerId, Map.copyOf(balances));
        }
        var snapshot = Map.copyOf(pending);
        SkillMetrics.RANK_COPY.finish(started);
        var result = Rankings.load(repository, scope, registry, access, now, snapshot, rankingExclusions).toCompletableFuture();
        if (started != 0) result.whenComplete((ignored, failure) -> SkillMetrics.RANK_RESPONSE.finish(started));
        rankingCache = new RankingCache(scope, access, now, result);
        return result;
    }

    public CompletionStage<List<LeaderboardRow>> leaderboard(com.bigbangcraft.bigbangskills.api.SkillId skillId, ProgressionScope scope, int limit) {
        if (limit < 1) return CompletableFuture.completedFuture(List.of());
        var key = skillId + "|" + scope;
        var cached = leaderboardCache.get(key);
        if (cached != null && Duration.between(cached.refreshedAt(), clock.instant()).compareTo(Duration.ofSeconds(30)) < 0) return CompletableFuture.completedFuture(cached.rows().stream().limit(Math.min(limit, 100)).toList());
        return repository.leaderboard(skillId, scope, 100).thenApply(rows -> { leaderboardCache.put(key, new LeaderboardCache(List.copyOf(rows), clock.instant())); return rows.stream().limit(Math.min(limit, 100)).toList(); });
    }

    private static boolean validAdminAmount(BigDecimal value) {
        return value != null && value.scale() >= -15 && value.scale() <= 4
                && value.precision() - value.scale() <= 16;
    }

    private AdminResult applyAdmin(Entry entry, com.bigbangcraft.bigbangskills.api.SkillId skillId, BigDecimal totalXp, String reason) {
        var definition = registry.get(skillId).orElseThrow();
        var current = entry.progress.get(skillId);
        var oldXp = current == null ? BigDecimal.ZERO : current.totalXp();
        var oldLevel = current == null ? definition.curve().initialLevel() : current.level();
        var newLevel = definition.curve().levelAt(totalXp, definition.maxLevel());
        if (oldXp.compareTo(totalXp) == 0) return new AdminResult(true, entry.playerId, skillId, oldXp, totalXp, oldLevel, newLevel, "unchanged");
        if (entry.saves.size() >= config.maxPendingSaveEventsPerPlayer()) return adminRejected(entry.playerId, skillId, "persistence_queue_full");
        var event = new PendingSave(UUID.randomUUID(), entry.playerId, skillId, entry.scope, totalXp.subtract(oldXp), XpSource.ADMIN, reason);
        if (recovery != null && !recovery.append(List.of(event))) return adminRejected(entry.playerId, skillId, "recovery_unavailable");
        entry.progress.put(new SkillProgress(skillId, totalXp, newLevel, current == null ? 1 : current.revision() + 1));
        entry.progress.refreshDerived();
        entry.saves.addLast(event);
        leaderboardCache.remove(skillId + "|" + entry.scope);
        rankingCache = null;
        entry.state = State.DIRTY;
        return new AdminResult(true, entry.playerId, skillId, oldXp, totalXp, oldLevel, newLevel, "accepted");
    }

    private static AdminResult adminRejected(UUID playerId, com.bigbangcraft.bigbangskills.api.SkillId skillId, String reason) { return new AdminResult(false, playerId, skillId, BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, reason); }

    public void flush() {
        if (!accepting) return;
        var now = clock.instant();
        entries.values().forEach(entry -> { if (!entry.saves.isEmpty() && !entry.flushInFlight && !now.isBefore(entry.retryAt)) startFlush(entry); });
    }

    private void startFlush(Entry entry) {
        if (entry.flushInFlight || entry.saves.isEmpty()) return;
        entry.flushInFlight = true;
        entry.state = State.SAVING;
        var batch = List.copyOf(entry.saves);
        var started = System.nanoTime();
        CompletionStage<Void> chain = CompletableFuture.completedFuture(null);
        for (var event : batch) chain = chain.thenCompose(ignored -> persistUnlessExpired(event));
        entry.writing = chain;
        entry.writingCount = batch.size();
        chain.whenComplete((ignored, failure) -> postWhileRunning(() -> finishFlush(entry, batch, started, failure)));
    }

    private void finishFlush(Entry entry, List<PendingSave> batch, long started, Throwable failure) {
        var unloading = entry.unloading;
        entry.flushInFlight = false;
        entry.writing = null;
        entry.writingCount = 0;
        lastDatabaseLatencyMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        if (failure != null) {
            saveFailures.incrementAndGet();
            databaseHealthy = false;
            entry.state = State.FAILED;
            entry.retryAt = clock.instant().plus(nextBackoff(entry.retryAttempt++));
            lastFailedFlush = message(failure);
            log.accept("BigBangSkills flush failed for " + entry.playerId + ": " + message(failure) + "; pending events kept=" + entry.saves.size());
            // A retry belongs to this failed queue only. Rounding down could miss retryAt entirely.
            var retry = entry.retryAt;
            var delay = Math.max(1L, Duration.between(clock.instant(), retry).toMillis() + 1L);
            scheduler.schedule(() -> postWhileRunning(() -> {
                if (entries.get(entry.playerId) == entry && entry.retryAt.equals(retry)
                        && !entry.flushInFlight && !clock.instant().isBefore(retry)) startFlush(entry);
            }), delay, TimeUnit.MILLISECONDS);
            return;
        }
        var ids = batch.stream().map(PendingSave::eventId).collect(java.util.stream.Collectors.toSet());
        entry.saves.removeIf(event -> ids.contains(event.eventId()));
        batch.stream().map(PendingSave::skillId).distinct()
                .forEach(skill -> leaderboardCache.remove(skill + "|" + entry.scope));
        if (recovery != null) {
            var ack = SkillMetrics.start();
            recovery.acknowledge(batch);
            SkillMetrics.ACK.finish(ack);
        }
        SkillMetrics.FLUSH.finish(started);
        saves.addAndGet(batch.size());
        entry.retryAttempt = 0;
        entry.retryAt = Instant.MIN;
        databaseHealthy = true;
        lastSuccessfulFlush = clock.instant();
        lastFailedFlush = "none";
        while (!entry.preload.isEmpty()) {
            var pending = entry.preload.removeFirst();
            var result = processAction(entry, pending);
            if ("persistence_queue_full".equals(result.reason())) { entry.preload.addFirst(pending); break; }
        }
        entry.state = entry.saves.isEmpty() ? (unloading ? State.UNLOADING : State.READY) : State.DIRTY;
        if (unloading) {
            if (entry.saves.isEmpty()) finishUnload(entry);
            else startFlush(entry);
        }
    }

    public CompletionStage<Void> unload(UUID playerId) {
        if (stop != null) return stop;
        var entry = entries.get(playerId);
        if (entry == null) return CompletableFuture.completedFuture(null);
        entry.reloadRequested = false;
        entry.unloading = true;
        entry.state = State.UNLOADING;
        if (entry.saves.isEmpty()) finishUnload(entry);
        else if (!entry.flushInFlight && !clock.instant().isBefore(entry.retryAt)) startFlush(entry);
        return entry.unload;
    }

    private void finishUnload(Entry entry) {
        if (entry.flushInFlight || entry.loadStarted || entry.progress == null || !entry.saves.isEmpty()) return;
        if (entries.remove(entry.playerId, entry)) {
            if (entry.reloadRequested) load(entry.playerId, entry.scope);
            entry.unload.complete(null);
        }
    }

    private CompletionStage<Void> persistUnlessExpired(PendingSave event) {
        if (drainExpired) return CompletableFuture.failedFuture(new IllegalStateException("XP drain expired"));
        return event.persist(repository);
    }

    /** Freeze on the game thread. No further server tick is required, even to finish an in-flight batch. */
    public CompletionStage<Void> shutdown() {
        if (stop != null) return stop;
        stop = new CompletableFuture<>();
        accepting = false;
        if (periodicFlush != null) periodicFlush.cancel(false);
        int unvalidated = entries.values().stream().mapToInt(entry -> entry.preload.size()).sum();
        if (unvalidated > 0) log.accept("BigBangSkills stopping, unvalidated actions without XP=" + unvalidated);
        var events = entries.values().stream().flatMap(entry -> entry.saves.stream()).toList();
        if (recovery != null) {
            try {
                recovery.close();
            } catch (RuntimeException failure) {
                log.accept("BigBangSkills XP journal sync failed, pending events=" + events.size() + ": " + message(failure));
            }
        }
        var pending = new java.util.ArrayList<CompletableFuture<Void>>();
        var waiters = entries.values().stream().map(entry -> entry.unload).toList();
        for (var entry : entries.values()) {
            // The existing chain already owns this prefix, including SQL commits awaiting an ACK.
            CompletionStage<Void> chain = entry.writing == null ? CompletableFuture.completedFuture(null) : entry.writing;
            int skip = entry.writingCount;
            for (var event : entry.saves) {
                if (skip-- > 0) continue;
                chain = chain.thenCompose(ignored -> persistUnlessExpired(event));
            }
            pending.add(chain.toCompletableFuture());
        }
        CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new))
                .orTimeout(config.shutdownFlushTimeoutSeconds(), TimeUnit.SECONDS)
                .whenComplete((ignored, failure) -> drainExpired = true)
                .whenCompleteAsync((ignored, failure) -> {
                    try {
                        if (failure == null) {
                            if (recovery != null) recovery.acknowledge(events);
                            saves.addAndGet(events.size());
                            entries.clear();
                        } else {
                            log.accept("BigBangSkills shutdown flush failed, pending events=" + events.size() + ": " + message(failure));
                        }
                    } finally {
                        try { repository.close(); }
                        finally { scheduler.shutdownNow(); }
                    }
                }).whenComplete((ignored, failure) -> {
                    for (var waiter : waiters) {
                        if (failure == null) waiter.complete(null);
                        else waiter.completeExceptionally(failure);
                    }
                    if (failure == null) stop.complete(null);
                    else stop.completeExceptionally(failure);
                });
        return stop;
    }

    public PersistenceStatus status() {
        var counts = entries.values().stream().collect(java.util.stream.Collectors.groupingBy(entry -> entry.state, java.util.stream.Collectors.counting()));
        var pending = entries.values().stream().mapToInt(entry -> entry.saves.size()).sum();
        return new PersistenceStatus(databaseHealthy, accepting, databaseDriver, entries.size(), count(counts, State.LOADING), (int) entries.values().stream().filter(entry -> entry.state == State.DIRTY || !entry.saves.isEmpty()).count(), count(counts, State.SAVING), count(counts, State.FAILED), pending, loads.get(), loadFailures.get(), saves.get(), saveFailures.get(), lastDatabaseLatencyMillis, lastSuccessfulFlush, lastFailedFlush);
    }

    private Duration nextBackoff(int attempt) { return config.retryBackoff().get(Math.min(attempt, config.retryBackoff().size() - 1)); }
    private static int count(Map<State, Long> counts, State state) { return counts.getOrDefault(state, 0L).intValue(); }
    private static GameplayService.Outcome rejected(String reason) { return new GameplayService.Outcome(false, null, BigDecimal.ZERO, reason, null, null, 0, 0, com.bigbangcraft.bigbangskills.common.skill.BlockBreakEffect.none()); }
    private static String message(Throwable failure) { var cause = failure; while (cause.getCause() != null && (cause instanceof java.util.concurrent.CompletionException || cause instanceof java.util.concurrent.ExecutionException)) cause = cause.getCause(); return cause.getClass().getSimpleName() + ": " + String.valueOf(cause.getMessage()); }
    @Override public void close() { shutdown(); }
}
