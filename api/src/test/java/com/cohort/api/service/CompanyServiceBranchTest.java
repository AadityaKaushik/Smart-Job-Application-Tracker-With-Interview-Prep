package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.CompanyDetailResponse;
import com.cohort.api.dto.CompanyListItem;
import com.cohort.api.dto.CompanyNoteRequest;
import com.cohort.api.dto.UpdateCompanyRequest;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Company;
import com.cohort.api.entity.CompanyNote;
import com.cohort.api.entity.Contact;
import com.cohort.api.entity.Interview;
import com.cohort.api.entity.InterviewRoundType;
import com.cohort.api.exception.CompanyNoteNotFoundException;
import com.cohort.api.exception.CompanyNotFoundException;
import com.cohort.api.mapper.ApplicationMapper;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.CompanyNoteRepository;
import com.cohort.api.repository.CompanyRepository;
import com.cohort.api.repository.ContactRepository;
import com.cohort.api.repository.InterviewRepository;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** White-box tests for every branch of {@link CompanyService}. */
class CompanyServiceBranchTest {
    private CompanyRepository companies;
    private CompanyNoteRepository notes;
    private ApplicationRepository applications;
    private InterviewRepository interviews;
    private ContactRepository contacts;
    private ContactService contactService;
    private ApplicationMapper applicationMapper;
    private CompanyService service;

    private final UUID userId = UUID.randomUUID();
    private Company acme;
    private Company globex;

    @BeforeEach
    void setUp() {
        companies = mock(CompanyRepository.class);
        notes = mock(CompanyNoteRepository.class);
        applications = mock(ApplicationRepository.class);
        interviews = mock(InterviewRepository.class);
        contacts = mock(ContactRepository.class);
        contactService = mock(ContactService.class);
        applicationMapper = mock(ApplicationMapper.class);
        service = new CompanyService(companies, notes, applications, interviews, contacts, contactService, applicationMapper);

        acme = company("Acme");
        globex = company("globex");
        when(companies.findAllByUserId(userId)).thenReturn(List.of(globex, acme));
        when(companies.findByIdAndUserId(acme.getId(), userId)).thenReturn(Optional.of(acme));
        when(applications.findAllByUserId(userId)).thenReturn(List.of());
        when(contacts.findAllByUserId(userId)).thenReturn(List.of());
        when(interviews.findAllByUserId(userId)).thenReturn(List.of());
        when(applications.findAllByUserIdAndCompanyId(any(), any())).thenReturn(List.of());
        when(notes.findAllByUserIdAndCompanyIdOrderByCreatedAtDesc(any(), any())).thenReturn(List.of());
        when(notes.save(any(CompanyNote.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Company company(String name) {
        Company company = new Company(name, name.toLowerCase(), userId);
        set(company, "id", UUID.randomUUID());
        return company;
    }

    private Application application(Company owner, ApplicationStatus status, Instant updatedAt, LocalDate applied) {
        Application application = new Application(userId, owner.getId(), "Engineer", applied, status);
        set(application, "id", UUID.randomUUID());
        set(application, "updatedAt", updatedAt);
        return application;
    }

    // --- list -----------------------------------------------------------------------------------------------------

    @Test
    void listCountsApplicationsActivityAndContactsAndSortsByNameIgnoringCase() {
        Application active = application(acme, ApplicationStatus.INTERVIEW, Instant.parse("2026-03-01T00:00:00Z"), LocalDate.of(2026, 1, 1));
        Application rejected = application(acme, ApplicationStatus.REJECTED, Instant.parse("2026-04-01T00:00:00Z"), LocalDate.of(2026, 1, 2));
        Application archived = application(acme, ApplicationStatus.APPLIED, Instant.parse("2026-02-01T00:00:00Z"), LocalDate.of(2026, 1, 3));
        archived.setArchivedAt(Instant.now());
        when(applications.findAllByUserId(userId)).thenReturn(List.of(active, rejected, archived));
        Contact linked = new Contact(userId, "Dana");
        linked.setCompanyId(acme.getId());
        Contact unlinked = new Contact(userId, "Sam");
        when(contacts.findAllByUserId(userId)).thenReturn(List.of(linked, unlinked));

        List<CompanyListItem> items = service.list(userId, null);

        assertThat(items).extracting(CompanyListItem::name).containsExactly("Acme", "globex");
        CompanyListItem acmeItem = items.get(0);
        assertThat(acmeItem.applicationCount()).isEqualTo(3);
        assertThat(acmeItem.activeApplicationCount()).isEqualTo(1);
        assertThat(acmeItem.contactCount()).isEqualTo(1);
        assertThat(acmeItem.lastActivityAt()).isEqualTo(Instant.parse("2026-04-01T00:00:00Z"));
        assertThat(items.get(1).applicationCount()).isZero();
        assertThat(items.get(1).lastActivityAt()).isNull();
    }

    @Test
    void listFiltersByAnyCaseSubstring() {
        assertThat(service.list(userId, "  GLOB ")).extracting(CompanyListItem::name).containsExactly("globex");
        assertThat(service.list(userId, "")).hasSize(2);
    }

    // --- detail / update ------------------------------------------------------------------------------------------

    @Test
    void getBuildsTheDetailWithStatsApplicationsContactsAndNotes() {
        Application offer = application(acme, ApplicationStatus.OFFER, Instant.parse("2026-03-01T00:00:00Z"), LocalDate.of(2026, 2, 1));
        Application older = application(acme, ApplicationStatus.APPLIED, Instant.parse("2026-01-01T00:00:00Z"), LocalDate.of(2026, 1, 1));
        when(applications.findAllByUserIdAndCompanyId(userId, acme.getId())).thenReturn(List.of(older, offer));
        Interview round = new Interview(offer.getId(), userId, (short) 1, InterviewRoundType.TECHNICAL);
        Interview elsewhere = new Interview(UUID.randomUUID(), userId, (short) 1, InterviewRoundType.OA);
        when(interviews.findAllByUserId(userId)).thenReturn(List.of(round, elsewhere));
        CompanyNote note = new CompanyNote(userId, acme.getId(), "Remember this");
        when(notes.findAllByUserIdAndCompanyIdOrderByCreatedAtDesc(userId, acme.getId())).thenReturn(List.of(note));

        CompanyDetailResponse detail = service.get(userId, acme.getId());

        assertThat(detail.stats().applications()).isEqualTo(2);
        assertThat(detail.stats().interviews()).isEqualTo(1);
        assertThat(detail.stats().offers()).isEqualTo(1);
        assertThat(detail.notes()).hasSize(1);
        verify(applicationMapper).toSummary(offer, acme);
        assertThatThrownBy(() -> service.get(userId, UUID.randomUUID())).isInstanceOf(CompanyNotFoundException.class);
    }

    @Test
    void updateTrimsClearsOrLeavesTheWebsiteAndIndustry() {
        service.update(userId, acme.getId(), new UpdateCompanyRequest("  https://acme.example  ", " Software "));
        assertThat(acme.getWebsite()).isEqualTo("https://acme.example");
        assertThat(acme.getIndustry()).isEqualTo("Software");

        service.update(userId, acme.getId(), new UpdateCompanyRequest("   ", ""));
        assertThat(acme.getWebsite()).isNull();
        assertThat(acme.getIndustry()).isNull();

        acme.setWebsite("https://keep.example");
        service.update(userId, acme.getId(), new UpdateCompanyRequest(null, null));
        assertThat(acme.getWebsite()).isEqualTo("https://keep.example");
        verify(companies, org.mockito.Mockito.times(3)).save(acme);
    }

    // --- notes ----------------------------------------------------------------------------------------------------

    @Test
    void notesAreTrimmedAndOwnedByTheCompany() {
        service.addNote(userId, acme.getId(), new CompanyNoteRequest("  A note "));
        assertThatThrownBy(() -> service.addNote(userId, UUID.randomUUID(), new CompanyNoteRequest("x")))
                .isInstanceOf(CompanyNotFoundException.class);

        CompanyNote existing = new CompanyNote(userId, acme.getId(), "Old");
        set(existing, "id", UUID.randomUUID());
        when(notes.findByIdAndUserIdAndCompanyId(existing.getId(), userId, acme.getId())).thenReturn(Optional.of(existing));

        service.updateNote(userId, acme.getId(), existing.getId(), new CompanyNoteRequest(" Updated "));
        assertThat(existing.getBody()).isEqualTo("Updated");

        service.deleteNote(userId, acme.getId(), existing.getId());
        verify(notes).deleteByIdAndUserId(existing.getId(), userId);
        assertThatThrownBy(() -> service.deleteNote(userId, acme.getId(), UUID.randomUUID()))
                .isInstanceOf(CompanyNoteNotFoundException.class);
        assertThatThrownBy(() -> service.updateNote(userId, acme.getId(), UUID.randomUUID(), new CompanyNoteRequest("x")))
                .isInstanceOf(CompanyNoteNotFoundException.class);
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
