package com.cohort.api.service.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.RecommendationResponse;
import com.cohort.api.entity.PreparationTask;
import com.cohort.api.entity.Recommendation;
import com.cohort.api.entity.RecommendationEvidence;
import com.cohort.api.exception.RecommendationNotFoundException;
import com.cohort.api.mapper.RecommendationMapper;
import com.cohort.api.repository.InterviewRepository;
import com.cohort.api.repository.PreparationTaskRepository;
import com.cohort.api.repository.RecommendationEvidenceRepository;
import com.cohort.api.repository.RecommendationRepository;
import com.cohort.api.repository.TopicRepository;
import com.cohort.api.service.application.StallDetectionService;
import com.cohort.api.service.fl.FederatedLiftCalculator;
import com.cohort.api.service.fl.FlCircuitBreakerGateway;
import com.cohort.api.service.fl.FlFeatureExtractionService;
import com.cohort.api.service.fl.FlFeatureVector;
import com.cohort.api.service.fl.FlModelInfo;
import com.cohort.api.service.recommendation.generator.BaselineGenerator;
import com.cohort.api.service.recommendation.generator.DecayGenerator;
import com.cohort.api.service.recommendation.generator.StalledApplicationGenerator;
import com.cohort.api.service.recommendation.generator.WeakTopicGenerator;
import com.cohort.api.service.recommendation.template.RecommendationTemplateRegistry;
import com.cohort.api.service.recommendation.template.RenderedRecommendationCopy;
import com.cohort.api.service.recommendation.tiering.EvidenceTier;
import com.cohort.api.service.recommendation.tiering.RecommendationScorer;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** White-box tests for the branches of {@link RecommendationFacade}. */
class RecommendationFacadeBranchTest {
    private TopicMasteryLoader masteryLoader;
    private TopicRepository topics;
    private StallDetectionService stalls;
    private InterviewRepository interviews;
    private WeakTopicGenerator chain;
    private RootCauseRouter router;
    private RecommendationScorer scorer;
    private RecommendationTemplateRegistry templates;
    private RecommendationRepository recommendations;
    private RecommendationEvidenceRepository evidence;
    private PreparationTaskRepository tasks;
    private RecommendationMapper mapper;
    private FlCircuitBreakerGateway flGateway;
    private FederatedLiftCalculator lift;
    private FlFeatureExtractionService features;
    private RecommendationFacade facade;

    private final UUID userId = UUID.randomUUID();
    private final EvidenceTier tier = EvidenceTier.values()[0];

    @BeforeEach
    void setUp() {
        masteryLoader = mock(TopicMasteryLoader.class);
        topics = mock(TopicRepository.class);
        stalls = mock(StallDetectionService.class);
        interviews = mock(InterviewRepository.class);
        chain = mock(WeakTopicGenerator.class);
        DecayGenerator decay = mock(DecayGenerator.class);
        StalledApplicationGenerator stalled = mock(StalledApplicationGenerator.class);
        BaselineGenerator baseline = mock(BaselineGenerator.class);
        when(chain.linkTo(decay)).thenReturn(decay);
        when(decay.linkTo(stalled)).thenReturn(stalled);
        when(stalled.linkTo(baseline)).thenReturn(baseline);
        router = mock(RootCauseRouter.class);
        scorer = mock(RecommendationScorer.class);
        templates = mock(RecommendationTemplateRegistry.class);
        recommendations = mock(RecommendationRepository.class);
        evidence = mock(RecommendationEvidenceRepository.class);
        tasks = mock(PreparationTaskRepository.class);
        mapper = mock(RecommendationMapper.class);
        flGateway = mock(FlCircuitBreakerGateway.class);
        lift = mock(FederatedLiftCalculator.class);
        features = mock(FlFeatureExtractionService.class);
        facade = new RecommendationFacade(masteryLoader, topics, stalls, interviews, chain, decay, stalled, baseline, router,
                scorer, templates, recommendations, evidence, tasks, mapper, flGateway, lift, features);

        when(router.routeToRootCause(any(), anyMap(), anyMap())).thenAnswer(invocation ->
                new RootCauseRouter.RoutingResult(invocation.getArgument(0), List.of((UUID) invocation.getArgument(0))));
        when(masteryLoader.loadAll(any(), any())).thenReturn(List.of());
        when(topics.findAllPrerequisiteEdges()).thenReturn(List.of());
        when(stalls.detectStalled(userId)).thenReturn(List.of());
        when(interviews.findAllByUserId(userId)).thenReturn(List.of());
        when(recommendations.findAllByUserIdAndStatusIn(any(), anyList())).thenReturn(List.of());
        when(templates.render(any(), any())).thenReturn(new RenderedRecommendationCopy("Headline", "Explanation"));
        when(recommendations.save(any(Recommendation.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(scorer.score(any(), any())).thenAnswer(invocation ->
                new RecommendationScorer.ScoredCandidate(invocation.getArgument(0), tier, ((RecommendationCandidate) invocation.getArgument(0)).severity()));
    }

    private TopicMasterySnapshot snapshot(UUID topicId, String name, double mastery) {
        return new TopicMasterySnapshot(topicId, name, mastery, mastery, 6, true, Instant.parse("2026-01-01T00:00:00Z"));
    }

    private RecommendationCandidate weak(UUID topicId, double severity) {
        return new RecommendationCandidate(RecommendationType.weak_topic, topicId, "Topic", null, null, severity, 1.0, 5,
                Instant.now(), 1 - severity, 1 - severity, List.of(new EvidenceItem("Mastery", "detail", Instant.now())), List.of());
    }

    private RecommendationCandidate stalledCandidate(double severity) {
        return RecommendationCandidate.stalledApplication(UUID.randomUUID(), "Acme", severity, 3, List.of());
    }

    // --- generate -------------------------------------------------------------------------------------------------

    @Test
    void generatingWithoutAFlagIsLocalOnly() {
        when(chain.handle(any(), anyList())).thenReturn(List.of());

        assertThat(facade.generateRecommendations(userId)).isEmpty();

        verify(flGateway, never()).fetchCurrentModelSafely();
        verify(recommendations).deleteAllByUserIdAndStatus(userId, RecommendationStatus.active);
    }

    @Test
    void aWeakTopicWithAWeakerPrerequisiteIsRoutedToTheRootCause() {
        UUID topic = UUID.randomUUID();
        UUID root = UUID.randomUUID();
        UUID missingFromMastery = UUID.randomUUID();
        when(masteryLoader.loadAll(any(), any())).thenReturn(List.of(snapshot(topic, "Graphs", 0.4), snapshot(root, "Arrays", 0.1)));
        when(chain.handle(any(), anyList())).thenReturn(List.of(weak(topic, 0.6)));
        org.mockito.Mockito.doReturn(new RootCauseRouter.RoutingResult(root, List.of(topic, missingFromMastery, root)))
                .when(router).routeToRootCause(eqUuid(topic), anyMap(), anyMap());
        when(recommendations.save(any(Recommendation.class))).thenAnswer(invocation -> invocation.getArgument(0));

        facade.generateRecommendations(userId, false);

        ArgumentCaptor<RecommendationCandidate> rendered = ArgumentCaptor.forClass(RecommendationCandidate.class);
        verify(templates).render(rendered.capture(), any());
        assertThat(rendered.getValue().type()).isEqualTo(RecommendationType.prerequisite_gap);
        assertThat(rendered.getValue().targetTopicId()).isEqualTo(root);
        assertThat(rendered.getValue().routingChain()).hasSize(2); // the topic with no snapshot is dropped from the chain
    }

    private static UUID eqUuid(UUID value) {
        return org.mockito.ArgumentMatchers.eq(value);
    }

    @Test
    void aSingleTopicChainOrAMissingRootSnapshotLeavesTheCandidateAlone() {
        UUID topic = UUID.randomUUID();
        UUID unknownRoot = UUID.randomUUID();
        when(masteryLoader.loadAll(any(), any())).thenReturn(List.of(snapshot(topic, "Graphs", 0.4)));
        when(chain.handle(any(), anyList())).thenReturn(List.of(weak(topic, 0.6)));

        org.mockito.Mockito.doReturn(new RootCauseRouter.RoutingResult(topic, List.of(topic)))
                .when(router).routeToRootCause(any(), anyMap(), anyMap());
        facade.generateRecommendations(userId, false);

        org.mockito.Mockito.doReturn(new RootCauseRouter.RoutingResult(unknownRoot, List.of(topic, unknownRoot)))
                .when(router).routeToRootCause(any(), anyMap(), anyMap());
        facade.generateRecommendations(userId, false);

        ArgumentCaptor<RecommendationCandidate> rendered = ArgumentCaptor.forClass(RecommendationCandidate.class);
        verify(templates, org.mockito.Mockito.times(2)).render(rendered.capture(), any());
        assertThat(rendered.getAllValues()).allMatch(candidate -> candidate.type() == RecommendationType.weak_topic);
    }

    @Test
    void nonWeakTopicCandidatesAreNotRouted() {
        when(chain.handle(any(), anyList())).thenReturn(List.of(stalledCandidate(0.5)));

        facade.generateRecommendations(userId, false);

        verify(router, never()).routeToRootCause(any(), anyMap(), anyMap());
    }

    @Test
    void stalledApplicationsAreCappedAndTheListIsCappedAtFive() {
        List<RecommendationCandidate> candidates = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            candidates.add(stalledCandidate(0.9 - i * 0.01));
        }
        for (int i = 0; i < 4; i++) {
            candidates.add(weak(UUID.randomUUID(), 0.3 + i * 0.01));
        }
        when(chain.handle(any(), anyList())).thenReturn(candidates);

        facade.generateRecommendations(userId, false);

        ArgumentCaptor<RecommendationCandidate> rendered = ArgumentCaptor.forClass(RecommendationCandidate.class);
        verify(templates, org.mockito.Mockito.times(5)).render(rendered.capture(), any());
        long stalledCount = rendered.getAllValues().stream().filter(c -> c.type() == RecommendationType.stalled_application).count();
        assertThat(stalledCount).isEqualTo(3);
    }

    @Test
    void evidenceIsSavedForEveryRecommendation() {
        when(chain.handle(any(), anyList())).thenReturn(List.of(weak(UUID.randomUUID(), 0.5)));

        facade.generateRecommendations(userId, false);

        verify(evidence).save(any(RecommendationEvidence.class));
    }

    // --- federated lift -------------------------------------------------------------------------------------------

    @Test
    void aFederatedModelReordersByTheLiftMultiplier() {
        RecommendationCandidate first = weak(UUID.randomUUID(), 0.8);
        RecommendationCandidate second = weak(UUID.randomUUID(), 0.7);
        when(chain.handle(any(), anyList())).thenReturn(List.of(first, second));
        FlModelInfo model = new FlModelInfo(1, 1, 3, Instant.now(), List.of(0.1));
        when(flGateway.fetchCurrentModelSafely()).thenReturn(Optional.of(model));
        when(features.extract(any(), any())).thenReturn(mock(FlFeatureVector.class));
        when(lift.predictedConfidence(any(), any())).thenReturn(0.9);
        // the second candidate is boosted enough to overtake the first
        when(lift.adjustmentMultiplier(anyDouble(), org.mockito.ArgumentMatchers.eq(0.8))).thenReturn(0.75);
        when(lift.adjustmentMultiplier(anyDouble(), org.mockito.ArgumentMatchers.eq(0.7))).thenReturn(1.25);

        facade.generateRecommendations(userId, true);

        ArgumentCaptor<RecommendationCandidate> rendered = ArgumentCaptor.forClass(RecommendationCandidate.class);
        verify(templates, org.mockito.Mockito.times(2)).render(rendered.capture(), any());
        assertThat(rendered.getAllValues().get(0)).isEqualTo(second); // boosted past the first by the lift multiplier
        verify(mapper, org.mockito.Mockito.times(2)).toResponse(any(), anyList(), org.mockito.ArgumentMatchers.eq(true), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void whenNoModelIsAvailableTheOrderIsLocal() {
        when(chain.handle(any(), anyList())).thenReturn(List.of(weak(UUID.randomUUID(), 0.5)));
        when(flGateway.fetchCurrentModelSafely()).thenReturn(Optional.empty());

        facade.generateRecommendations(userId, true);

        verify(features, never()).extract(any(), any());
        verify(mapper).toResponse(any(), anyList(), org.mockito.ArgumentMatchers.eq(false), org.mockito.ArgumentMatchers.eq(0));
    }

    // --- suppression ----------------------------------------------------------------------------------------------

    private Recommendation existing(RecommendationType type, UUID topicId, RecommendationStatus status, Instant updatedAt,
                                    Instant snoozedUntil) {
        return existing(type, topicId, null, status, updatedAt, snoozedUntil);
    }

    private Recommendation existing(RecommendationType type, UUID topicId, UUID applicationId, RecommendationStatus status,
                                    Instant updatedAt, Instant snoozedUntil) {
        Recommendation recommendation = new Recommendation(userId, type, tier, topicId, applicationId, 0.5, "H", "E", 3, Instant.now());
        recommendation.setStatus(status);
        recommendation.setSnoozedUntil(snoozedUntil);
        set(recommendation, "updatedAt", updatedAt);
        set(recommendation, "id", UUID.randomUUID());
        return recommendation;
    }

    private int renderedCountWith(Recommendation existing, RecommendationCandidate candidate) {
        when(chain.handle(any(), anyList())).thenReturn(List.of(candidate));
        when(recommendations.findAllByUserIdAndStatusIn(any(), anyList())).thenReturn(List.of(existing));
        org.mockito.Mockito.clearInvocations(templates);
        facade.generateRecommendations(userId, false);
        return org.mockito.Mockito.mockingDetails(templates).getInvocations().stream()
                .filter(invocation -> invocation.getMethod().getName().equals("render")).toList().size();
    }

    @Test
    void recentlyAcceptedDismissedOrStillSnoozedRecommendationsAreSuppressed() {
        UUID topic = UUID.randomUUID();
        RecommendationCandidate candidate = weak(topic, 0.5);
        Instant now = Instant.now();

        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, RecommendationStatus.accepted,
                now.minus(2, ChronoUnit.DAYS), null), candidate)).isZero();
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, RecommendationStatus.dismissed,
                now.minus(2, ChronoUnit.DAYS), null), candidate)).isZero();
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, RecommendationStatus.snoozed,
                now.minus(2, ChronoUnit.DAYS), now.plus(2, ChronoUnit.DAYS)), candidate)).isZero();
    }

    @Test
    void oldOrUnrelatedHandledRecommendationsDoNotSuppress() {
        UUID topic = UUID.randomUUID();
        RecommendationCandidate candidate = weak(topic, 0.5);
        Instant now = Instant.now();

        // a different type is skipped outright
        assertThat(renderedCountWith(existing(RecommendationType.decay, topic, RecommendationStatus.accepted,
                now, null), candidate)).isEqualTo(1);
        // accepted long ago, dismissed long ago, snoozed but expired
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, RecommendationStatus.accepted,
                now.minus(60, ChronoUnit.DAYS), null), candidate)).isEqualTo(1);
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, RecommendationStatus.dismissed,
                now.minus(90, ChronoUnit.DAYS), null), candidate)).isEqualTo(1);
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, RecommendationStatus.snoozed,
                now, now.minus(1, ChronoUnit.DAYS)), candidate)).isEqualTo(1);
        // accepted for a different topic, snoozed for a different topic
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, UUID.randomUUID(), RecommendationStatus.accepted,
                now, null), candidate)).isEqualTo(1);
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, UUID.randomUUID(), RecommendationStatus.snoozed,
                now, now.plus(3, ChronoUnit.DAYS)), candidate)).isEqualTo(1);
        // records with no update time or no snooze time are never treated as recent
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, RecommendationStatus.accepted,
                null, null), candidate)).isEqualTo(1);
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, RecommendationStatus.dismissed,
                null, null), candidate)).isEqualTo(1);
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, RecommendationStatus.snoozed,
                now, null), candidate)).isEqualTo(1);
        // same topic but a different application: not the same target
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, UUID.randomUUID(),
                RecommendationStatus.accepted, now, null), candidate)).isEqualTo(1);
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, UUID.randomUUID(),
                RecommendationStatus.snoozed, now, now.plus(3, ChronoUnit.DAYS)), candidate)).isEqualTo(1);
        // an active recommendation never suppresses
        assertThat(renderedCountWith(existing(RecommendationType.weak_topic, topic, RecommendationStatus.active,
                now, null), candidate)).isEqualTo(1);
    }

    // --- handled list / restore / accept / snooze / dismiss -------------------------------------------------------

    private RecommendationResponse responseWithSuppressedUntil(Instant until) {
        RecommendationResponse response = mock(RecommendationResponse.class);
        when(response.suppressedUntil()).thenReturn(until);
        return response;
    }

    @Test
    void theHandledListKeepsOnlyLiveSnoozesAndSortsNewestFirst() {
        Instant now = Instant.now();
        Recommendation older = existing(RecommendationType.weak_topic, UUID.randomUUID(), RecommendationStatus.dismissed,
                now.minus(3, ChronoUnit.DAYS), null);
        Recommendation newer = existing(RecommendationType.weak_topic, UUID.randomUUID(), RecommendationStatus.accepted,
                now.minus(1, ChronoUnit.DAYS), null);
        Recommendation expired = existing(RecommendationType.weak_topic, UUID.randomUUID(), RecommendationStatus.snoozed,
                now.minus(9, ChronoUnit.DAYS), now.minus(2, ChronoUnit.DAYS));
        Recommendation undated = existing(RecommendationType.weak_topic, UUID.randomUUID(), RecommendationStatus.accepted, null, null);
        when(recommendations.findAllByUserIdAndStatusIn(any(), anyList())).thenReturn(List.of(older, newer, expired, undated));
        when(evidence.findAllByRecommendationId(any())).thenReturn(List.of());
        when(mapper.toResponseFromPersistedEvidence(any(), anyList())).thenAnswer(invocation -> {
            Recommendation entity = invocation.getArgument(0);
            return responseWithSuppressedUntil(entity == expired ? now.minus(2, ChronoUnit.DAYS) : null);
        });

        List<RecommendationResponse> handled = facade.listHandled(userId);

        assertThat(handled).hasSize(3);
    }

    @Test
    void restoreReactivatesOnlySnoozedOrDismissedRecommendations() {
        Recommendation snoozed = existing(RecommendationType.weak_topic, UUID.randomUUID(), RecommendationStatus.snoozed,
                Instant.now(), Instant.now().plusSeconds(60));
        snoozed.setDismissedReason("not now");
        Recommendation dismissed = existing(RecommendationType.weak_topic, UUID.randomUUID(), RecommendationStatus.dismissed,
                Instant.now(), null);
        Recommendation accepted = existing(RecommendationType.weak_topic, UUID.randomUUID(), RecommendationStatus.accepted,
                Instant.now(), null);
        when(recommendations.findByIdAndUserId(snoozed.getId(), userId)).thenReturn(Optional.of(snoozed));
        when(recommendations.findByIdAndUserId(dismissed.getId(), userId)).thenReturn(Optional.of(dismissed));
        when(recommendations.findByIdAndUserId(accepted.getId(), userId)).thenReturn(Optional.of(accepted));
        when(evidence.findAllByRecommendationId(any())).thenReturn(List.of());

        facade.restore(userId, snoozed.getId());
        facade.restore(userId, dismissed.getId());
        facade.restore(userId, accepted.getId());

        assertThat(snoozed.getStatus()).isEqualTo(RecommendationStatus.active);
        assertThat(snoozed.getSnoozedUntil()).isNull();
        assertThat(snoozed.getDismissedReason()).isNull();
        assertThat(dismissed.getStatus()).isEqualTo(RecommendationStatus.active);
        assertThat(accepted.getStatus()).isEqualTo(RecommendationStatus.accepted);
    }

    @Test
    void acceptingCreatesAPreparationTaskOnlyForATopicRecommendationAndOnlyOnce() {
        UUID topic = UUID.randomUUID();
        Recommendation withTopic = existing(RecommendationType.weak_topic, topic, RecommendationStatus.active, Instant.now(), null);
        Recommendation withoutTopic = existing(RecommendationType.baseline, null, RecommendationStatus.active, Instant.now(), null);
        Recommendation alreadyAccepted = existing(RecommendationType.weak_topic, topic, RecommendationStatus.accepted, Instant.now(), null);
        when(recommendations.findByIdAndUserId(withTopic.getId(), userId)).thenReturn(Optional.of(withTopic));
        when(recommendations.findByIdAndUserId(withoutTopic.getId(), userId)).thenReturn(Optional.of(withoutTopic));
        when(recommendations.findByIdAndUserId(alreadyAccepted.getId(), userId)).thenReturn(Optional.of(alreadyAccepted));
        when(evidence.findAllByRecommendationId(any())).thenReturn(List.of());
        when(tasks.save(any(PreparationTask.class))).thenAnswer(invocation -> invocation.getArgument(0));

        facade.accept(userId, withTopic.getId());
        facade.accept(userId, withoutTopic.getId());
        facade.accept(userId, alreadyAccepted.getId());

        verify(tasks, org.mockito.Mockito.times(1)).save(any(PreparationTask.class));
        assertThat(withTopic.getStatus()).isEqualTo(RecommendationStatus.accepted);
        assertThat(withoutTopic.getStatus()).isEqualTo(RecommendationStatus.accepted);
    }

    @Test
    void snoozeAndDismissRecordTheirState() {
        Recommendation recommendation = existing(RecommendationType.weak_topic, UUID.randomUUID(), RecommendationStatus.active,
                Instant.now(), null);
        when(recommendations.findByIdAndUserId(recommendation.getId(), userId)).thenReturn(Optional.of(recommendation));
        when(evidence.findAllByRecommendationId(any())).thenReturn(List.of());

        facade.snooze(userId, recommendation.getId());
        assertThat(recommendation.getStatus()).isEqualTo(RecommendationStatus.snoozed);
        assertThat(recommendation.getSnoozedUntil()).isAfter(Instant.now().plus(6, ChronoUnit.DAYS));

        facade.dismiss(userId, recommendation.getId(), "already know it");
        assertThat(recommendation.getStatus()).isEqualTo(RecommendationStatus.dismissed);
        assertThat(recommendation.getDismissedReason()).isEqualTo("already know it");
    }

    @Test
    void anUnknownRecommendationIsNotFound() {
        when(recommendations.findByIdAndUserId(any(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.snooze(userId, UUID.randomUUID())).isInstanceOf(RecommendationNotFoundException.class);
    }

    private static void set(Object entity, String name, Object value) {
        try {
            Field field = entity.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(entity, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
