package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.ApplicationSearchCriteria;
import com.cohort.api.dto.ChangeStatusRequest;
import com.cohort.api.dto.CreateApplicationRequest;
import com.cohort.api.dto.UpdateApplicationRequest;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.ApplicationStatusHistory;
import com.cohort.api.entity.Company;
import com.cohort.api.exception.ApplicationNotFoundException;
import com.cohort.api.exception.InvalidStatusTransitionException;
import com.cohort.api.exception.ResumeNotFoundException;
import com.cohort.api.mapper.ApplicationMapper;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.ApplicationStatusHistoryRepository;
import com.cohort.api.repository.CompanyRepository;
import com.cohort.api.repository.InterviewRepository;
import com.cohort.api.repository.ResumeRepository;
import com.cohort.api.service.application.state.ApplicationStatusStateRegistry;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/** White-box tests for every branch of {@link ApplicationService}. */
class ApplicationServiceBranchTest {
    private ApplicationRepository applications;
    private CompanyRepository companies;
    private ApplicationStatusHistoryRepository history;
    private InterviewRepository interviews;
    private ResumeRepository resumes;
    private ApplicationMapper mapper;
    private ApplicationService service;

    private final UUID userId = UUID.randomUUID();
    private Company company;
    private Application application;

    @BeforeEach
    void setUp() {
        applications = mock(ApplicationRepository.class);
        companies = mock(CompanyRepository.class);
        history = mock(ApplicationStatusHistoryRepository.class);
        interviews = mock(InterviewRepository.class);
        resumes = mock(ResumeRepository.class);
        mapper = mock(ApplicationMapper.class);
        service = new ApplicationService(applications, companies, history, new ApplicationStatusStateRegistry(),
                interviews, resumes, mapper);

        company = new Company("Acme", "acme", userId);
        set(company, "id", UUID.randomUUID());
        application = new Application(userId, company.getId(), "Engineer", LocalDate.of(2026, 1, 10), ApplicationStatus.APPLIED);
        set(application, "id", UUID.randomUUID());

        when(applications.findByIdAndUserId(application.getId(), userId)).thenReturn(Optional.of(application));
        when(companies.findByIdAndUserId(company.getId(), userId)).thenReturn(Optional.of(company));
        when(companies.findByUserIdAndNormalizedName(userId, "acme")).thenReturn(Optional.of(company));
        when(applications.save(any(Application.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(history.save(any(ApplicationStatusHistory.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private CreateApplicationRequest createRequest(String companyName, Boolean referral) {
        return new CreateApplicationRequest(companyName, "Engineer", "JD", "https://jobs.example.com", "Pune",
                Application.WorkMode.hybrid, Application.JobType.full_time, new BigDecimal("10"), new BigDecimal("20"),
                "INR", LocalDate.of(2026, 1, 10), ApplicationStatus.SAVED, Application.Priority.high, "Referral", referral,
                LocalDate.of(2026, 2, 1), "Rita", "rita@example.com", "Notes", "Cover");
    }

    // --- create ---------------------------------------------------------------------------------------------------

    @Test
    void createCopiesEveryOptionalFieldAndRecordsTheFirstHistoryEntry() {
        service.create(userId, createRequest("  Acme ", true));

        ArgumentCaptor<Application> saved = ArgumentCaptor.forClass(Application.class);
        verify(applications).save(saved.capture());
        Application created = saved.getValue();
        assertThat(created.isReferral()).isTrue();
        assertThat(created.getLocation()).isEqualTo("Pune");
        assertThat(created.getRecruiterEmail()).isEqualTo("rita@example.com");
        verify(history).save(any(ApplicationStatusHistory.class));
    }

    @Test
    void createWithoutAReferralFlagLeavesTheDefault() {
        service.create(userId, createRequest("Acme", null));

        ArgumentCaptor<Application> saved = ArgumentCaptor.forClass(Application.class);
        verify(applications).save(saved.capture());
        assertThat(saved.getValue().isReferral()).isFalse();
    }

    @Test
    void createMakesANewCompanyWhenNoneMatches() {
        when(companies.findByUserIdAndNormalizedName(userId, "newco")).thenReturn(Optional.empty());
        when(companies.save(any(Company.class))).thenAnswer(invocation -> {
            Company created = invocation.getArgument(0);
            set(created, "id", UUID.randomUUID());
            return created;
        });

        service.create(userId, createRequest("NewCo", false));

        ArgumentCaptor<Company> saved = ArgumentCaptor.forClass(Company.class);
        verify(companies).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("NewCo");
    }

    @Test
    void createRecoversWhenAnotherRequestCreatesTheSameCompanyFirst() {
        when(companies.findByUserIdAndNormalizedName(userId, "racing"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(company));
        when(companies.save(any(Company.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

        service.create(userId, createRequest("Racing", false));

        verify(applications).save(any(Application.class));
    }

    @Test
    void createRethrowsWhenTheCompanyStillCannotBeFound() {
        DataIntegrityViolationException race = new DataIntegrityViolationException("duplicate");
        when(companies.findByUserIdAndNormalizedName(userId, "ghost")).thenReturn(Optional.empty());
        when(companies.save(any(Company.class))).thenThrow(race);

        assertThatThrownBy(() -> service.create(userId, createRequest("Ghost", false))).isSameAs(race);
    }

    // --- list / getById -------------------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private Sort sortFor(String sort, String direction) {
        when(applications.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 5), 0));
        service.list(userId, ApplicationSearchCriteria.EMPTY, 0, 5, sort, direction);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(applications, org.mockito.Mockito.atLeastOnce()).findAll(any(Specification.class), captor.capture());
        return captor.getValue().getSort();
    }

    @Test
    void listSortsByAnAllowListedColumn() {
        assertThat(sortFor("status", "asc").getOrderFor("status").getDirection()).isEqualTo(Sort.Direction.ASC);
        assertThat(sortFor("priority", "desc").getOrderFor("priority").getDirection()).isEqualTo(Sort.Direction.DESC);
        // more days in stage means an older stage-entered date, so the direction is inverted
        assertThat(sortFor("days_in_stage", "desc").getOrderFor("stageEnteredAt").getDirection()).isEqualTo(Sort.Direction.ASC);
        assertThat(sortFor("days_in_stage", "asc").getOrderFor("stageEnteredAt").getDirection()).isEqualTo(Sort.Direction.DESC);
        assertThat(sortFor("unknown", null).getOrderFor("dateApplied").getDirection()).isEqualTo(Sort.Direction.DESC);
        assertThat(sortFor(null, "ASC").getOrderFor("dateApplied").getDirection()).isEqualTo(Sort.Direction.ASC);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listMapsEachApplicationWithItsCompany() {
        when(applications.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(application), PageRequest.of(0, 5), 1));

        assertThat(service.list(userId, ApplicationSearchCriteria.EMPTY, 0, 5, null, null).total()).isEqualTo(1);
        verify(mapper).toSummary(application, company);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listFailsLoudlyIfAnApplicationPointsAtAnUnownedCompany() {
        Application stray = new Application(userId, UUID.randomUUID(), "X", LocalDate.now(), ApplicationStatus.SAVED);
        when(applications.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(stray), PageRequest.of(0, 5), 1));

        assertThatThrownBy(() -> service.list(userId, ApplicationSearchCriteria.EMPTY, 0, 5, null, null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void getByIdAssemblesTheDetailOrThrows() {
        service.getById(userId, application.getId());
        verify(mapper).toDetail(any(Application.class), any(Company.class), any(), any());

        assertThatThrownBy(() -> service.getById(userId, UUID.randomUUID())).isInstanceOf(ApplicationNotFoundException.class);
    }

    // --- update ---------------------------------------------------------------------------------------------------

    @Test
    void updateAppliesEveryProvidedField() {
        UUID newCompanyId = UUID.randomUUID();
        Company other = new Company("Globex", "globex", userId);
        set(other, "id", newCompanyId);
        when(companies.findByUserIdAndNormalizedName(userId, "globex")).thenReturn(Optional.of(other));
        when(companies.findByIdAndUserId(newCompanyId, userId)).thenReturn(Optional.of(other));

        UpdateApplicationRequest request = new UpdateApplicationRequest("Globex", "Staff Engineer", "New JD",
                "https://jobs.example.com/2", "Remote", Application.WorkMode.remote, Application.JobType.contract,
                new BigDecimal("1"), new BigDecimal("2"), "usd", LocalDate.of(2026, 2, 2), Application.Priority.low,
                "Board", true, LocalDate.of(2026, 3, 3), "Sam", "sam@example.com", "More notes", "New cover");

        service.update(userId, application.getId(), request);

        assertThat(application.getCompanyId()).isEqualTo(newCompanyId);
        assertThat(application.getJobTitle()).isEqualTo("Staff Engineer");
        assertThat(application.getJobDescription()).isEqualTo("New JD");
        assertThat(application.getJobUrl()).isEqualTo("https://jobs.example.com/2");
        assertThat(application.getLocation()).isEqualTo("Remote");
        assertThat(application.getWorkMode()).isEqualTo(Application.WorkMode.remote);
        assertThat(application.getJobType()).isEqualTo(Application.JobType.contract);
        assertThat(application.getSalaryMin()).isEqualByComparingTo("1");
        assertThat(application.getSalaryMax()).isEqualByComparingTo("2");
        assertThat(application.getSalaryCurrency()).isEqualTo("USD");
        assertThat(application.getDateApplied()).isEqualTo(LocalDate.of(2026, 2, 2));
        assertThat(application.getPriority()).isEqualTo(Application.Priority.low);
        assertThat(application.getSource()).isEqualTo("Board");
        assertThat(application.isReferral()).isTrue();
        assertThat(application.getDeadline()).isEqualTo(LocalDate.of(2026, 3, 3));
        assertThat(application.getRecruiterName()).isEqualTo("Sam");
        assertThat(application.getRecruiterEmail()).isEqualTo("sam@example.com");
        assertThat(application.getNotes()).isEqualTo("More notes");
        assertThat(application.getCoverLetter()).isEqualTo("New cover");
    }

    @Test
    void updateWithNothingProvidedChangesNothing() {
        service.update(userId, application.getId(), new UpdateApplicationRequest(null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null));

        assertThat(application.getJobTitle()).isEqualTo("Engineer");
        verify(companies, never()).save(any());
    }

    // --- delete / resume ------------------------------------------------------------------------------------------

    @Test
    void deleteChecksOwnershipFirst() {
        service.delete(userId, application.getId());
        verify(applications).deleteByIdAndUserId(application.getId(), userId);

        assertThatThrownBy(() -> service.delete(userId, UUID.randomUUID())).isInstanceOf(ApplicationNotFoundException.class);
    }

    @Test
    void attachResumeChecksTheResumeBelongsToTheUser() {
        UUID resumeId = UUID.randomUUID();
        when(resumes.findByIdAndUserId(resumeId, userId))
                .thenReturn(Optional.of(new com.cohort.api.entity.Resume(userId, "Resume")));

        service.attachResume(userId, application.getId(), resumeId);
        assertThat(application.getResumeId()).isEqualTo(resumeId);

        UUID unknown = UUID.randomUUID();
        when(resumes.findByIdAndUserId(unknown, userId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.attachResume(userId, application.getId(), unknown))
                .isInstanceOf(ResumeNotFoundException.class);
    }

    @Test
    void attachingNullDetachesTheResumeWithoutLookingItUp() {
        application.setResumeId(UUID.randomUUID());

        service.attachResume(userId, application.getId(), null);

        assertThat(application.getResumeId()).isNull();
        verify(resumes, never()).findByIdAndUserId(any(), any());
    }

    // --- status ---------------------------------------------------------------------------------------------------

    @Test
    void aLegalForwardMoveIsRecorded() {
        service.changeStatus(userId, application.getId(), new ChangeStatusRequest(ApplicationStatus.OA, null));

        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.OA);
        verify(history).save(any(ApplicationStatusHistory.class));
    }

    @Test
    void aBackwardMoveNeedsACorrectionNote() {
        application.applyStatusChange(ApplicationStatus.OA);

        assertThatThrownBy(() -> service.changeStatus(userId, application.getId(),
                new ChangeStatusRequest(ApplicationStatus.APPLIED, null)))
                .isInstanceOf(InvalidStatusTransitionException.class);
        assertThatThrownBy(() -> service.changeStatus(userId, application.getId(),
                new ChangeStatusRequest(ApplicationStatus.APPLIED, "   ")))
                .isInstanceOf(InvalidStatusTransitionException.class);
        verify(history, never()).save(any());

        service.changeStatus(userId, application.getId(), new ChangeStatusRequest(ApplicationStatus.APPLIED, "Mis-clicked"));
        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.APPLIED);
    }

    @Test
    void anImpossibleMoveIsRefusedEvenWithANote() {
        assertThatThrownBy(() -> service.changeStatus(userId, application.getId(),
                new ChangeStatusRequest(ApplicationStatus.ACCEPTED, "please")))
                .isInstanceOf(InvalidStatusTransitionException.class);
        verify(history, times(0)).save(any());
    }

    @Test
    void historyIsReturnedNewestFirstForAnOwnedApplication() {
        ApplicationStatusHistory entry = new ApplicationStatusHistory(application.getId(), null, ApplicationStatus.APPLIED, null);
        when(history.findByApplicationIdOrderByChangedAtDesc(application.getId())).thenReturn(List.of(entry));

        assertThat(service.history(userId, application.getId())).hasSize(1);
        assertThatThrownBy(() -> service.history(userId, UUID.randomUUID())).isInstanceOf(ApplicationNotFoundException.class);
    }

    @Test
    void anApplicationWhoseCompanyIsGoneFailsLoudly() {
        when(companies.findByIdAndUserId(company.getId(), userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getById(userId, application.getId())).isInstanceOf(IllegalStateException.class);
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
