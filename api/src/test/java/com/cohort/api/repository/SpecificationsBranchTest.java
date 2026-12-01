package com.cohort.api.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

import com.cohort.api.dto.ApplicationSearchCriteria;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Difficulty;
import com.cohort.api.entity.InterviewRoundType;
import com.cohort.api.entity.Question;
import com.cohort.api.repository.specification.ApplicationSpecifications;
import com.cohort.api.repository.specification.InterviewSpecifications;
import com.cohort.api.repository.specification.QuestionSpecifications;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;

/** A filter left out of a search contributes no condition; a filter that is given does. */
class SpecificationsBranchTest {
    private final UUID user = UUID.randomUUID();

    @SuppressWarnings("unchecked")
    private <T> Predicate predicate(Specification<T> specification) {
        Root<T> root = mock(Root.class, RETURNS_DEEP_STUBS);
        CriteriaQuery<Object> query = mock(CriteriaQuery.class, RETURNS_DEEP_STUBS);
        CriteriaBuilder builder = mock(CriteriaBuilder.class, RETURNS_DEEP_STUBS);
        return specification.toPredicate(root, query, builder);
    }

    @Test
    void applicationFiltersAreSkippedWhenEmptyAndAppliedWhenGiven() {
        assertThat(predicate(ApplicationSpecifications.hasStage(null))).isNull();
        assertThat(predicate(ApplicationSpecifications.hasStage(ApplicationStatus.OA))).isNotNull();
        assertThat(predicate(ApplicationSpecifications.hasStatus(ApplicationStatus.OA))).isNotNull();
        assertThat(predicate(ApplicationSpecifications.hasPriority(Application.Priority.high))).isNotNull();
        assertThat(predicate(ApplicationSpecifications.hasWorkMode(Application.WorkMode.remote))).isNotNull();
        assertThat(predicate(ApplicationSpecifications.keywordMatches(user, null))).isNull();
        assertThat(predicate(ApplicationSpecifications.keywordMatches(user, "  "))).isNull();
        assertThat(predicate(ApplicationSpecifications.keywordMatches(user, " Acme "))).isNotNull();
        assertThat(predicate(ApplicationSpecifications.hasTag(user, null))).isNull();
        assertThat(predicate(ApplicationSpecifications.hasTag(user, " "))).isNull();
        assertThat(predicate(ApplicationSpecifications.hasTag(user, "Dream"))).isNotNull();
    }

    @Test
    void theDateRangeCanBeOpenAtEitherEnd() {
        LocalDate from = LocalDate.of(2026, 1, 1);
        LocalDate to = LocalDate.of(2026, 6, 1);

        assertThat(predicate(ApplicationSpecifications.dateAppliedBetween(null, null))).isNull();
        assertThat(predicate(ApplicationSpecifications.dateAppliedBetween(from, to))).isNotNull();
        assertThat(predicate(ApplicationSpecifications.dateAppliedBetween(from, null))).isNotNull();
        assertThat(predicate(ApplicationSpecifications.dateAppliedBetween(null, to))).isNotNull();
    }

    @Test
    void combiningCriteriaBuildsOneSpecification() {
        assertThat(ApplicationSpecifications.combine(user, ApplicationSearchCriteria.EMPTY)).isNotNull();
        assertThat(ApplicationSpecifications.combine(user, new ApplicationSearchCriteria(ApplicationStatus.OA, ApplicationStatus.OA,
                Application.Priority.low, Application.WorkMode.hybrid, "tag", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1), "q"))).isNotNull();
    }

    @Test
    void interviewFiltersAreSkippedWhenEmptyAndAppliedWhenGiven() {
        assertThat(predicate(InterviewSpecifications.ownedBy(user))).isNotNull();
        assertThat(predicate(InterviewSpecifications.forApplication(null))).isNull();
        assertThat(predicate(InterviewSpecifications.forApplication(UUID.randomUUID()))).isNotNull();
        assertThat(predicate(InterviewSpecifications.hasRoundType(null))).isNull();
        assertThat(predicate(InterviewSpecifications.hasRoundType(InterviewRoundType.HR))).isNotNull();
        assertThat(predicate(InterviewSpecifications.isUpcoming(null))).isNull();
        assertThat(predicate(InterviewSpecifications.isUpcoming(true))).isNotNull();
        assertThat(predicate(InterviewSpecifications.isUpcoming(false))).isNotNull();
        assertThat(InterviewSpecifications.combine(user, null, null, null)).isNotNull();
    }

    @Test
    void questionFiltersAreSkippedWhenEmptyAndAppliedWhenGiven() {
        assertThat(predicate(QuestionSpecifications.textMatches(null))).isNull();
        assertThat(predicate(QuestionSpecifications.textMatches("  "))).isNull();
        assertThat(predicate(QuestionSpecifications.textMatches("Graphs"))).isNotNull();
        assertThat(predicate(QuestionSpecifications.visibleTo(user))).isNotNull();
        assertThat(predicate(QuestionSpecifications.hasCategory(Question.Category.dsa))).isNotNull();
        assertThat(predicate(QuestionSpecifications.hasTopic(UUID.randomUUID()))).isNotNull();
        assertThat(predicate(QuestionSpecifications.hasDifficulty(Difficulty.hard))).isNotNull();
        assertThat(predicate(QuestionSpecifications.isSystem(true))).isNotNull();
        assertThat(QuestionSpecifications.combine(user, null, null, null, null, null)).isNotNull();
    }
}
