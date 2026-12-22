package com.seqwawa.seq.session;

import com.seqwawa.seq.managers.GuildEventsService;
import com.seqwawa.seq.managers.GuildRaidProgressService;
import com.seqwawa.seq.managers.LeafQuestService;
import com.seqwawa.seq.managers.PartyFinderManager;
import com.seqwawa.seq.managers.PrincessRaidStatsManager;
import com.seqwawa.seq.managers.WarPlannerManager;
import com.seqwawa.seq.managers.WarTerritoryQueueManager;
import com.seqwawa.seq.network.ApiClient;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.network.LeafEventStream;
import com.seqwawa.seq.network.auth.MinecraftAuthService;
import com.seqwawa.seq.network.auth.NotSignedInException;
import com.seqwawa.seq.network.auth.RaidProfilesSession;
import com.seqwawa.seq.network.auth.SignIn;
import com.seqwawa.seq.network.auth.StoredAuthSession;
import com.seqwawa.seq.ui.unlock.UnlockOverlay;
import com.seqwawa.seq.ui.unlock.UnlockPopup;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class Session {

    private final SignIn signIn;
    private final MinecraftAuthService auth;
    private final Executor gameThread;
    private final BiConsumer<String, Runnable> steps;
    private final String resumeLeafAfter;
    private volatile boolean ended;
    private final Map<Class<?>, Object> owned = new HashMap<>();
    private final List<Runnable> endActions = new ArrayList<>();

    Session(SignIn signIn, MinecraftAuthService auth, Executor gameThread, BiConsumer<String, Runnable> steps,
            String resumeLeafAfter) {
        this.signIn = signIn;
        this.auth = auth;
        this.gameThread = gameThread;
        this.steps = steps;
        this.resumeLeafAfter = resumeLeafAfter;
    }

    public long id() {
        return signIn.id();
    }

    public StoredAuthSession signedIn() {
        return ended ? null : signIn.token();
    }

    public boolean hasToken() {
        StoredAuthSession token = signedIn();
        return token != null && token.hasToken();
    }

    public CompletableFuture<String> token(boolean forceRefresh) {
        return ended
                ? CompletableFuture.failedFuture(new NotSignedInException())
                : auth.ensureSessionToken(forceRefresh, id());
    }

    public boolean isEnded() {
        return ended;
    }

    public LeafQuestService leafQuests() {
        return own(LeafQuestService.class, "leafQuests", () -> LeafQuestService.forSession(this::token), LeafQuestService::reset);
    }

    public GuildRaidProgressService raidProgress() {
        return own(GuildRaidProgressService.class, "raidProgress", () -> GuildRaidProgressService.create(api()), GuildRaidProgressService::reset);
    }

    public GuildEventsService guildEvents() {
        return own(GuildEventsService.class, "guildEvents",
                () -> GuildEventsService.create(() -> api().getGuildEvents(hasToken() ? this::token : null), this::show),
                GuildEventsService::reset);
    }

    public PrincessRaidStatsManager princessStats() {
        return own(PrincessRaidStatsManager.class, "princessStats", () -> new PrincessRaidStatsManager(api()), PrincessRaidStatsManager::reset);
    }

    public RaidProfilesSession raidProfiles() {
        return own(RaidProfilesSession.class, "raidProfiles", RaidProfilesSession::create, RaidProfilesSession::clear);
    }

    public LeafEventStream leafEvents() {
        return own(LeafEventStream.class, "leafEvents", () -> new LeafEventStream(this::token, resumeLeafAfter, this::show, () -> {
            if (!ended) {
                leafQuests().markStale();
            }
        }), LeafEventStream::stop);
    }

    public UnlockOverlay popups() {
        return own(UnlockOverlay.class, "popups", UnlockOverlay::create, UnlockOverlay::clear);
    }

    public WarPlannerManager warPlanner() {
        return own(WarPlannerManager.class, "warPlanner", () -> new WarPlannerManager(api(), ConnectionManager.warState(), this::hasToken), WarPlannerManager::reset);
    }

    public PartyFinderManager partyFinder() {
        return own(PartyFinderManager.class, "partyFinder", () -> new PartyFinderManager(api()), PartyFinderManager::reset);
    }

    public WarTerritoryQueueManager warQueue() {
        return own(WarTerritoryQueueManager.class, "warQueue",
                () -> new WarTerritoryQueueManager(api(), ConnectionManager.warState(), this::warPlanner),
                WarTerritoryQueueManager::reset);
    }

    private ApiClient api() {
        return ApiClient.getInstance().forSession(this);
    }

    void show(UnlockPopup popup) {
        gameThread.execute(() -> {
            if (!ended) {
                popups().enqueue(popup);
            }
        });
    }

    synchronized String leafCursor() {
        return owned.get(LeafEventStream.class) instanceof LeafEventStream stream ? stream.cursor() : resumeLeafAfter;
    }

    synchronized void onEnd(Runnable action) {
        if (!ended) {
            endActions.add(action);
        }
    }

    public void whenEnded(String name, Runnable stop) {
        Runnable step = () -> steps.accept(name + " stopped", stop);
        synchronized (this) {
            if (!ended) {
                endActions.add(step);
                return;
            }
        }
        step.run();
    }

    void end() {
        List<Runnable> actions;
        synchronized (this) {
            if (ended) {
                return;
            }
            ended = true;
            actions = List.copyOf(endActions);
            endActions.clear();
        }
        actions.forEach(Runnable::run);
    }

    private synchronized <T> T own(Class<T> type, String name, Supplier<T> make, Consumer<T> stop) {
        T made = type.cast(owned.get(type));
        if (made == null) {
            T fresh = make.get();
            owned.put(type, fresh);
            onEnd(() -> steps.accept(name + " stopped", () -> stop.accept(fresh)));
            made = fresh;
        }
        return made;
    }
}
