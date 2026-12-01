package com.cohort.api.service.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.service.application.StallDetectionService;
import com.cohort.api.service.application.state.ApplicationStatusStateRegistry;
import com.cohort.api.service.fl.FederatedLiftCalculator;
import com.cohort.api.service.fl.FlFeatureVector;
import com.cohort.api.service.fl.FlModelInfo;
import com.cohort.api.service.recommendation.generator.DecayGenerator;
import com.cohort.api.service.recommendation.generator.StalledApplicationGenerator;
import com.cohort.api.service.recommendation.generator.WeakTopicGenerator;
import com.cohort.api.service.recommendation.template.PrerequisiteGapTemplate;
import com.cohort.api.service.recommendation.template.RecommendationTemplateRegistry;
import com.cohort.api.service.recommendation.template.RenderedRecommendationCopy;
import com.cohort.api.service.recommendation.template.WeakTopicTemplate;
import com.cohort.api.service.recommendation.tiering.EvidenceTier;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** Branch coverage for the recommendation generators, templates and routing. */
class RecommendationBranchTest {
    private final UUID user = UUID.randomUUID();

    private RecommendationContext context(List<TopicMasterySnapshot> snapshots, List<StallDetectionService.StalledApplication> stalled) {
        return new RecommendationContext(user, Instant.now(), snapshots, Map.of(), Map.of(), stalled, 0);
    }

    private TopicMasterySnapshot snapshot(double raw, double mastery, int observations, Instant lastEvidence) {
        return new TopicMasterySnapshot(UUID.randomUUID(), "Graphs", raw, mastery, observations, true, lastEvidence);
    }

    // --- generators -----------------------------------------------------------------------------------------------

    @Test
    void theWeakTopicEvidenceUsesTheSingularForOneObservation() {
        List<RecommendationCandidate> one = new WeakTopicGenerator().handle(context(List.of(snapshot(0.2, 0.2, 1, Instant.now())), List.of()), List.of());
        List<RecommendationCandidate> many = new WeakTopicGenerator().handle(context(List.of(snapshot(0.2, 0.2, 4, Instant.now())), List.of()), List.of());

        assertThat(one.get(0).evidence().get(0).detail()).contains("1 observation").doesNotContain("observations");
        assertThat(many.get(0).evidence().get(0).detail()).contains("4 observations");
    }

    @Test
    void theDecayEvidenceSaysWhenTheTopicWasLastPractisedOrThatItIsUnknown() {
        List<RecommendationCandidate> known = new DecayGenerator().handle(context(List.of(snapshot(0.8, 0.45, 5, Instant.parse("2026-01-01T00:00:00Z"))), List.of()), List.of());
        List<RecommendationCandidate> unknown = new DecayGenerator().handle(context(List.of(snapshot(0.8, 0.45, 5, null)), List.of()), List.of());

        assertThat(known.get(0).evidence().get(0).detail()).contains("2026-01-01");
        assertThat(unknown.get(0).evidence().get(0).detail()).contains("unknown");
    }

    @Test
    void aStalledApplicationWithNoThresholdIsMaximallySevere() {
        StallDetectionService.StalledApplication noThreshold = new StallDetectionService.StalledApplication(UUID.randomUUID(), "Acme",
                "Engineer", ApplicationStatus.APPLIED, new StallDetectionService.StallEvaluation(true, 20.0, 0.0, "default", 0), Instant.now());
        StallDetectionService.StalledApplication twiceThreshold = new StallDetectionService.StalledApplication(UUID.randomUUID(), "Globex",
                "Analyst", ApplicationStatus.OA, new StallDetectionService.StallEvaluation(true, 20.0, 10.0, "personal", 6), Instant.now());

        List<RecommendationCandidate> candidates = new StalledApplicationGenerator().handle(context(List.of(), List.of(noThreshold, twiceThreshold)), List.of());

        assertThat(candidates.get(0).severity()).isEqualTo(1.0);
        assertThat(candidates.get(1).severity()).isEqualTo(1.0); // (20 / 10) - 1, clamped to 1
    }

    // --- templates ------------------------------------------------------------------------------------------------

    @Test
    void theWeakTopicCopyPluralisesObservations() {
        WeakTopicTemplate template = new WeakTopicTemplate();
        RecommendationCandidate one = RecommendationCandidate.weakTopic(snapshot(0.2, 0.2, 1, null), List.of());
        RecommendationCandidate many = RecommendationCandidate.weakTopic(snapshot(0.2, 0.2, 3, null), List.of());

        assertThat(template.render(one, EvidenceTier.B).explanation()).contains("1 observation)");
        assertThat(template.render(many, EvidenceTier.B).explanation()).contains("3 observations)");
        assertThat(template.render(many, EvidenceTier.values()[EvidenceTier.values().length - 1]).headline()).isEqualTo("Practice Graphs");
    }

    @Test
    void thePrerequisiteCopyNamesTheChainOrFallsBackToTheTopic() {
        PrerequisiteGapTemplate template = new PrerequisiteGapTemplate();
        TopicMasterySnapshot root = snapshot(0.1, 0.1, 5, null);
        RecommendationCandidate withChain = RecommendationCandidate.weakTopic(snapshot(0.3, 0.3, 5, null), List.of())
                .routedTo(root, List.of(), List.of("Graphs (30% mastery)", "Arrays (10% mastery)"));
        RecommendationCandidate noChain = RecommendationCandidate.weakTopic(root, List.of())
                .routedTo(root, List.of(), List.of());

        assertThat(template.render(withChain, EvidenceTier.values()[0]).explanation()).contains("Graphs (30% mastery)").contains("Arrays (10% mastery)");
        assertThat(template.render(noChain, EvidenceTier.values()[0]).explanation()).contains("Graphs has gone poorly");
    }

    @Test
    void aMissingTemplateFailsLoudly() {
        RecommendationTemplateRegistry registry = new RecommendationTemplateRegistry(List.of(new WeakTopicTemplate()));

        assertThatThrownBy(() -> registry.render(RecommendationCandidate.baseline(0, List.of()), EvidenceTier.values()[0]))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("baseline");
        assertThat(registry.render(RecommendationCandidate.weakTopic(snapshot(0.2, 0.2, 2, null), List.of()), EvidenceTier.values()[0]))
                .isNotNull();
    }

    @Test
    void renderedCopyNeedsBothAHeadlineAndAnExplanation() {
        assertThatThrownBy(() -> new RenderedRecommendationCopy(null, "text")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new RenderedRecommendationCopy("  ", "text")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new RenderedRecommendationCopy("headline", null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new RenderedRecommendationCopy("headline", " ")).isInstanceOf(IllegalStateException.class);
        assertThat(new RenderedRecommendationCopy("headline", "text").headline()).isEqualTo("headline");
    }

    // --- routing and lift -----------------------------------------------------------------------------------------

    @Test
    void routingPicksTheWeakestPrerequisiteEvenWhenALaterOneIsStronger() {
        UUID topic = UUID.randomUUID();
        UUID weak = UUID.randomUUID();
        UUID strong = UUID.randomUUID();

        RootCauseRouter.RoutingResult result = new RootCauseRouter().routeToRootCause(topic,
                Map.of(topic, 0.6, weak, 0.1, strong, 0.9), Map.of(topic, List.of(weak, strong)));

        assertThat(result.topicId()).isEqualTo(weak);
        assertThat(result.chain()).containsExactly(topic, weak);
    }

    @Test
    void aModelWithoutTheRightParametersGivesANeutralPrediction() {
        FederatedLiftCalculator calculator = new FederatedLiftCalculator();
        FlFeatureVector features = mock(FlFeatureVector.class);
        when(features.toOrderedArray()).thenReturn(new double[] {0.1, 0.2});

        assertThat(calculator.predictedConfidence(new FlModelInfo(1, 1, 3, Instant.now(), null), features))
                .isEqualTo(FederatedLiftCalculator.NEUTRAL_CONFIDENCE);
        assertThat(calculator.predictedConfidence(new FlModelInfo(1, 1, 3, Instant.now(), List.of(0.1)), features))
                .isEqualTo(FederatedLiftCalculator.NEUTRAL_CONFIDENCE);
    }

    @Test
    void everyApplicationStatusMustHaveAStateRegistered() {
        ApplicationStatus[] real = ApplicationStatus.values();
        ApplicationStatus[] oneTooMany = java.util.Arrays.copyOf(real, real.length + 1);
        ApplicationStatusStateRegistry built = new ApplicationStatusStateRegistry();
        assertThat(built.stateFor(ApplicationStatus.APPLIED)).isNotNull();

        try (MockedStatic<ApplicationStatus> statuses = mockStatic(ApplicationStatus.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            statuses.when(ApplicationStatus::values).thenReturn(oneTooMany);

            assertThatThrownBy(ApplicationStatusStateRegistry::new).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("exactly one");
        }
    }
}
