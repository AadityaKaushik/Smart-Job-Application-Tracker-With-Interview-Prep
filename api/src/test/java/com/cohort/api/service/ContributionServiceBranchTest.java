package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.CommunitySummary;
import com.cohort.api.dto.ContributionResponse;
import com.cohort.api.dto.ContributionRoundInput;
import com.cohort.api.dto.CreateContributionRequest;
import com.cohort.api.entity.CompanyProfile;
import com.cohort.api.entity.ExperienceContribution;
import com.cohort.api.entity.ExperienceContribution.Level;
import com.cohort.api.entity.ExperienceContribution.Outcome;
import com.cohort.api.entity.ExperienceContribution.RoundType;
import com.cohort.api.exception.CompanyNotFoundException;
import com.cohort.api.exception.ContributionNotFoundException;
import com.cohort.api.exception.DuplicateContributionException;
import com.cohort.api.exception.InvalidContributionException;
import com.cohort.api.repository.CompanyProfileRepository;
import com.cohort.api.repository.ExperienceContributionRepository;
import java.lang.reflect.Field;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.dao.DataIntegrityViolationException;

/** White-box tests for every branch of {@link ContributionService}. */
class ContributionServiceBranchTest {
    private CompanyProfileRepository profiles;
    private ExperienceContributionRepository contributions;
    private ContributionService service;

    private final UUID userId = UUID.randomUUID();
    private final int thisYear = LocalDate.now(ZoneOffset.UTC).getYear();
    private CompanyProfile acme;

    @BeforeEach
    void setUp() {
        profiles = mock(CompanyProfileRepository.class);
        contributions = mock(ExperienceContributionRepository.class);
        service = new ContributionService(profiles, contributions, "test-salt");
        acme = CompanyProfile.stub("Acme", "acme", LocalDate.now());
        when(profiles.findBySlug("acme")).thenReturn(Optional.of(acme));
        when(contributions.saveAndFlush(any(ExperienceContribution.class))).thenAnswer(invocation -> {
            ExperienceContribution saved = invocation.getArgument(0);
            set(saved, "id", UUID.randomUUID());
            set(saved, "createdAt", Instant.now());
            return saved;
        });
    }

    private CreateContributionRequest request(String slug, String name, int year, List<ContributionRoundInput> rounds, String tip) {
        return new CreateContributionRequest(slug, name, "software_engineer", Level.fresher, year, rounds, 3, 4, Outcome.offer, tip);
    }

    private List<ContributionRoundInput> oneRound() {
        return List.of(new ContributionRoundInput(RoundType.coding, 4));
    }

    // --- create ---------------------------------------------------------------------------------------------------

    @Test
    void createStoresATrimmedTipForAKnownCompany() {
        ContributionResponse response = service.create(userId, request(" acme ", null, thisYear, oneRound(), "  Practise graphs  "));

        ArgumentCaptor<ExperienceContribution> saved = ArgumentCaptor.forClass(ExperienceContribution.class);
        verify(contributions).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getTip()).isEqualTo("Practise graphs");
        assertThat(saved.getValue().getContributorHash()).isEqualTo(service.contributorHash(userId, acme.getId()));
        assertThat(response.companyName()).isEqualTo("Acme");
    }

    @Test
    void aMissingOrBlankTipIsStoredAsNull() {
        service.create(userId, request("acme", null, thisYear, oneRound(), null));
        service.create(userId, request("acme", null, thisYear - 1, oneRound(), "   "));

        ArgumentCaptor<ExperienceContribution> saved = ArgumentCaptor.forClass(ExperienceContribution.class);
        verify(contributions, org.mockito.Mockito.times(2)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(ExperienceContribution::getTip).containsOnlyNulls();
    }

    @Test
    void theYearMustBeRecentButNotInTheFuture() {
        assertThatThrownBy(() -> service.create(userId, request("acme", null, thisYear + 1, oneRound(), null)))
                .isInstanceOf(InvalidContributionException.class);
        assertThatThrownBy(() -> service.create(userId, request("acme", null, thisYear - 11, oneRound(), null)))
                .isInstanceOf(InvalidContributionException.class);
        assertThat(service.create(userId, request("acme", null, thisYear - 10, oneRound(), null))).isNotNull();
    }

    @Test
    void eachRoundTypeCanBeListedOnlyOnce() {
        List<ContributionRoundInput> twice = List.of(new ContributionRoundInput(RoundType.coding, 3), new ContributionRoundInput(RoundType.coding, 4));

        assertThatThrownBy(() -> service.create(userId, request("acme", null, thisYear, twice, null)))
                .isInstanceOf(InvalidContributionException.class).hasMessageContaining("once");
    }

    @Test
    void aSecondContributionForTheSameCompanyRoleAndYearIsRejected() {
        when(contributions.existsByCompanyIdAndRoleFamilyAndContributorHashAndYear(any(), anyString(), anyString(), anyInt())).thenReturn(true);

        assertThatThrownBy(() -> service.create(userId, request("acme", null, thisYear, oneRound(), null)))
                .isInstanceOf(DuplicateContributionException.class);
    }

    @Test
    void aRaceOnTheUniqueConstraintIsReportedAsADuplicate() {
        when(contributions.saveAndFlush(any(ExperienceContribution.class))).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> service.create(userId, request("acme", null, thisYear, oneRound(), null)))
                .isInstanceOf(DuplicateContributionException.class);
    }

    // --- resolving the company ------------------------------------------------------------------------------------

    @Test
    void anUnknownSlugIsNotFound() {
        when(profiles.findBySlug("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(userId, request("nope", null, thisYear, oneRound(), null)))
                .isInstanceOf(CompanyNotFoundException.class);
    }

    @Test
    void withNeitherASlugNorANameTheCompanyIsRequired() {
        assertThatThrownBy(() -> service.create(userId, request(null, null, thisYear, oneRound(), null)))
                .isInstanceOf(InvalidContributionException.class);
        assertThatThrownBy(() -> service.create(userId, request("  ", "   ", thisYear, oneRound(), null)))
                .isInstanceOf(InvalidContributionException.class).hasMessageContaining("company");
    }

    @Test
    void aTypedNameMatchesAnExistingProfileBeforeCreatingAStub() {
        when(profiles.findFirstByNameIgnoreCase("Acme")).thenReturn(Optional.of(acme));

        service.create(userId, request(null, "  Acme  ", thisYear, oneRound(), null));

        verify(profiles, org.mockito.Mockito.never()).save(any(CompanyProfile.class));
    }

    @Test
    void aTypedNameFallsBackToTheSlugThenToANewStub() {
        when(profiles.findFirstByNameIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(profiles.findBySlug("acme-corp")).thenReturn(Optional.of(acme));
        service.create(userId, request(null, "Acme  Corp", thisYear, oneRound(), null));

        when(profiles.findBySlug("brand-new")).thenReturn(Optional.empty());
        when(profiles.save(any(CompanyProfile.class))).thenAnswer(invocation -> invocation.getArgument(0));
        service.create(userId, request(null, "Brand New", thisYear, oneRound(), null));

        ArgumentCaptor<CompanyProfile> created = ArgumentCaptor.forClass(CompanyProfile.class);
        verify(profiles).save(created.capture());
        assertThat(created.getValue().getSlug()).isEqualTo("brand-new");
    }

    @Test
    void aNameWithNoLettersGetsAnIdBasedSlug() {
        when(profiles.findFirstByNameIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(profiles.findBySlug(anyString())).thenReturn(Optional.empty());
        when(profiles.save(any(CompanyProfile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.create(userId, request(null, "!!!", thisYear, oneRound(), null));

        ArgumentCaptor<CompanyProfile> created = ArgumentCaptor.forClass(CompanyProfile.class);
        verify(profiles).save(created.capture());
        assertThat(created.getValue().getSlug()).startsWith("company-");
    }

    // --- mine / withdraw ------------------------------------------------------------------------------------------

    private ExperienceContribution contribution(CompanyProfile company, String roleFamily, String hashOwner, Instant createdAt,
                                                String outcome, String tip, int round) {
        String hash = hashOwner == null ? "other-hash" : service.contributorHash(userId, company.getId());
        ExperienceContribution row = new ExperienceContribution(company.getId(), hash, roleFamily, Level.fresher, thisYear,
                List.of(Map.of("round_type", RoundType.coding.name(), "difficulty", round)), round, round,
                Outcome.valueOf(outcome), tip);
        set(row, "id", UUID.randomUUID());
        set(row, "createdAt", createdAt);
        return row;
    }

    @Test
    void mineListsTheUsersContributionsNewestFirst() {
        CompanyProfile globex = CompanyProfile.stub("Globex", "globex", LocalDate.now());
        when(profiles.findAll()).thenReturn(List.of(acme, globex));
        ExperienceContribution older = contribution(acme, "software_engineer", "me", Instant.parse("2026-01-01T00:00:00Z"), "offer", null, 3);
        ExperienceContribution newer = contribution(globex, "software_engineer", "me", Instant.parse("2026-02-01T00:00:00Z"), "offer", null, 3);
        when(contributions.findByContributorHashIn(any())).thenReturn(List.of(older, newer));

        List<ContributionResponse> mine = service.mine(userId);

        assertThat(mine).extracting(ContributionResponse::companyName).containsExactly("Globex", "Acme");
    }

    @Test
    void withdrawRemovesOnlyTheCallersOwnContribution() {
        ExperienceContribution mine = contribution(acme, "software_engineer", "me", Instant.now(), "offer", null, 3);
        ExperienceContribution theirs = contribution(acme, "software_engineer", null, Instant.now(), "offer", null, 3);
        when(contributions.findById(mine.getId())).thenReturn(Optional.of(mine));
        when(contributions.findById(theirs.getId())).thenReturn(Optional.of(theirs));

        service.withdraw(userId, mine.getId());
        verify(contributions).delete(mine);

        assertThatThrownBy(() -> service.withdraw(userId, theirs.getId())).isInstanceOf(ContributionNotFoundException.class);
        assertThatThrownBy(() -> service.withdraw(userId, UUID.randomUUID())).isInstanceOf(ContributionNotFoundException.class);
    }

    // --- community summaries --------------------------------------------------------------------------------------

    @Test
    void aSmallGroupOfContributorsIsNotSummarised() {
        when(contributions.findByCompanyId(acme.getId())).thenReturn(List.of(
                contribution(acme, "software_engineer", null, Instant.now(), "offer", "tip", 3)));

        CommunitySummary summary = service.summaries(acme.getId()).get(0);

        assertThat(summary.contributors()).isEqualTo(1);
        assertThat(summary.rating()).isNull();
        assertThat(summary.commonRounds()).isEmpty();
    }

    @Test
    void enoughContributorsProduceAveragesRoundSharesOutcomesAndTips() {
        List<ExperienceContribution> rows = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ExperienceContribution row = new ExperienceContribution(acme.getId(), "hash-" + i, "software_engineer", Level.fresher,
                    thisYear, List.of(Map.of("round_type", "coding", "difficulty", 2 + i % 3),
                            Map.of("round_type", "hr", "difficulty", 1)),
                    3, 4, i < 3 ? Outcome.offer : Outcome.rejected, i % 2 == 0 ? "Tip " + (char) ('b' + i) : null);
            rows.add(row);
        }
        rows.add(new ExperienceContribution(acme.getId(), "hash-x", "data_scientist", Level.fresher, thisYear, List.of(Map.of("round_type", "coding", "difficulty", 5)),
                5, 5, Outcome.pending, null));
        when(contributions.findByCompanyId(acme.getId())).thenReturn(rows);

        List<CommunitySummary> summaries = service.summaries(acme.getId());

        assertThat(summaries).extracting(CommunitySummary::roleFamily).containsExactly("data_scientist", "software_engineer");
        CommunitySummary engineers = summaries.get(1);
        assertThat(engineers.contributors()).isEqualTo(5);
        assertThat(engineers.rating()).isEqualTo(4.0);
        assertThat(engineers.commonRounds()).extracting(CommunitySummary.RoundShare::roundType).containsExactly("coding", "hr");
        assertThat(engineers.outcomes()).containsEntry("offer", 60).containsEntry("rejected", 40);
        assertThat(engineers.tips()).hasSize(3);
    }

    // --- the hash -------------------------------------------------------------------------------------------------

    @Test
    void theHashIsStableForAUserAndCompanyAndDiffersBetweenUsers() {
        UUID company = UUID.randomUUID();

        assertThat(service.contributorHash(userId, company)).isEqualTo(service.contributorHash(userId, company));
        assertThat(service.contributorHash(userId, company)).isNotEqualTo(service.contributorHash(UUID.randomUUID(), company));
    }

    @Test
    void aMissingHmacAlgorithmFailsLoudly() {
        try (MockedStatic<Mac> mac = mockStatic(Mac.class)) {
            mac.when(() -> Mac.getInstance("HmacSHA256")).thenThrow(new NoSuchAlgorithmException("gone"));

            assertThatThrownBy(() -> service.contributorHash(userId, UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
        }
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
