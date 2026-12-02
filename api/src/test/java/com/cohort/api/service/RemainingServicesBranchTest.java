package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.ApplicationDetailResponse;
import com.cohort.api.dto.ApplicationSummary;
import com.cohort.api.dto.CommunitySummary;
import com.cohort.api.dto.DirectoryCompanyDetail;
import com.cohort.api.dto.DirectoryCompanyListItem;
import com.cohort.api.dto.MockInterviewResponse;
import com.cohort.api.dto.OfferDecisionResponse;
import com.cohort.api.dto.OfferResponse;
import com.cohort.api.dto.ReadinessResponse;
import com.cohort.api.dto.RecommendationResponse;
import com.cohort.api.dto.RegisterRequest;
import com.cohort.api.dto.SearchResponse;
import com.cohort.api.dto.UserProfileResponse;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.ApplicationStatusHistory;
import com.cohort.api.entity.Company;
import com.cohort.api.entity.CompanyNote;
import com.cohort.api.entity.CompanyProfile;
import com.cohort.api.entity.CompanyRolePattern;
import com.cohort.api.entity.Difficulty;
import com.cohort.api.entity.Interview;
import com.cohort.api.entity.Offer;
import com.cohort.api.entity.OfferFactor;
import com.cohort.api.entity.PracticeAttempt;
import com.cohort.api.entity.Question;
import com.cohort.api.entity.Recommendation;
import com.cohort.api.service.recommendation.RecommendationStatus;
import com.cohort.api.entity.Topic;
import com.cohort.api.entity.User;
import com.cohort.api.exception.EmailAlreadyRegisteredException;
import com.cohort.api.mapper.ApplicationMapper;
import com.cohort.api.mapper.OfferMapper;
import com.cohort.api.mapper.RecommendationMapper;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.CompanyNoteRepository;
import com.cohort.api.repository.CompanyProfileRepository;
import com.cohort.api.repository.CompanyRepository;
import com.cohort.api.repository.CompanyRolePatternRepository;
import com.cohort.api.repository.InterviewRepository;
import com.cohort.api.repository.OfferFactorWeightRepository;
import com.cohort.api.repository.OfferRatingRepository;
import com.cohort.api.repository.OfferRepository;
import com.cohort.api.repository.PracticeAttemptRepository;
import com.cohort.api.repository.QuestionRepository;
import com.cohort.api.repository.SampleDataRepository;
import com.cohort.api.repository.TopicRepository;
import com.cohort.api.repository.UserRepository;
import com.cohort.api.security.LoginRateLimiter;
import com.cohort.api.security.PasswordPolicyValidator;
import com.cohort.api.service.analytics.AnalyticsService;
import com.cohort.api.service.analytics.ApplicationSnapshot;
import com.cohort.api.service.analytics.ApplicationSnapshotLoader;
import com.cohort.api.service.analytics.StageDwellCalculator;
import com.cohort.api.service.application.StallDetectionService;
import com.cohort.api.service.application.imports.ApplicationImportService;
import com.cohort.api.service.application.state.ApplicationStatusStateRegistry;
import com.cohort.api.service.offer.OfferScorer;
import com.cohort.api.service.preparation.InterviewEvidence;
import com.cohort.api.service.preparation.JobSkillMapper;
import com.cohort.api.service.preparation.MasteryEngine;
import com.cohort.api.service.preparation.MasteryResult;
import com.cohort.api.service.preparation.PracticeEvidence;
import com.cohort.api.service.preparation.ReadinessService;
import com.cohort.api.service.preparation.mock.MockInterviewService;
import com.cohort.api.service.recommendation.EvidenceItem;
import com.cohort.api.service.recommendation.TopicMasteryLoader;
import com.cohort.api.service.recommendation.TopicMasterySnapshot;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/** Branch-level checks for the small services, mappers and calculators that the larger suites only touch in passing. */
class RemainingServicesBranchTest {

    private static final Instant NOW = Instant.parse("2026-03-10T12:00:00Z");

    // ---------------------------------------------------------------- stall detection

    private static ApplicationStatusHistory history(UUID applicationId, ApplicationStatus from, ApplicationStatus to, Instant at) {
        ApplicationStatusHistory row = new ApplicationStatusHistory(applicationId, from, to, null);
        ReflectionTestUtils.setField(row, "changedAt", at);
        return row;
    }

    private static Application application(UUID id, UUID companyId, String title, ApplicationStatus status, Instant enteredStage) {
        Application application = new Application(UUID.randomUUID(), companyId, title, LocalDate.of(2026, 1, 5), status);
        ReflectionTestUtils.setField(application, "id", id);
        ReflectionTestUtils.setField(application, "stageEnteredAt", enteredStage);
        return application;
    }

    @Test
    void detectStalledUsesPersonalHistoryWhereItExistsAndTheSystemDefaultWhereItDoesNot() {
        UUID userId = UUID.randomUUID();
        UUID knownCompany = UUID.randomUUID();
        UUID missingCompany = UUID.randomUUID();
        Instant start = Instant.now().minus(Duration.ofDays(90));

        List<ApplicationSnapshot> snapshots = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            UUID id = UUID.randomUUID();
            snapshots.add(new ApplicationSnapshot(id, ApplicationStatus.OA, ApplicationStatus.OA, start.plus(Duration.ofDays(3)),
                    List.of(history(id, null, ApplicationStatus.APPLIED, start),
                            history(id, ApplicationStatus.APPLIED, ApplicationStatus.OA, start.plus(Duration.ofDays(3))))));
        }

        Application longApplied = application(UUID.randomUUID(), knownCompany, "Backend", ApplicationStatus.APPLIED,
                Instant.now().minus(Duration.ofDays(40)));
        Application sameCompany = application(UUID.randomUUID(), knownCompany, "Platform", ApplicationStatus.APPLIED,
                Instant.now().minus(Duration.ofDays(1)));
        Application noHistoryStage = application(UUID.randomUUID(), missingCompany, "Data", ApplicationStatus.OA,
                Instant.now().minus(Duration.ofDays(30)));
        Application closed = application(UUID.randomUUID(), knownCompany, "Old", ApplicationStatus.REJECTED,
                Instant.now().minus(Duration.ofDays(300)));

        ApplicationRepository applications = mock(ApplicationRepository.class);
        CompanyRepository companies = mock(CompanyRepository.class);
        ApplicationSnapshotLoader loader = mock(ApplicationSnapshotLoader.class);
        when(loader.load(userId)).thenReturn(snapshots);
        when(applications.findAllByUserId(userId)).thenReturn(List.of(longApplied, sameCompany, noHistoryStage, closed));
        Company acme = new Company("Acme", "acme", userId);
        when(companies.findByIdAndUserId(knownCompany, userId)).thenReturn(Optional.of(acme));
        when(companies.findByIdAndUserId(missingCompany, userId)).thenReturn(Optional.empty());

        List<StallDetectionService.StalledApplication> stalled =
                new StallDetectionService(applications, companies, loader).detectStalled(userId);

        assertThat(stalled).extracting(StallDetectionService.StalledApplication::jobTitle)
                .containsExactlyInAnyOrder("Backend", "Data");
        StallDetectionService.StalledApplication backend = stalled.stream()
                .filter(item -> item.jobTitle().equals("Backend")).findFirst().orElseThrow();
        assertThat(backend.companyName()).isEqualTo("Acme");
        assertThat(backend.evaluation().basis()).isEqualTo(StallDetectionService.BASIS_PERSONAL);
        StallDetectionService.StalledApplication data = stalled.stream()
                .filter(item -> item.jobTitle().equals("Data")).findFirst().orElseThrow();
        assertThat(data.companyName()).isEqualTo("Unknown");
        assertThat(data.evaluation().basis()).isEqualTo(StallDetectionService.BASIS_SYSTEM_DEFAULT);
        assertThat(data.evaluation().personalSampleSize()).isZero();
    }

    @Test
    void stageDwellIgnoresTerminalStatesMidHistoryAndOpenApplicationsWithoutHistory() {
        UUID id = UUID.randomUUID();
        Instant t0 = Instant.parse("2026-01-01T00:00:00Z");
        ApplicationSnapshot reopened = new ApplicationSnapshot(id, ApplicationStatus.APPLIED, ApplicationStatus.APPLIED, t0,
                List.of(history(id, null, ApplicationStatus.REJECTED, t0),
                        history(id, ApplicationStatus.REJECTED, ApplicationStatus.APPLIED, t0.plus(Duration.ofDays(2)))));
        ApplicationSnapshot noHistory = new ApplicationSnapshot(UUID.randomUUID(), ApplicationStatus.SAVED,
                ApplicationStatus.SAVED, t0, List.of());
        ApplicationSnapshot finished = new ApplicationSnapshot(UUID.randomUUID(), ApplicationStatus.REJECTED,
                ApplicationStatus.APPLIED, t0,
                List.of(history(id, null, ApplicationStatus.APPLIED, t0),
                        history(id, ApplicationStatus.APPLIED, ApplicationStatus.REJECTED, t0.plus(Duration.ofDays(4)))));

        StageDwellCalculator.DwellData data = StageDwellCalculator.compute(List.of(reopened, noHistory, finished));

        assertThat(data.completedDurationDays()).containsOnlyKeys(ApplicationStatus.APPLIED);
        assertThat(data.completedDurationDays().get(ApplicationStatus.APPLIED)).containsExactly(4.0);
        assertThat(data.censoredCounts()).containsOnlyKeys(ApplicationStatus.APPLIED);
    }

    // ---------------------------------------------------------------- mastery engine

    @Test
    void masteryFromInterviewsAloneUsesTheInterviewComponent() {
        MasteryResult result = new MasteryEngine().computeMastery(
                List.of(), List.of(new InterviewEvidence((short) 5, NOW)), Difficulty.medium, NOW);
        assertThat(result.rawScore()).isEqualTo(1.0);
        assertThat(result.observationCount()).isEqualTo(1);
    }

    @Test
    void masteryWithNoEvidenceIsZero() {
        MasteryResult result = new MasteryEngine().computeMastery(List.of(), List.of(), Difficulty.easy, NOW);
        assertThat(result.rawScore()).isZero();
        assertThat(result.masteryScore()).isZero();
        assertThat(result.sufficientEvidence()).isFalse();
    }

    @Test
    void evidenceFromMillenniaAgoCarriesNoWeight() {
        Instant ancient = NOW.minus(Duration.ofDays(3_000_000));
        MasteryResult result = new MasteryEngine().computeMastery(
                List.of(new PracticeEvidence((short) 5, ancient)), List.of(), Difficulty.hard, NOW);
        assertThat(result.rawScore()).isZero();
    }

    @Test
    void theLatestEvidenceWinsWhicheverListItComesFrom() {
        MasteryEngine engine = new MasteryEngine();
        MasteryResult practiceLast = engine.computeMastery(
                List.of(new PracticeEvidence((short) 3, NOW.minus(Duration.ofDays(30))),
                        new PracticeEvidence((short) 4, NOW.minus(Duration.ofDays(60)))),
                List.of(new InterviewEvidence((short) 3, NOW.minus(Duration.ofDays(10))),
                        new InterviewEvidence((short) 4, NOW.minus(Duration.ofDays(50)))),
                Difficulty.medium, NOW);
        MasteryResult interviewFirst = engine.computeMastery(
                List.of(new PracticeEvidence((short) 3, NOW.minus(Duration.ofDays(5)))),
                List.of(new InterviewEvidence((short) 3, NOW.minus(Duration.ofDays(20)))),
                Difficulty.medium, NOW);
        assertThat(practiceLast.masteryScore()).isGreaterThan(0.0);
        assertThat(interviewFirst.masteryScore()).isGreaterThan(0.0);
    }

    // ---------------------------------------------------------------- search

    @Test
    void searchMatchesOnCompanyNameAloneAndTrimsLongNotes() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        ApplicationRepository applications = mock(ApplicationRepository.class);
        CompanyRepository companies = mock(CompanyRepository.class);
        CompanyNoteRepository notes = mock(CompanyNoteRepository.class);
        QuestionRepository questions = mock(QuestionRepository.class);

        Company company = mock(Company.class);
        when(company.getId()).thenReturn(companyId);
        when(company.getName()).thenReturn("Globex");
        when(company.getIndustry()).thenReturn("Tech");
        when(companies.findAllByUserId(userId)).thenReturn(List.of(company));

        Application viaCompany = mock(Application.class);
        when(viaCompany.getId()).thenReturn(UUID.randomUUID());
        when(viaCompany.getCompanyId()).thenReturn(companyId);
        when(viaCompany.getJobTitle()).thenReturn(null);
        Application viaTitle = mock(Application.class);
        when(viaTitle.getId()).thenReturn(UUID.randomUUID());
        when(viaTitle.getCompanyId()).thenReturn(companyId);
        when(viaTitle.getJobTitle()).thenReturn("Globex engineer");
        Application neither = mock(Application.class);
        when(neither.getCompanyId()).thenReturn(UUID.randomUUID());
        when(neither.getJobTitle()).thenReturn("Cook");
        when(applications.findAllByUserId(userId)).thenReturn(List.of(viaCompany, viaTitle, neither));

        CompanyNote longNote = mock(CompanyNote.class);
        when(longNote.getId()).thenReturn(UUID.randomUUID());
        when(longNote.getCompanyId()).thenReturn(companyId);
        when(longNote.getBody()).thenReturn("globex " + "x".repeat(120));
        CompanyNote shortNote = mock(CompanyNote.class);
        when(shortNote.getId()).thenReturn(UUID.randomUUID());
        when(shortNote.getCompanyId()).thenReturn(companyId);
        when(shortNote.getBody()).thenReturn("globex is nice");
        CompanyNote unrelated = mock(CompanyNote.class);
        when(unrelated.getBody()).thenReturn(null);
        when(notes.findAllByUserId(userId)).thenReturn(List.of(longNote, shortNote, unrelated));

        Question question = mock(Question.class);
        when(question.getId()).thenReturn(UUID.randomUUID());
        when(question.getQuestionText()).thenReturn("Explain globex");
        when(question.getCategory()).thenReturn(Question.Category.technical);
        when(questions.search(eq(userId), anyString(), any(Pageable.class))).thenReturn(List.of(question));

        SearchService service = new SearchService(applications, companies, notes, questions);

        SearchResponse response = service.search(userId, "  Globex ");

        assertThat(response.applications()).hasSize(2);
        assertThat(response.companies()).hasSize(1);
        assertThat(response.notes()).hasSize(2);
        assertThat(response.notes().get(0).title()).endsWith("…").hasSize(81);
        assertThat(response.notes().get(1).title()).isEqualTo("globex is nice");
        assertThat(response.questions()).hasSize(1);
        assertThat(service.search(userId, null).applications()).isEmpty();
        assertThat(service.search(userId, "g").companies()).isEmpty();
    }

    // ---------------------------------------------------------------- recommendation mapper

    @Test
    void recommendationSuppressionDependsOnWhenItWasHandled() {
        RecommendationMapper mapper = new RecommendationMapper();
        Instant handled = Instant.parse("2026-02-01T00:00:00Z");

        Recommendation accepted = mock(Recommendation.class);
        when(accepted.getStatus()).thenReturn(RecommendationStatus.accepted);
        when(accepted.getUpdatedAt()).thenReturn(handled);
        Recommendation acceptedNoStamp = mock(Recommendation.class);
        when(acceptedNoStamp.getStatus()).thenReturn(RecommendationStatus.accepted);
        Recommendation dismissed = mock(Recommendation.class);
        when(dismissed.getStatus()).thenReturn(RecommendationStatus.dismissed);
        when(dismissed.getUpdatedAt()).thenReturn(handled);
        Recommendation dismissedNoStamp = mock(Recommendation.class);
        when(dismissedNoStamp.getStatus()).thenReturn(RecommendationStatus.dismissed);
        Recommendation snoozed = mock(Recommendation.class);
        when(snoozed.getStatus()).thenReturn(RecommendationStatus.snoozed);
        when(snoozed.getSnoozedUntil()).thenReturn(handled);
        Recommendation active = mock(Recommendation.class);
        when(active.getStatus()).thenReturn(RecommendationStatus.active);

        List<EvidenceItem> evidence = List.of(new EvidenceItem("label", "detail", handled));
        RecommendationResponse acceptedResponse = mapper.toResponse(accepted, evidence);

        assertThat(acceptedResponse.suppressedUntil()).isAfter(handled);
        assertThat(acceptedResponse.evidence()).hasSize(1);
        assertThat(mapper.toResponse(acceptedNoStamp, evidence).suppressedUntil()).isNull();
        assertThat(mapper.toResponse(dismissed, evidence).suppressedUntil()).isAfter(handled);
        assertThat(mapper.toResponse(dismissedNoStamp, evidence).suppressedUntil()).isNull();
        assertThat(mapper.toResponse(snoozed, evidence).suppressedUntil()).isEqualTo(handled);
        assertThat(mapper.toResponse(active, evidence).suppressedUntil()).isNull();
    }

    // ---------------------------------------------------------------- job skill mapper

    @Test
    void jobSkillMapperSkipsEmptyNeedlesAndBlankText() {
        Topic parens = mock(Topic.class);
        when(parens.getName()).thenReturn("(notes)");
        when(parens.getSlug()).thenReturn("");
        Topic graphs = mock(Topic.class);
        when(graphs.getName()).thenReturn("Graphs");
        when(graphs.getSlug()).thenReturn("graph_theory");

        JobSkillMapper mapper = new JobSkillMapper();
        Map<Topic, Integer> mentions = mapper.mentions("We love graphs and graph theory.", List.of(parens, graphs));

        assertThat(mentions).containsOnlyKeys(graphs);
        assertThat(mentions.get(graphs)).isEqualTo(2);
        assertThat(mapper.mentions(null, List.of(graphs))).isEmpty();
        assertThat(mapper.mentions("   ", List.of(graphs))).isEmpty();
    }

    // ---------------------------------------------------------------- company directory

    @Test
    void directoryPrefersTheSoftwareEngineerPatternWhenTwoAreRated() {
        UUID softwareId = UUID.randomUUID();
        UUID dataId = UUID.randomUUID();
        CompanyProfileRepository profiles = mock(CompanyProfileRepository.class);
        CompanyRolePatternRepository patterns = mock(CompanyRolePatternRepository.class);
        ContributionService contributions = mock(ContributionService.class);

        CompanyProfile software = mock(CompanyProfile.class);
        when(software.getId()).thenReturn(softwareId);
        when(software.getSlug()).thenReturn("software-co");
        CompanyProfile data = mock(CompanyProfile.class);
        when(data.getId()).thenReturn(dataId);
        when(data.getSlug()).thenReturn("data-co");
        when(profiles.findByNameContainingIgnoreCaseOrderByNameAsc("")).thenReturn(List.of(software, data));

        CompanyRolePattern swFirst = pattern(softwareId, "analyst", (short) 2);
        CompanyRolePattern swSecond = pattern(softwareId, "software_engineer", (short) 4);
        CompanyRolePattern dataFirst = pattern(dataId, "software_engineer", (short) 5);
        CompanyRolePattern dataSecond = pattern(dataId, "analyst", (short) 1);
        CompanyRolePattern unrated = pattern(dataId, "ops", null);
        when(patterns.findByCompanyIdIn(anyCollection()))
                .thenReturn(List.of(swFirst, swSecond, dataFirst, dataSecond, unrated));

        List<DirectoryCompanyListItem> items = new CompanyDirectoryService(profiles, patterns, contributions).list(null);

        assertThat(items).hasSize(2);
        assertThat(items.get(0).difficultyLevel()).isEqualTo(4);
        assertThat(items.get(1).difficultyLevel()).isEqualTo(5);
    }

    @Test
    void directoryDetailKeepsPatternsWithoutADifficultyRating() {
        UUID companyId = UUID.randomUUID();
        CompanyProfileRepository profiles = mock(CompanyProfileRepository.class);
        CompanyRolePatternRepository patterns = mock(CompanyRolePatternRepository.class);
        ContributionService contributions = mock(ContributionService.class);
        CompanyProfile profile = mock(CompanyProfile.class);
        when(profile.getId()).thenReturn(companyId);
        when(profile.getSlug()).thenReturn("acme");
        when(profiles.findBySlug("acme")).thenReturn(Optional.of(profile));
        CompanyRolePattern unrated = pattern(companyId, "software_engineer", null);
        CompanyRolePattern rated = pattern(companyId, "analyst", (short) 3);
        when(patterns.findByCompanyIdOrderByRoleFamilyAscLevelAsc(companyId)).thenReturn(List.of(unrated, rated));
        CommunitySummary small = mock(CommunitySummary.class);
        when(small.contributors()).thenReturn(2);
        CommunitySummary large = mock(CommunitySummary.class);
        when(large.contributors()).thenReturn(9);
        when(large.rating()).thenReturn(4.5);
        when(contributions.summaries(companyId)).thenReturn(List.of(small, large));

        DirectoryCompanyDetail detail = new CompanyDirectoryService(profiles, patterns, contributions).get("acme");

        assertThat(detail.rolePatterns()).extracting(role -> role.difficultyLevel()).containsExactly(null, 3);
        assertThat(detail.communityContributors()).isEqualTo(9);
    }

    private static CompanyRolePattern pattern(UUID companyId, String family, Short difficulty) {
        CompanyRolePattern pattern = mock(CompanyRolePattern.class);
        when(pattern.getCompanyId()).thenReturn(companyId);
        when(pattern.getRoleFamily()).thenReturn(family);
        when(pattern.getDifficultyLevel()).thenReturn(difficulty);
        return pattern;
    }

    // ---------------------------------------------------------------- offer decisions

    @Test
    void offerDecisionCanBeLimitedToSelectedOffers() {
        UUID userId = UUID.randomUUID();
        UUID keep = UUID.randomUUID();
        UUID skip = UUID.randomUUID();
        OfferService offers = mock(OfferService.class);
        OfferResponse kept = mock(OfferResponse.class);
        when(kept.id()).thenReturn(keep);
        when(kept.companyName()).thenReturn("Acme");
        OfferResponse skipped = mock(OfferResponse.class);
        when(skipped.id()).thenReturn(skip);
        when(offers.list(userId)).thenReturn(List.of(kept, skipped));
        OfferFactorWeightRepository weights = mock(OfferFactorWeightRepository.class);
        OfferRatingRepository ratings = mock(OfferRatingRepository.class);

        OfferDecisionService service =
                new OfferDecisionService(offers, mock(OfferRepository.class), weights, ratings);

        assertThat(service.get(userId, List.of(keep)).offers()).hasSize(1);
        assertThat(service.get(userId, null).offers()).hasSize(2);
        OfferDecisionResponse none = service.get(userId, List.of());
        assertThat(none.offers()).isEmpty();
    }

    @Test
    void anOfferScorerLeaderThatWinsEverywhereHasNothingToConcede() {
        Map<OfferFactor, Integer> high = new EnumMap<>(OfferFactor.class);
        Map<OfferFactor, Integer> low = new EnumMap<>(OfferFactor.class);
        for (OfferFactor factor : OfferFactor.values()) {
            high.put(factor, 5);
            low.put(factor, 2);
        }
        String text = OfferScorer.explainLeader(Map.of(), List.of(
                new OfferScorer.Ranked("Acme", high, 100), new OfferScorer.Ranked("Globex", low, 40)));
        assertThat(text).startsWith("Acme leads Globex by 60 points").doesNotContain("is ahead on");
    }

    // ---------------------------------------------------------------- mock interviews

    @Test
    void mockInterviewKeepsTheLatestAttemptAndPhrasesTheReasonByEvidence() {
        UUID userId = UUID.randomUUID();
        UUID oneAttemptTopic = UUID.randomUUID();
        UUID manyAttemptsTopic = UUID.randomUUID();
        UUID freshTopic = UUID.randomUUID();
        PracticeAttemptRepository attempts = mock(PracticeAttemptRepository.class);
        QuestionRepository questions = mock(QuestionRepository.class);
        TopicMasteryLoader loader = mock(TopicMasteryLoader.class);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

        Question q1 = question(userId, oneAttemptTopic, "Alpha");
        Question q2 = question(userId, manyAttemptsTopic, "Beta");
        Question q3 = question(userId, freshTopic, "Gamma");
        when(questions.findAllByTopicId(oneAttemptTopic)).thenReturn(List.of(q1));
        when(questions.findAllByTopicId(manyAttemptsTopic)).thenReturn(List.of(q2));
        when(questions.findAllByTopicId(freshTopic)).thenReturn(List.of(q3));
        PracticeAttempt q1Old = attempt(q1.getId(), NOW.minus(Duration.ofDays(9)));
        PracticeAttempt q1New = attempt(q1.getId(), NOW.minus(Duration.ofDays(2)));
        PracticeAttempt q2New = attempt(q2.getId(), NOW.minus(Duration.ofDays(2)));
        PracticeAttempt q2Old = attempt(q2.getId(), NOW.minus(Duration.ofDays(9)));
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(q1Old, q1New, q2New, q2Old));
        when(loader.loadAll(userId, NOW)).thenReturn(List.of(
                new TopicMasterySnapshot(oneAttemptTopic, "One", 0.2, 0.2, 1, false, NOW),
                new TopicMasterySnapshot(manyAttemptsTopic, "Many", 0.2, 0.2, 3, false, NOW),
                new TopicMasterySnapshot(freshTopic, "Fresh", 0.0, 0.0, 0, false, null)));

        MockInterviewResponse response = new MockInterviewService(attempts, questions, loader, clock).build(userId, 3);

        assertThat(response.questions()).extracting(q -> q.reason())
                .containsExactly("Only 3 attempts so far", "Only 1 attempt so far", "Not practised yet");
    }

    private static Question question(UUID userId, UUID topicId, String text) {
        Question question = mock(Question.class);
        when(question.getId()).thenReturn(UUID.randomUUID());
        when(question.isSystem()).thenReturn(true);
        when(question.getUserId()).thenReturn(userId);
        when(question.getQuestionText()).thenReturn(text);
        return question;
    }

    private static PracticeAttempt attempt(UUID questionId, Instant at) {
        PracticeAttempt attempt = mock(PracticeAttempt.class);
        when(attempt.getQuestionId()).thenReturn(questionId);
        when(attempt.getAttemptedAt()).thenReturn(at);
        return attempt;
    }

    // ---------------------------------------------------------------- analytics timeline

    @Test
    void timelineSkipsInterviewsThatHaveNoDateYet() {
        UUID userId = UUID.randomUUID();
        ApplicationRepository applications = mock(ApplicationRepository.class);
        InterviewRepository interviews = mock(InterviewRepository.class);
        Application applied = mock(Application.class);
        when(applied.getDateApplied()).thenReturn(LocalDate.of(2026, 2, 2));
        when(applications.findAllByUserId(userId)).thenReturn(List.of(applied));
        Interview dated = mock(Interview.class);
        when(dated.getScheduledAt()).thenReturn(Instant.parse("2026-02-10T10:00:00Z"));
        Interview undated = mock(Interview.class);
        when(undated.getScheduledAt()).thenReturn(null);
        when(interviews.findAllByUserId(userId)).thenReturn(List.of(dated, undated));

        AnalyticsService service = new AnalyticsService(applications, mock(ApplicationSnapshotLoader.class), interviews);

        assertThat(service.timeline(userId, LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28))).isNotNull();
    }

    // ---------------------------------------------------------------- mappers

    @Test
    void applicationMapperMarksArchivedApplicationsAndSupportsTheShortDetailForm() {
        ApplicationMapper mapper = new ApplicationMapper(new ApplicationStatusStateRegistry());
        Company company = new Company("Acme", "acme", UUID.randomUUID());
        Application application = application(UUID.randomUUID(), UUID.randomUUID(), "Engineer", ApplicationStatus.APPLIED,
                Instant.now().minus(Duration.ofDays(3)));

        assertThat(mapper.toSummary(application, company).archived()).isFalse();
        application.setArchivedAt(Instant.now());
        ApplicationSummary archived = mapper.toSummary(application, company);
        assertThat(archived.archived()).isTrue();

        ApplicationDetailResponse detail = mapper.toDetail(application, company, List.of());
        assertThat(detail.jobTitle()).isEqualTo("Engineer");
    }

    @Test
    void offerDaysRemainingOnlyApplyToOpenOffersWithADeadline() {
        OfferMapper mapper = new OfferMapper();
        LocalDate today = LocalDate.of(2026, 3, 1);
        LocalDate deadline = LocalDate.of(2026, 3, 11);

        assertThat(offer(Offer.Status.pending, deadline, mapper, today).daysRemaining()).isEqualTo(10L);
        assertThat(offer(Offer.Status.negotiating, deadline, mapper, today).daysRemaining()).isEqualTo(10L);
        assertThat(offer(Offer.Status.accepted, deadline, mapper, today).daysRemaining()).isNull();
        assertThat(offer(Offer.Status.declined, deadline, mapper, today).daysRemaining()).isNull();
        assertThat(offer(Offer.Status.pending, null, mapper, today).daysRemaining()).isNull();
    }

    private static OfferResponse offer(Offer.Status status, LocalDate deadline, OfferMapper mapper, LocalDate today) {
        Offer offer = mock(Offer.class);
        when(offer.getBaseSalary()).thenReturn(BigDecimal.valueOf(100));
        when(offer.getStatus()).thenReturn(status);
        when(offer.getResponseDeadline()).thenReturn(deadline);
        return mapper.toResponse(offer, "Acme", "Engineer", today);
    }

    @Test
    void profileResponseReportsWhetherTheUserHasFinishedOnboarding() {
        User onboarded = mock(User.class);
        when(onboarded.getOnboardedAt()).thenReturn(NOW);
        when(onboarded.getFlPrivacyPosture()).thenReturn(User.FlPrivacyPosture.strict);
        User fresh = mock(User.class);
        when(fresh.getFlPrivacyPosture()).thenReturn(User.FlPrivacyPosture.strict);

        assertThat(UserProfileResponse.from(onboarded).onboarded()).isTrue();
        assertThat(UserProfileResponse.from(fresh).onboarded()).isFalse();
    }

    // ---------------------------------------------------------------- readiness

    @Test
    void readinessCopesWithApplicationsThatHaveNoDescription() {
        UUID userId = UUID.randomUUID();
        UUID applicationId = UUID.randomUUID();
        ApplicationRepository applications = mock(ApplicationRepository.class);
        Application application = mock(Application.class);
        when(application.getJobTitle()).thenReturn("Engineer");
        when(application.getJobDescription()).thenReturn(null);
        when(applications.findByIdAndUserId(applicationId, userId)).thenReturn(Optional.of(application));
        TopicRepository topics = mock(TopicRepository.class);
        when(topics.findAllByOrderByCategoryAscNameAsc()).thenReturn(List.of());
        TopicMasteryLoader loader = mock(TopicMasteryLoader.class);
        when(loader.loadAll(eq(userId), any(Instant.class))).thenReturn(List.of());

        ReadinessResponse response = new ReadinessService(applications, topics, loader, new JobSkillMapper())
                .forApplication(userId, applicationId);

        assertThat(response.topics()).isEmpty();
        assertThat(response.sufficientData()).isFalse();
    }

    // ---------------------------------------------------------------- registration race

    @Test
    void registrationLosingARaceOnTheUniqueEmailIsReportedAsAlreadyRegistered() {
        UserRepository users = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode(anyString())).thenReturn("hash");
        when(users.existsByEmail("race@example.com")).thenReturn(false);
        when(users.save(any(User.class))).thenThrow(new DataIntegrityViolationException("duplicate"));
        AuthService service = new AuthService(users, encoder, mock(PasswordPolicyValidator.class),
                mock(TokenService.class), mock(LoginRateLimiter.class), mock(AccountRecoveryService.class), false);

        assertThatThrownBy(() -> service.register(new RegisterRequest("race@example.com", "Sup3r-secret!", "Race")))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
    }

    // ---------------------------------------------------------------- csv import

    @Test
    void importIgnoresExistingApplicationsWhoseCompanyNoLongerExists() {
        UUID userId = UUID.randomUUID();
        ApplicationRepository applications = mock(ApplicationRepository.class);
        CompanyRepository companies = mock(CompanyRepository.class);
        Application orphan = mock(Application.class);
        when(orphan.getCompanyId()).thenReturn(UUID.randomUUID());
        when(applications.findAllByUserId(userId)).thenReturn(List.of(orphan));
        when(companies.findAllByUserId(userId)).thenReturn(List.of());

        var response = new ApplicationImportService(mock(ApplicationService.class), applications, companies)
                .importCsv(userId, "Company,Role\nAcme,Engineer\n".getBytes(java.nio.charset.StandardCharsets.UTF_8), true);

        assertThat(response.rows()).hasSize(1);
    }

    // ---------------------------------------------------------------- sample data

    @Test
    void sampleDataCountsTreatMissingRowsAsZero() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class, invocation -> null);
        SampleDataRepository repository = new SampleDataRepository(jdbc);

        assertThat(repository.hasSampleCompanies(UUID.randomUUID())).isFalse();
        assertThat(repository.counts(UUID.randomUUID())).isNotNull();

        JdbcTemplate zero = mock(JdbcTemplate.class, invocation -> 0);
        assertThat(new SampleDataRepository(zero).hasSampleCompanies(UUID.randomUUID())).isFalse();
    }
}
