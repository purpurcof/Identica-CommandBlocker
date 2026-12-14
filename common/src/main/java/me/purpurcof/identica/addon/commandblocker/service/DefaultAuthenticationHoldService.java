package me.purpurcof.identica.addon.commandblocker.service;

import me.whereareiam.identica.event.EventListener;
import me.whereareiam.identica.event.base.IdenticEvent;
import me.whereareiam.identica.event.identity.IdentityDetachedEvent;
import me.whereareiam.identica.event.pipeline.attempt.PipelineAttemptFinishedEvent;
import me.whereareiam.identica.event.routing.completion.CompletionRoutingReachedEvent;
import me.whereareiam.identica.event.routing.intent.RoutingIntentClearedEvent;
import me.whereareiam.identica.event.routing.intent.RoutingIntentStartedEvent;
import me.whereareiam.identica.event.routing.intent.RoutingIntentUpdatedEvent;
import me.whereareiam.identica.event.scenario.ScenarioRequiredEvent;
import me.whereareiam.identica.event.scenario.ScenarioResolvedEvent;
import me.whereareiam.identica.model.pipeline.ScenarioTransitionItem;
import me.whereareiam.identica.model.routing.RoutingIntent;
import me.whereareiam.identica.pipeline.ScenarioContext;
import me.whereareiam.identica.type.ScenarioResolution;
import me.whereareiam.identica.type.pipeline.PipelineStatus;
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
        /** The post-login pipeline finished; its completion routing plan is about to be applied. */
        COMPLETION_ROUTING,
        /** The completed pipeline hands the connection to another scenario; routing must not release it. */
        TRANSITIONING,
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
    public void onPipelineAttemptFinished(PipelineAttemptFinishedEvent event) {
        // Only a complete pipeline is followed by a completion routing plan. A step NO_TARGET
        // before this point belongs to step routing and must not free the connection.
        if (event.getResult() == null || event.getResult().getStatus() != PipelineStatus.COMPLETE) return;

        ScenarioContext context = event.getContext();
        if (context == null || context.getConnectionUniqueId() == null) return;

        // A complete pipeline that starts another scenario is not the end of the login flow. Its
        // completion routing must not release the connection before the next scenario runs.
        Stage next = transitionsToAnotherPipeline(event)
                ? Stage.TRANSITIONING
                : Stage.COMPLETION_ROUTING;
        stages.computeIfPresent(context.getConnectionUniqueId(), (id, stage) -> next);
    }

    @IdenticEvent
    public void onRoutingIntentStarted(RoutingIntentStartedEvent event) {
        markTransferring(event.getIntent());
    }

    @IdenticEvent
    public void onRoutingIntentUpdated(RoutingIntentUpdatedEvent event) {
        markTransferring(event.getIntent());
    }

    @IdenticEvent
    public void onCompletionRoutingReached(CompletionRoutingReachedEvent event) {
        // the player made it to the server they play on: the login flow is really over
        stages.computeIfPresent(event.getIntent().getConnectionUniqueId(), (id, stage) ->
                releasesOnCompletionReached(stage) ? null : stage);
    }

    @IdenticEvent
    public void onRoutingIntentCleared(RoutingIntentClearedEvent event) {
        RoutingClearReason reason = event.getReason();
        RoutingIntent intent = event.getIntent();

        // computeIfPresent keeps the check and the removal together, so a scenario that arrives
        // between them cannot be released by this clear.
        stages.computeIfPresent(event.getConnectionUniqueId(), (id, stage) ->
                releases(stage, reason, intent) ? null : stage);
    }

    private boolean transitionsToAnotherPipeline(PipelineAttemptFinishedEvent event) {
        ScenarioTransitionItem transition = event.getContext().getTransition();
        return transition != null && transition.getTargetPipeline() != event.getPipelineType();
    }

    private boolean releasesOnCompletionReached(Stage stage) {
        return stage != Stage.AUTHENTICATING && stage != Stage.TRANSITIONING;
    }

    private boolean releases(Stage stage, RoutingClearReason reason, RoutingIntent intent) {
        if (reason == RoutingClearReason.DISCONNECT) return true;

        // A connection that is still authenticating, or that is about to run another scenario,
        // only leaves through a disconnect or identity detach.
        if (stage == Stage.AUTHENTICATING || stage == Stage.TRANSITIONING) return false;

        // A completion plan with no destination has nothing left to wait for. A NO_TARGET from a
        // step plan must not free a connection, even once its scenario has resolved.
        if (stage == Stage.COMPLETION_ROUTING && reason == RoutingClearReason.NO_TARGET) return true;

        // Normally CompletionRoutingReachedEvent releases first; this covers a completion plan
        // that is cleared as reached without that event reaching the listeners in between.
        return reason == RoutingClearReason.REACHED && intent != null
                && intent.getReason() == RoutingReason.COMPLETION;
    }

    @IdenticEvent
    public void onIdentityDetached(IdentityDetachedEvent event) {
        stages.remove(event.getUniqueId());
    }

    private void markTransferring(RoutingIntent intent) {
        if (intent.getReason() != RoutingReason.COMPLETION) return;

        // computeIfPresent keeps a connection that already reached its destination released, since
        // the started and reached events may reach this listener in either order.
        stages.computeIfPresent(intent.getConnectionUniqueId(), (id, stage) ->
                stage == Stage.TRANSITIONING ? stage : Stage.TRANSFERRING);
    }
}
