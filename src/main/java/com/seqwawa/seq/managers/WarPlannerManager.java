package com.seqwawa.seq.managers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.seqwawa.seq.model.war.WarPlannerDrafts.TeamDraft;
import com.seqwawa.seq.model.war.WarPlannerDrafts.TeamMemberMoveDraft;
import com.seqwawa.seq.model.war.WarPlannerDrafts.SupportDraft;
import com.seqwawa.seq.model.war.WarPlannerDrafts.ZoneDraft;
import com.seqwawa.seq.model.war.WarPlannerDrafts.ZoneCategoryDraft;
import com.seqwawa.seq.model.war.WarPlannerDrafts.ZonePlacementDraft;
import com.seqwawa.seq.model.war.WarCompositionRole;
import com.seqwawa.seq.model.war.WarPlannerSnapshot;
import com.seqwawa.seq.model.war.WarPlannerSnapshot.RosterMember;
import com.seqwawa.seq.model.war.WarState;
import com.seqwawa.seq.network.ApiClient;
import com.seqwawa.seq.network.ApiClient.ApiException;
import com.seqwawa.seq.network.WynncraftServerPolicy;
import com.seqwawa.seq.network.auth.NotSignedInException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public final class WarPlannerManager {
    public enum State {
        UNKNOWN,
        LOADING,
        READY,
        FORBIDDEN,
        OFFLINE
    }

    public interface Gateway {
        CompletableFuture<WarPlannerSnapshot> snapshot();

        CompletableFuture<WarPlannerSnapshot> setAvailability(int durationMinutes);

        CompletableFuture<WarPlannerSnapshot> clearAvailability();

        CompletableFuture<WarPlannerSnapshot> updateCompositionRoles(List<WarCompositionRole> roles);

        CompletableFuture<WarPlannerSnapshot> pingPlayer(String playerUuid);

        CompletableFuture<WarPlannerSnapshot> createTeam(TeamDraft draft);

        CompletableFuture<WarPlannerSnapshot> updateTeam(long id, TeamDraft draft);

        CompletableFuture<WarPlannerSnapshot> deleteTeam(long id, long version);

        CompletableFuture<WarPlannerSnapshot> moveTeamMember(String playerUuid, TeamMemberMoveDraft draft);

        CompletableFuture<WarPlannerSnapshot> joinTeam(long id);

        CompletableFuture<WarPlannerSnapshot> leaveTeam();

        CompletableFuture<WarPlannerSnapshot> updateSupport(SupportDraft draft);

        CompletableFuture<WarPlannerSnapshot> createZone(ZoneDraft draft);

        CompletableFuture<WarPlannerSnapshot> updateZone(long id, ZoneDraft draft);

        CompletableFuture<WarPlannerSnapshot> deleteZone(long id, long version);

        CompletableFuture<WarPlannerSnapshot> moveZone(long id, ZonePlacementDraft draft);

        CompletableFuture<WarPlannerSnapshot> createZoneCategory(ZoneCategoryDraft draft);

        CompletableFuture<WarPlannerSnapshot> updateZoneCategory(long id, ZoneCategoryDraft draft);

        CompletableFuture<WarPlannerSnapshot> deleteZoneCategory(long id, long version);

    }

    public record ActionResult(boolean success, String code, String message) {
        public ActionResult(boolean success, String message) {
            this(success, null, message);
        }
    }

    record ApiErrorDetails(String code, String message) {}

    private static final String NEEDS_CONNECTION = "War features need a connection to Sequoia. Run /seq connect.";
    private static final Set<String> REFUSALS = Set.of("not_in_guild", "party_finder_banned");

    private final Gateway gateway;
    private final LiveWarState war;
    private final BooleanSupplier signedIn;

    private volatile State request = State.READY;
    private volatile WarPlannerSnapshot snapshot;
    private volatile String lastError;
    private volatile boolean mutating;

    private CompletableFuture<?> inFlight;
    private long generation;

    public WarPlannerManager(ApiClient api, LiveWarState war, BooleanSupplier signedIn) {
        this(new ApiGateway(api), war, signedIn);
    }

    public WarPlannerManager(Gateway gateway, LiveWarState war, BooleanSupplier signedIn) {
        this.gateway = Objects.requireNonNull(gateway, "gateway");
        this.war = Objects.requireNonNull(war, "war");
        this.signedIn = Objects.requireNonNull(signedIn, "signedIn");
    }

    public State state() {
        return switch (war.standing()) {
            case WAITING -> State.UNKNOWN;
            case CURRENT -> request;
            case OUTDATED -> State.OFFLINE;
            case DENIED -> isRefused() ? State.FORBIDDEN : State.OFFLINE;
        };
    }

    public WarPlannerSnapshot snapshot() {
        return isAuthorized() ? snapshot : null;
    }

    public String lastError() {
        return lastError;
    }

    public boolean isMutating() {
        return mutating;
    }

    public synchronized boolean isRequestInFlight() {
        return inFlight != null;
    }

    public boolean isAuthorized() {
        return war.lastKnown() != null;
    }

    public boolean isRefused() {
        WarState.Denied denied = war.denied();
        return denied != null && REFUSALS.contains(denied.code());
    }

    public String closedBecause() {
        WarState.Denied denied = war.denied();
        return denied != null ? denied.message() : isAuthorized() ? null : NEEDS_CONNECTION;
    }

    public boolean canManage() {
        WarPlannerSnapshot current = snapshot();
        return current != null && current.self() != null && current.self().canManage();
    }

    public Instant serverNow() {
        return war.serverNow();
    }

    public Duration ownAvailabilityRemaining() {
        WarState known = war.lastKnown();
        return known == null ? Duration.ZERO : remainingUntil(known.access().availableUntil(), serverNow());
    }

    public static Duration remainingUntil(Instant until, Instant now) {
        if (until == null || now == null || !until.isAfter(now)) {
            return Duration.ZERO;
        }
        return Duration.between(now, until);
    }

    public void tick() {
        tick(WynncraftServerPolicy.isCurrentServerAllowed(), signedIn.getAsBoolean());
    }

    public synchronized void tick(boolean contextAllowed, boolean hasToken) {
        if (!contextAllowed || !hasToken || war.standing() == LiveWarState.Standing.DENIED) {
            reset();
        }
    }

    public synchronized CompletableFuture<ActionResult> refreshNow() {
        if (!signedIn.getAsBoolean()) {
            return CompletableFuture.completedFuture(new ActionResult(false, new NotSignedInException().getMessage()));
        }
        if (inFlight != null) {
            return CompletableFuture.completedFuture(new ActionResult(false, "A war planner request is already running."));
        }
        return refresh();
    }

    public CompletableFuture<ActionResult> setAvailability(int durationMinutes) {
        if (durationMinutes < 1 || durationMinutes > 1440) {
            return CompletableFuture.completedFuture(
                    new ActionResult(false, "Availability must be between 1 and 1440 minutes."));
        }
        return mutate(() -> gateway.setAvailability(durationMinutes), "Availability updated.");
    }

    public CompletableFuture<ActionResult> clearAvailability() {
        return mutate(gateway::clearAvailability, "Availability cleared.");
    }

    public CompletableFuture<ActionResult> updateCompositionRoles(List<WarCompositionRole> roles) {
        if (roles == null || roles.stream().anyMatch(Objects::isNull)) {
            return CompletableFuture.completedFuture(new ActionResult(false, "Choose valid war capabilities."));
        }
        return mutate(() -> gateway.updateCompositionRoles(roles), "War capabilities updated.");
    }

    public CompletableFuture<ActionResult> pingPlayer(String playerUuid) {
        if (!canManage()) {
            return managementDenied();
        }
        if (playerUuid == null || playerUuid.isBlank()) {
            return CompletableFuture.completedFuture(new ActionResult(false, "Choose a player to ping."));
        }
        return mutate(() -> gateway.pingPlayer(playerUuid), "Ping sent in war chat.");
    }

    public CompletableFuture<ActionResult> saveTeam(Long id, TeamDraft draft) {
        if (!canManage()) {
            return managementDenied();
        }
        return mutate(
                () -> id == null ? gateway.createTeam(draft) : gateway.updateTeam(id, draft),
                id == null ? "War team created." : "War team updated.");
    }

    public CompletableFuture<ActionResult> saveSupport(SupportDraft draft) {
        if (!canManage()) {
            return managementDenied();
        }
        return mutate(() -> gateway.updateSupport(draft), "Support board updated.");
    }

    public CompletableFuture<ActionResult> deleteTeam(long id, Long version) {
        if (!canManage()) {
            return managementDenied();
        }
        if (version == null || version <= 0) {
            return CompletableFuture.completedFuture(
                    new ActionResult(false, "invalid_version", "Reload the team before deleting it."));
        }
        return mutate(() -> gateway.deleteTeam(id, version), "War team deleted.");
    }

    public CompletableFuture<ActionResult> moveTeamMember(String playerUuid, TeamMemberMoveDraft draft) {
        if (!canManage()) {
            return managementDenied();
        }
        if (playerUuid == null || playerUuid.isBlank() || draft == null) {
            return CompletableFuture.completedFuture(
                    new ActionResult(false, "invalid_team_move", "Choose a player and destination team."));
        }
        return mutate(() -> gateway.moveTeamMember(playerUuid, draft), "War team assignment updated.");
    }

    public CompletableFuture<ActionResult> joinTeam(long id) {
        RosterMember caller = snapshot == null ? null : snapshot.caller();
        boolean switching = caller != null && caller.teamId() != null && caller.teamId() != id;
        return mutate(() -> gateway.joinTeam(id), switching ? "Switched war teams." : "Joined war team.");
    }

    public CompletableFuture<ActionResult> leaveTeam() {
        return mutate(gateway::leaveTeam, "Left war team.");
    }

    public CompletableFuture<ActionResult> saveZone(Long id, ZoneDraft draft) {
        if (!canManage()) {
            return managementDenied();
        }
        return mutate(
                () -> id == null ? gateway.createZone(draft) : gateway.updateZone(id, draft),
                id == null ? "Territory zone created." : "Territory zone updated.");
    }

    public CompletableFuture<ActionResult> deleteZone(long id, Long version) {
        if (!canManage()) {
            return managementDenied();
        }
        if (version == null || version <= 0) {
            return CompletableFuture.completedFuture(
                    new ActionResult(false, "invalid_version", "Reload the zone before deleting it."));
        }
        return mutate(() -> gateway.deleteZone(id, version), "Territory zone deleted.");
    }

    public CompletableFuture<ActionResult> moveZone(long id, ZonePlacementDraft draft) {
        if (!canManage()) return managementDenied();
        return mutate(() -> gateway.moveZone(id, draft), "Territory zone moved.");
    }

    public CompletableFuture<ActionResult> saveZoneCategory(Long id, ZoneCategoryDraft draft) {
        if (!canManage()) return managementDenied();
        return mutate(
                () -> id == null ? gateway.createZoneCategory(draft) : gateway.updateZoneCategory(id, draft),
                id == null ? "Zone category created." : "Zone category renamed.");
    }

    public CompletableFuture<ActionResult> deleteZoneCategory(long id, Long version) {
        if (!canManage()) return managementDenied();
        if (version == null || version <= 0) {
            return CompletableFuture.completedFuture(
                    new ActionResult(false, "invalid_version", "Reload the category before deleting it."));
        }
        return mutate(() -> gateway.deleteZoneCategory(id, version), "Zone category deleted.");
    }

    private static CompletableFuture<ActionResult> managementDenied() {
        return CompletableFuture.completedFuture(
                new ActionResult(
                        false,
                        "war_manager_required",
                        "You do not have permission to use manager-only War Planner actions."));
    }

    public synchronized void reset() {
        if (snapshot == null && inFlight == null && lastError == null && request == State.READY) {
            return;
        }
        generation++;
        if (inFlight != null) {
            inFlight.cancel(true);
        }
        inFlight = null;
        snapshot = null;
        request = State.READY;
        lastError = null;
        mutating = false;
    }

    private CompletableFuture<ActionResult> refresh() {
        if (snapshot == null) {
            request = State.LOADING;
        }
        lastError = null;
        return start(gateway.snapshot(), false, "War planner refreshed.");
    }

    private CompletableFuture<ActionResult> start(
            CompletableFuture<WarPlannerSnapshot> started, boolean mutation, String successMessage) {
        long requestGeneration = generation;
        CompletableFuture<ActionResult> result = new CompletableFuture<>();
        inFlight = started;
        started.whenComplete((received, error) ->
                completeRequest(requestGeneration, received, error, mutation, successMessage, result));
        return result;
    }

    private synchronized CompletableFuture<ActionResult> mutate(
            Supplier<CompletableFuture<WarPlannerSnapshot>> operation, String successMessage) {
        if (!isAuthorized()) {
            return CompletableFuture.completedFuture(new ActionResult(false, closedBecause()));
        }
        if (inFlight != null) {
            return CompletableFuture.completedFuture(new ActionResult(false, "Another war planner request is still running."));
        }
        final CompletableFuture<WarPlannerSnapshot> started;
        try {
            started = operation.get();
        } catch (RuntimeException exception) {
            return CompletableFuture.completedFuture(new ActionResult(false, exception.getMessage()));
        }
        mutating = true;
        lastError = null;
        return start(started, true, successMessage);
    }

    private synchronized void completeRequest(
            long requestGeneration,
            WarPlannerSnapshot received,
            Throwable error,
            boolean mutation,
            String successMessage,
            CompletableFuture<ActionResult> result) {
        if (requestGeneration != generation) {
            result.complete(new ActionResult(false, "The active Minecraft account changed."));
            return;
        }
        inFlight = null;
        mutating = false;

        Throwable cause = unwrap(error);
        if (cause == null && received != null && received.isSupported()) {
            snapshot = received;
            request = State.READY;
            lastError = null;
            result.complete(new ActionResult(true, successMessage));
            return;
        }

        boolean incompatibleSchema = cause == null && received != null && !received.isSupported();
        if (cause == null) {
            cause = received == null
                    ? new IllegalStateException("The backend returned an empty war planner response.")
                    : new IllegalStateException("Unsupported war planner schema " + received.schemaVersion() + ".");
        }
        int status = cause instanceof ApiException apiException ? apiException.getStatusCode() : 0;
        ApiErrorDetails apiError = apiError(cause);
        String code = apiError.code();
        String message = apiError.message();
        lastError = message;
        if (incompatibleSchema) {
            snapshot = null;
        }

        boolean managerRequired = mutation
                && snapshot != null
                && "war_manager_required".equals(code);
        boolean guildAuthorizationUnverifiable = "guild_roster_unavailable".equals(code);
        boolean clearsSensitiveData = status == 401
                || (status == 403 && !managerRequired)
                || status == 426
                || "not_in_guild".equals(code)
                || isAuthenticationError(code);
        boolean recoverableMutationError = mutation
                && snapshot != null
                && (status == 400 || status == 404 || status == 409 || status == 422 || status == 429);

        if (managerRequired) {
            snapshot = snapshot.withCanManage(false);
            request = State.READY;
        } else if (guildAuthorizationUnverifiable) {
            snapshot = null;
            request = State.OFFLINE;
        } else if (clearsSensitiveData) {
            snapshot = null;
            request = State.FORBIDDEN;
        } else {
            request = recoverableMutationError ? State.READY : State.OFFLINE;
        }
        result.complete(new ActionResult(false, code, message));
    }

    static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current != null
                && (current instanceof java.util.concurrent.CompletionException
                        || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    static ApiErrorDetails apiError(Throwable throwable) {
        if (throwable instanceof ApiException apiException) {
            String code = null;
            String message = null;
            try {
                JsonObject body = JsonParser.parseString(apiException.getResponseBody()).getAsJsonObject();
                if (body.has("code") && !body.get("code").isJsonNull()) {
                    code = body.get("code").getAsString();
                } else if (body.has("error") && !body.get("error").isJsonNull()) {
                    code = body.get("error").getAsString();
                }
                if (body.has("message") && !body.get("message").isJsonNull()) {
                    message = body.get("message").getAsString();
                }
            } catch (RuntimeException ignored) {
            }
            if (message == null || message.isBlank()) {
                message = code == null || code.isBlank()
                        ? switch (apiException.getStatusCode()) {
                            case 400 -> "The war planner request was invalid.";
                            case 401 -> "Connect your Minecraft account to use the war planner.";
                            case 403 -> "The war planner is available to Sequoia members only.";
                            case 404 -> "That war planner item no longer exists.";
                            case 409 -> "The planner changed on the server. Refresh and try again.";
                            case 422 -> "The team or zone contains invalid data.";
                            case 426 -> "Update the Sequoia mod to use the war planner.";
                            case 429 -> "Too many requests. Please wait before trying again.";
                            default -> "War planner request failed (HTTP " + apiException.getStatusCode() + ").";
                        }
                        : code.replace('_', ' ');
            }
            return new ApiErrorDetails(code, message);
        }
        String message = throwable == null ? null : throwable.getMessage();
        return new ApiErrorDetails(
                null,
                message == null || message.isBlank() ? "Could not reach the war planner." : message);
    }

    static boolean isAuthenticationError(String code) {
        if (code == null) return false;
        return code.equals("unauthorized")
                || code.equals("authentication_required")
                || code.equals("token_invalid")
                || code.equals("token_expired")
                || code.equals("invalid_token");
    }

    private record ApiGateway(ApiClient api) implements Gateway {
        @Override
        public CompletableFuture<WarPlannerSnapshot> snapshot() {
            return api.getWarPlannerSnapshot();
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> setAvailability(int durationMinutes) {
            return api.setWarPlannerAvailability(durationMinutes);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> clearAvailability() {
            return api.clearWarPlannerAvailability();
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> updateCompositionRoles(List<WarCompositionRole> roles) {
            return api.updateWarPlannerCompositionRoles(roles);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> pingPlayer(String playerUuid) {
            return api.pingWarPlannerPlayer(playerUuid);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> createTeam(TeamDraft draft) {
            return api.createWarPlannerTeam(draft);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> updateTeam(long id, TeamDraft draft) {
            return api.updateWarPlannerTeam(id, draft);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> deleteTeam(long id, long version) {
            return api.deleteWarPlannerTeam(id, version);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> moveTeamMember(
                String playerUuid, TeamMemberMoveDraft draft) {
            return api.moveWarPlannerTeamMember(playerUuid, draft);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> joinTeam(long id) {
            return api.joinWarPlannerTeam(id);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> leaveTeam() {
            return api.leaveWarPlannerTeam();
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> updateSupport(SupportDraft draft) {
            return api.updateWarPlannerSupport(draft);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> createZone(ZoneDraft draft) {
            return api.createWarPlannerZone(draft);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> updateZone(long id, ZoneDraft draft) {
            return api.updateWarPlannerZone(id, draft);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> deleteZone(long id, long version) {
            return api.deleteWarPlannerZone(id, version);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> moveZone(long id, ZonePlacementDraft draft) {
            return api.moveWarPlannerZone(id, draft);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> createZoneCategory(ZoneCategoryDraft draft) {
            return api.createWarPlannerZoneCategory(draft);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> updateZoneCategory(long id, ZoneCategoryDraft draft) {
            return api.updateWarPlannerZoneCategory(id, draft);
        }

        @Override
        public CompletableFuture<WarPlannerSnapshot> deleteZoneCategory(long id, long version) {
            return api.deleteWarPlannerZoneCategory(id, version);
        }

    }
}
