package me.purpurcof.identica.addon.commandblocker.service;

import me.whereareiam.identica.event.EventListener;
import me.whereareiam.identica.event.base.IdenticEvent;
import me.whereareiam.identica.event.identity.IdentityDetachedEvent;
import me.whereareiam.identica.event.routing.completion.CompletionRoutingReachedEvent;
import me.whereareiam.identica.event.routing.intent.RoutingIntentClearedEvent;
import me.whereareiam.identica.event.routing.intent.RoutingIntentStartedEvent;
import me.whereareiam.identica.event.scenario.ScenarioRequiredEvent;
import me.whereareiam.identica.event.scenario.ScenarioResolvedEvent;
import me.whereareiam.identica.model.routing.RoutingIntent;
import me.whereareiam.identica.type.ScenarioResolution;
import me.whereareiam.identica.type.routing.reason.RoutingClearReason;
import me.whereareiam.identica.type.routing.reason.RoutingReason;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps a connection blocked until Identica has routed it to the server the player joined for.
 *
 * <p>{@link me.whereareiam.identica.pipeline.PendingScenarioService} drops the connection before
 * that transfer, so a failed transfer would otherwise unblock commands.</p>
 */
public class DefaultAuthenticationHoldService implements AuthenticationHoldService, EventListener {

    private enum Stage {
        /** A scenario is still running; nothing but leaving the proxy releases the connection. */
        AUTHENTICATING,
        /** The scenario completed; the completion routing that follows has not started yet. */
        RESOLVED,
        /** The completion routing to the post-login server is under way. */
        TRANSFERRING
    }

    private final Map<UUID, Stage> stages = new ConcurrentHashMap<>();

    @Override
    public boolean isHeld(UUID connectionUniqueId) {
        return connectionUniqueId != null && stages.containsKey(connectionUniqueId);
    }

    @IdenticEvent
    public void onScenarioRequired(ScenarioRequiredEvent event) {
        stages.put(event.getConnectionUniqueId(), Stage.AUTHENTICATING);
    }

    @IdenticEvent
    public void onScenarioResolved(ScenarioResolvedEvent event) {
        // a denied, failed, cancelled or expired scenario keeps the connection blocked until it leaves
        if (event.getReason() != ScenarioResolution.COMPLETED) return;

        UUID connectionUniqueId = event.getConnectionUniqueId();
        stages.computeIfPresent(connectionUniqueId,
                (id, stage) -> stage == Stage.AUTHENTICATING ? Stage.RESOLVED : stage);
    }

    @IdenticEvent
    public void onRoutingIntentStarted(RoutingIntentStartedEvent event) {
        markTransferring(event.getIntent());
    }

    @IdenticEvent
    public void onCompletionRoutingReached(CompletionRoutingReachedEvent event) {
        // the player made it to the server they play on: the login flow is really over
        stages.remove(event.getIntent().getConnectionUniqueId());
    }

    @IdenticEvent
    public void onRoutingIntentCleared(RoutingIntentClearedEvent event) {
        UUID connectionUniqueId = event.getConnectionUniqueId();
        Stage stage = stages.get(connectionUniqueId);
        if (stage == null) return;

        RoutingClearReason reason = event.getReason();
        if (reason == RoutingClearReason.DISCONNECT) {
            stages.remove(connectionUniqueId);
            return;
        }

        // A resolved scenario whose completion plan has no destination has nothing left to wait
        // for. A NO_TARGET while a scenario is still running, or after a transfer started, belongs
        // to step routing and must not free the connection.
        if (stage == Stage.RESOLVED && reason == RoutingClearReason.NO_TARGET) {
            stages.remove(connectionUniqueId);
            return;
        }

        // Normally CompletionRoutingReachedEvent releases first; this covers a completion plan
        // that is cleared as reached without that event reaching the listeners in between.
        RoutingIntent intent = event.getIntent();
        if (reason == RoutingClearReason.REACHED && intent != null
                && intent.getReason() == RoutingReason.COMPLETION) {
            stages.remove(connectionUniqueId);
        }
    }

    @IdenticEvent
    public void onIdentityDetached(IdentityDetachedEvent event) {
        stages.remove(event.getUniqueId());
    }

    private void markTransferring(RoutingIntent intent) {
        if (intent.getReason() != RoutingReason.COMPLETION) return;

        // computeIfPresent keeps a connection that already reached its destination released, since
        // the started and reached events may reach this listener in either order.
        stages.computeIfPresent(intent.getConnectionUniqueId(),
                (id, stage) -> Stage.TRANSFERRING);
    }
}
