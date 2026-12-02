package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.ContactResponse;
import com.cohort.api.dto.CreateContactRequest;
import com.cohort.api.dto.UpdateContactRequest;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Company;
import com.cohort.api.entity.Contact;
import com.cohort.api.exception.ApplicationNotFoundException;
import com.cohort.api.exception.CompanyNotFoundException;
import com.cohort.api.exception.ContactNotFoundException;
import com.cohort.api.mapper.ContactMapper;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.CompanyRepository;
import com.cohort.api.repository.ContactRepository;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** White-box tests for every branch of {@link ContactService}. */
class ContactServiceBranchTest {
    private ContactRepository contacts;
    private CompanyRepository companies;
    private ApplicationRepository applications;
    private ContactMapper mapper;
    private ContactService service;

    private final UUID userId = UUID.randomUUID();
    private Company company;
    private Application application;

    @BeforeEach
    void setUp() {
        contacts = mock(ContactRepository.class);
        companies = mock(CompanyRepository.class);
        applications = mock(ApplicationRepository.class);
        mapper = mock(ContactMapper.class);
        service = new ContactService(contacts, companies, applications, mapper);

        company = new Company("Acme", "acme", userId);
        set(company, "id", UUID.randomUUID());
        application = new Application(userId, company.getId(), "Engineer", LocalDate.of(2026, 1, 1), ApplicationStatus.APPLIED);
        set(application, "id", UUID.randomUUID());
        when(companies.findAllByUserId(userId)).thenReturn(List.of(company));
        when(companies.existsByIdAndUserId(company.getId(), userId)).thenReturn(true);
        when(applications.findByIdAndUserId(application.getId(), userId)).thenReturn(Optional.of(application));
        when(contacts.save(any(Contact.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(mapper.toResponse(any(Contact.class), any(), any(Instant.class))).thenReturn(mock(ContactResponse.class));
    }

    private Contact contact(Contact.ReferralStatus status) {
        Contact contact = new Contact(userId, "Dana");
        contact.setReferralStatus(status);
        set(contact, "id", UUID.randomUUID());
        when(contacts.findByIdAndUserId(contact.getId(), userId)).thenReturn(Optional.of(contact));
        return contact;
    }

    @Test
    void listFiltersByCompanyAndReferralStatus() {
        Contact requested = contact(Contact.ReferralStatus.requested);
        Contact none = contact(Contact.ReferralStatus.none);
        when(contacts.findAllByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(requested, none));
        when(contacts.findAllByUserIdAndCompanyIdOrderByCreatedAtDesc(userId, company.getId())).thenReturn(List.of(none));

        assertThat(service.list(userId, null, null)).hasSize(2);
        assertThat(service.list(userId, null, Contact.ReferralStatus.requested)).hasSize(1);
        assertThat(service.list(userId, company.getId(), null)).hasSize(1);
    }

    @Test
    void getReturnsAnOwnedContactOrThrows() {
        Contact owned = contact(Contact.ReferralStatus.none);

        assertThat(service.get(userId, owned.getId())).isNotNull();
        assertThatThrownBy(() -> service.get(userId, UUID.randomUUID())).isInstanceOf(ContactNotFoundException.class);
    }

    @Test
    void createTrimsTheNameAndStoresEveryField() {
        Instant contacted = Instant.parse("2026-03-01T00:00:00Z");
        service.create(userId, new CreateContactRequest("  Dana Wu ", "Staff", "dana@example.com", "https://linkedin.com/in/dana",
                Contact.Relationship.referrer, Contact.ReferralStatus.requested, company.getId(), application.getId(), "Notes", contacted));

        ArgumentCaptor<Contact> saved = ArgumentCaptor.forClass(Contact.class);
        verify(contacts).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Dana Wu");
        assertThat(saved.getValue().getRelationship()).isEqualTo(Contact.Relationship.referrer);
        assertThat(saved.getValue().getReferralStatus()).isEqualTo(Contact.ReferralStatus.requested);
        assertThat(saved.getValue().getCompanyId()).isEqualTo(company.getId());
        assertThat(saved.getValue().getLastContactedAt()).isEqualTo(contacted);
    }

    @Test
    void createKeepsDefaultsAndTakesTheCompanyFromTheLinkedApplication() {
        service.create(userId, new CreateContactRequest("Dana", null, null, null, null, null, null, application.getId(), null, null));

        ArgumentCaptor<Contact> saved = ArgumentCaptor.forClass(Contact.class);
        verify(contacts).save(saved.capture());
        assertThat(saved.getValue().getCompanyId()).isEqualTo(company.getId());
        assertThat(saved.getValue().getReferralStatus()).isEqualTo(new Contact(userId, "x").getReferralStatus());
    }

    @Test
    void createWithOnlyACompanyOrNothingLinked() {
        service.create(userId, new CreateContactRequest("Dana", null, null, null, null, null, company.getId(), null, null, null));
        service.create(userId, new CreateContactRequest("Dana", null, null, null, null, null, null, null, null, null));

        ArgumentCaptor<Contact> saved = ArgumentCaptor.forClass(Contact.class);
        verify(contacts, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(0).getCompanyId()).isEqualTo(company.getId());
        assertThat(saved.getAllValues().get(1).getCompanyId()).isNull();
    }

    @Test
    void createRejectsLinksTheUserDoesNotOwn() {
        assertThatThrownBy(() -> service.create(userId, new CreateContactRequest("Dana", null, null, null, null, null,
                UUID.randomUUID(), null, null, null))).isInstanceOf(CompanyNotFoundException.class);
        assertThatThrownBy(() -> service.create(userId, new CreateContactRequest("Dana", null, null, null, null, null,
                null, UUID.randomUUID(), null, null))).isInstanceOf(ApplicationNotFoundException.class);
        verify(contacts, never()).save(any());
    }

    @Test
    void createPrefersAnExplicitCompanyOverTheApplicationsCompany() {
        UUID other = UUID.randomUUID();
        when(companies.existsByIdAndUserId(other, userId)).thenReturn(true);

        service.create(userId, new CreateContactRequest("Dana", null, null, null, null, null, other, application.getId(), null, null));

        ArgumentCaptor<Contact> saved = ArgumentCaptor.forClass(Contact.class);
        verify(contacts).save(saved.capture());
        assertThat(saved.getValue().getCompanyId()).isEqualTo(other);
    }

    @Test
    void updateAppliesEveryProvidedField() {
        Contact contact = contact(Contact.ReferralStatus.none);
        Instant contacted = Instant.parse("2026-04-01T00:00:00Z");

        service.update(userId, contact.getId(), new UpdateContactRequest(" New Name ", "Lead", "new@example.com",
                "https://linkedin.com/in/new", Contact.Relationship.alumni, Contact.ReferralStatus.agreed, company.getId(),
                application.getId(), "More notes", contacted));

        assertThat(contact.getName()).isEqualTo("New Name");
        assertThat(contact.getRoleTitle()).isEqualTo("Lead");
        assertThat(contact.getEmail()).isEqualTo("new@example.com");
        assertThat(contact.getLinkedinUrl()).isEqualTo("https://linkedin.com/in/new");
        assertThat(contact.getRelationship()).isEqualTo(Contact.Relationship.alumni);
        assertThat(contact.getReferralStatus()).isEqualTo(Contact.ReferralStatus.agreed);
        assertThat(contact.getCompanyId()).isEqualTo(company.getId());
        assertThat(contact.getApplicationId()).isEqualTo(application.getId());
        assertThat(contact.getNotes()).isEqualTo("More notes");
        assertThat(contact.getLastContactedAt()).isEqualTo(contacted);
    }

    @Test
    void updateWithNothingProvidedChangesNothing() {
        Contact contact = contact(Contact.ReferralStatus.none);

        service.update(userId, contact.getId(), new UpdateContactRequest(null, null, null, null, null, null, null, null, null, null));

        assertThat(contact.getName()).isEqualTo("Dana");
        assertThat(contact.getCompanyId()).isNull();
    }

    @Test
    void markContactedStampsTheTimeAndDeleteChecksOwnership() {
        Contact contact = contact(Contact.ReferralStatus.none);

        service.markContacted(userId, contact.getId());
        assertThat(contact.getLastContactedAt()).isNotNull();

        service.delete(userId, contact.getId());
        verify(contacts).deleteByIdAndUserId(contact.getId(), userId);
        assertThatThrownBy(() -> service.delete(userId, UUID.randomUUID())).isInstanceOf(ContactNotFoundException.class);
    }

    @Test
    void duplicateCompanyIdsInTheNameLookupDoNotBreakTheResponse() {
        Company twin = new Company("Acme Again", "acme again", userId);
        set(twin, "id", company.getId());
        when(companies.findAllByUserId(userId)).thenReturn(List.of(company, twin));
        Contact contact = contact(Contact.ReferralStatus.none);

        assertThat(service.get(userId, contact.getId())).isNotNull();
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
