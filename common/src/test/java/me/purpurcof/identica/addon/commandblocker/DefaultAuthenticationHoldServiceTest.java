package me.purpurcof.identica.addon.commandblocker;

import me.purpurcof.identica.addon.commandblocker.service.DefaultAuthenticationHoldService;
import me.whereareiam.identica.event.identity.IdentityDetachedEvent;
import me.whereareiam.identica.event.pipeline.attempt.PipelineAttemptFinishedEvent;
import me.whereareiam.identica.event.routing.completion.CompletionRoutingReachedEvent;
import me.whereareiam.identica.event.routing.intent.RoutingIntentClearedEvent;
import me.whereareiam.identica.event.routing.intent.RoutingIntentStartedEvent;
import me.whereareiam.identica.event.routing.intent.RoutingIntentUpdatedEvent;
import me.whereareiam.identica.event.scenario.ScenarioRequiredEvent;
import me.whereareiam.identica.event.scenario.ScenarioResolvedEvent;
import me.whereareiam.identica.model.pipeline.PipelineResult;
import me.whereareiam.identica.model.routing.RoutingIntent;
import me.whereareiam.identica.pipeline.ScenarioContext;
import me.whereareiam.identica.type.ScenarioResolution;
import me.whereareiam.identica.type.pipeline.PipelineType;
import me.whereareiam.identica.type.routing.reason.RoutingClearReason;
import me.whereareiam.identica.type.routing.reason.RoutingReason;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Default Authentication Hold Service")
class DefaultAuthenticationHoldServiceTest {

    private final DefaultAuthenticationHoldService holdService = new DefaultAuthenticationHoldService();
    private final UUID connectionId = UUID.randomUUID();

    private void requireScenario() {
        ScenarioRequiredEvent event = mock(ScenarioRequiredEvent.class);
        when(event.getConnectionUniqueId()).thenReturn(connectionId);
        holdService.onScenarioRequired(event);
    }

    private void resolveScenario(ScenarioResolution resolution) {
        ScenarioResolvedEvent event = mock(ScenarioResolvedEvent.class);
        when(event.getConnectionUniqueId()).thenReturn(connectionId);
        when(event.getReason()).thenReturn(resolution);
        holdService.onScenarioResolved(event);
    }

    private RoutingIntent intent(RoutingReason reason) {
        RoutingIntent intent = mock(RoutingIntent.class);
        when(intent.getConnectionUniqueId()).thenReturn(connectionId);
        when(intent.getReason()).thenReturn(reason);
        return intent;
    }

    private void startRouting(RoutingIntent intent) {
        holdService.onRoutingIntentStarted(new RoutingIntentStartedEvent(intent));
    }

    private void updateRouting(RoutingIntent intent) {
        holdService.onRoutingIntentUpdated(new RoutingIntentUpdatedEvent(intent));
    }

    private void finishPipeline() {
        ScenarioContext context = mock(ScenarioContext.class);
        when(context.getConnectionUniqueId()).thenReturn(connectionId);
        holdService.onPipelineAttemptFinished(new PipelineAttemptFinishedEvent(
                context, PipelineType.AUTHENTICATION, PipelineResult.complete()));
    }

    private void clearRouting(RoutingClearReason reason) {
        clearRouting(reason, null);
    }

    private void clearRouting(RoutingClearReason reason, RoutingIntent intent) {
        holdService.onRoutingIntentCleared(new RoutingIntentClearedEvent(connectionId, intent, reason));
    }

    @DisplayName("Holds a connection from the moment a scenario is required")
    @Test
    void holdsWhenScenarioIsRequired() {
        assertFalse(holdService.isHeld(connectionId));

        requireScenario();

        assertTrue(holdService.isHeld(connectionId));
    }

    @DisplayName("Keeps holding after the scenario resolves until the player is routed")
    @Test
    void keepsHoldingWhenScenarioResolves() {
        requireScenario();

        resolveScenario(ScenarioResolution.COMPLETED);

        assertTrue(holdService.isHeld(connectionId));
    }

    @DisplayName("Keeps holding when the scenario did not complete")
    @Test
    void keepsHoldingWhenScenarioFails() {
        requireScenario();

        resolveScenario(ScenarioResolution.FAILED);

        assertTrue(holdService.isHeld(connectionId));
    }

    @DisplayName("Keeps holding when the post-login transfer is exhausted")
    @Test
    void keepsHoldingWhenRoutingIsExhausted() {
        requireScenario();
        resolveScenario(ScenarioResolution.COMPLETED);

        clearRouting(RoutingClearReason.EXHAUSTED);

        assertTrue(holdService.isHeld(connectionId));
    }

    @DisplayName("Keeps holding when the pipeline fails")
    @Test
    void keepsHoldingWhenPipelineFailed() {
        requireScenario();

        clearRouting(RoutingClearReason.PIPELINE_FAILED);

        assertTrue(holdService.isHeld(connectionId));
    }

    @DisplayName("Keeps holding while a routing intent is replaced by another attempt")
    @Test
    void keepsHoldingWhenRoutingIsReplaced() {
        requireScenario();
        resolveScenario(ScenarioResolution.COMPLETED);

        clearRouting(RoutingClearReason.REPLACED);

        assertTrue(holdService.isHeld(connectionId));
    }

    @DisplayName("Releases a connection when the post-login destination is reached")
    @Test
    void releasesWhenCompletionRoutingIsReached() {
        requireScenario();
        resolveScenario(ScenarioResolution.COMPLETED);

        holdService.onCompletionRoutingReached(new CompletionRoutingReachedEvent(
                intent(RoutingReason.COMPLETION), "lobby"));

        assertFalse(holdService.isHeld(connectionId));
    }

    @DisplayName("Releases a connection when a completion intent is cleared as reached")
    @Test
    void releasesWhenCompletionIntentIsClearedAsReached() {
        requireScenario();
        resolveScenario(ScenarioResolution.COMPLETED);

        clearRouting(RoutingClearReason.REACHED, intent(RoutingReason.COMPLETION));

        assertFalse(holdService.isHeld(connectionId));
    }

    @DisplayName("Keeps holding when a step intent is cleared as reached")
    @Test
    void keepsHoldingWhenStepIntentIsClearedAsReached() {
        requireScenario();

        clearRouting(RoutingClearReason.REACHED, intent(RoutingReason.STEP));

        assertTrue(holdService.isHeld(connectionId));
    }

    @DisplayName("Releases a connection when there is no post-login destination to wait for")
    @Test
    void releasesWhenThereIsNoDestination() {
        requireScenario();
        resolveScenario(ScenarioResolution.COMPLETED);
        finishPipeline();

        clearRouting(RoutingClearReason.NO_TARGET);

        assertFalse(holdService.isHeld(connectionId));
    }

    @DisplayName("Keeps holding when a step has no server while the player still authenticates")
    @Test
    void keepsHoldingWhenStepHasNoDestination() {
        requireScenario();

        clearRouting(RoutingClearReason.NO_TARGET);

        assertTrue(holdService.isHeld(connectionId));
    }

    @DisplayName("Keeps holding when a step has no server after the scenario resolved")
    @Test
    void keepsHoldingWhenStepHasNoDestinationAfterResolution() {
        requireScenario();
        resolveScenario(ScenarioResolution.COMPLETED);

        clearRouting(RoutingClearReason.NO_TARGET);

        assertTrue(holdService.isHeld(connectionId));
    }

    @DisplayName("Keeps holding when a missing destination follows a started completion transfer")
    @Test
    void keepsHoldingWhenCompletionTransferStarted() {
        requireScenario();
        resolveScenario(ScenarioResolution.COMPLETED);
        finishPipeline();
        startRouting(intent(RoutingReason.COMPLETION));

        clearRouting(RoutingClearReason.NO_TARGET);

        assertTrue(holdService.isHeld(connectionId));
    }

    @DisplayName("Keeps holding when a missing destination follows an updated completion transfer")
    @Test
    void keepsHoldingWhenCompletionTransferUpdated() {
        requireScenario();
        resolveScenario(ScenarioResolution.COMPLETED);
        finishPipeline();
        updateRouting(intent(RoutingReason.COMPLETION));

        clearRouting(RoutingClearReason.NO_TARGET);

        assertTrue(holdService.isHeld(connectionId));
    }

    @DisplayName("Releases a connection when it disconnects")
    @Test
    void releasesWhenDisconnectClearsRouting() {
        requireScenario();

        clearRouting(RoutingClearReason.DISCONNECT);

        assertFalse(holdService.isHeld(connectionId));
    }

    @DisplayName("Releases a connection when its identity is detached")
    @Test
    void releasesWhenIdentityIsDetached() {
        requireScenario();

        holdService.onIdentityDetached(new IdentityDetachedEvent(connectionId));

        assertFalse(holdService.isHeld(connectionId));
    }

    @DisplayName("A null connection id is never held")
    @Test
    void nullConnectionIdIsNeverHeld() {
        assertFalse(holdService.isHeld(null));
    }
}
