package com.cohort.api.service.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.ContactDraftRequest;
import com.cohort.api.dto.EmailDraftRequest;
import com.cohort.api.dto.EmailDraftResponse;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Company;
import com.cohort.api.entity.Contact;
import com.cohort.api.entity.Interview;
import com.cohort.api.entity.InterviewRoundType;
import com.cohort.api.entity.Offer;
import com.cohort.api.exception.AiUnavailableException;
import com.cohort.api.exception.ApplicationNotFoundException;
import com.cohort.api.exception.ContactNotFoundException;
import com.cohort.api.exception.InterviewNotFoundException;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.CompanyRepository;
import com.cohort.api.repository.ContactRepository;
import com.cohort.api.repository.InterviewRepository;
import com.cohort.api.repository.OfferRepository;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** White-box tests for every branch of {@link EmailDraftService}. */
class EmailDraftServiceBranchTest {
    private ApplicationRepository applications;
    private CompanyRepository companies;
    private InterviewRepository interviews;
    private ContactRepository contacts;
    private OfferRepository offers;
    private AiService ai;
    private EmailDraftService service;

    private final UUID userId = UUID.randomUUID();
    private Application application;

    @BeforeEach
    void setUp() {
        applications = mock(ApplicationRepository.class);
        companies = mock(CompanyRepository.class);
        interviews = mock(InterviewRepository.class);
        contacts = mock(ContactRepository.class);
        offers = mock(OfferRepository.class);
        ai = mock(AiService.class);
        service = new EmailDraftService(applications, companies, interviews, contacts, offers, ai);

        UUID companyId = UUID.randomUUID();
        Company company = new Company("Acme", "acme", userId);
        set(company, "id", companyId);
        application = new Application(userId, companyId, "Engineer", LocalDate.of(2026, 1, 1), ApplicationStatus.INTERVIEW);
        set(application, "id", UUID.randomUUID());
        when(applications.findByIdAndUserId(application.getId(), userId)).thenReturn(Optional.of(application));
        when(companies.findByIdAndUserId(companyId, userId)).thenReturn(Optional.of(company));
        when(ai.complete(any(), any(), any())).thenThrow(new AiUnavailableException());
    }

    private EmailDraftResponse draft(EmailDraftRequest.Kind kind, UUID interviewId, UUID contactId) {
        return service.draft(userId, application.getId(), new EmailDraftRequest(kind, interviewId, contactId));
    }

    // --- polishing ------------------------------------------------------------------------------------------------

    @Test
    void aGoodModelReplyReplacesTheTemplate() {
        String reply = "Hi there, thank you so much for the Engineer conversation at Acme. I really enjoyed it and "
                + "I would be glad to share anything else you need from me.";
        org.mockito.Mockito.doReturn(reply).when(ai).complete(eq(userId), eq("email_draft"), any());

        EmailDraftResponse response = draft(EmailDraftRequest.Kind.thank_you, null, null);

        assertThat(response.source()).isEqualTo("model");
        assertThat(response.body()).isEqualTo(reply);
        assertThat(response.aiAvailable()).isTrue();
    }

    @Test
    void anUnusableModelReplyFallsBackToTheTemplateWhileTheModelIsStillAvailable() {
        org.mockito.Mockito.doReturn("too short").when(ai).complete(any(), any(), any());

        EmailDraftResponse response = draft(EmailDraftRequest.Kind.follow_up, null, null);

        assertThat(response.source()).isEqualTo("template");
        assertThat(response.aiAvailable()).isTrue();
    }

    @Test
    void anUnavailableModelFallsBackToTheTemplateAndSaysSo() {
        EmailDraftResponse response = draft(EmailDraftRequest.Kind.follow_up, null, null);

        assertThat(response.source()).isEqualTo("template");
        assertThat(response.aiAvailable()).isFalse();
        assertThat(response.subject()).isEqualTo("Following up on the Engineer role");
    }

    // --- draft: lookups -------------------------------------------------------------------------------------------

    @Test
    void anUnknownApplicationIsNotFound() {
        assertThatThrownBy(() -> service.draft(userId, UUID.randomUUID(),
                new EmailDraftRequest(EmailDraftRequest.Kind.follow_up, null, null)))
                .isInstanceOf(ApplicationNotFoundException.class);
    }

    @Test
    void aMissingCompanyReadsAsTheCompany() {
        when(companies.findByIdAndUserId(any(), any())).thenReturn(Optional.empty());

        assertThat(draft(EmailDraftRequest.Kind.follow_up, null, null).body()).contains("role at the company");
    }

    // --- thank you ------------------------------------------------------------------------------------------------

    private Interview interview(UUID applicationId, short round, String interviewer) {
        Interview interview = new Interview(applicationId, userId, round, InterviewRoundType.TECHNICAL);
        interview.setInterviewerName(interviewer);
        set(interview, "id", UUID.randomUUID());
        return interview;
    }

    @Test
    void aSpecificInterviewIsUsedWhenItBelongsToTheApplication() {
        Interview chosen = interview(application.getId(), (short) 1, "  Priya   Nair ");
        when(interviews.findByIdAndUserId(chosen.getId(), userId)).thenReturn(Optional.of(chosen));

        assertThat(draft(EmailDraftRequest.Kind.thank_you, chosen.getId(), null).body()).startsWith("Hi Priya,");
    }

    @Test
    void aSpecificInterviewFromAnotherApplicationOrUnknownIsRejected() {
        Interview foreign = interview(UUID.randomUUID(), (short) 1, "Sam");
        when(interviews.findByIdAndUserId(foreign.getId(), userId)).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> draft(EmailDraftRequest.Kind.thank_you, foreign.getId(), null))
                .isInstanceOf(InterviewNotFoundException.class);
        assertThatThrownBy(() -> draft(EmailDraftRequest.Kind.thank_you, UUID.randomUUID(), null))
                .isInstanceOf(InterviewNotFoundException.class);
    }

    @Test
    void withoutASpecificInterviewTheLatestRoundIsUsed() {
        Interview first = interview(application.getId(), (short) 1, "Early Person");
        Interview latest = interview(application.getId(), (short) 3, "Late Person");
        when(interviews.findAllByUserIdAndApplicationIdOrderByRoundNumberAsc(userId, application.getId()))
                .thenReturn(List.of(first, latest));

        assertThat(draft(EmailDraftRequest.Kind.thank_you, null, null).body()).startsWith("Hi Late,");
    }

    @Test
    void withNoInterviewOrNoInterviewerNameTheGreetingIsGeneric() {
        assertThat(draft(EmailDraftRequest.Kind.thank_you, null, null).body()).startsWith("Hi there,");

        Interview blankName = interview(application.getId(), (short) 1, "   ");
        Interview nullName = interview(application.getId(), (short) 2, null);
        when(interviews.findAllByUserIdAndApplicationIdOrderByRoundNumberAsc(userId, application.getId()))
                .thenReturn(List.of(blankName));
        assertThat(draft(EmailDraftRequest.Kind.thank_you, null, null).body()).startsWith("Hi there,");
        when(interviews.findAllByUserIdAndApplicationIdOrderByRoundNumberAsc(userId, application.getId()))
                .thenReturn(List.of(nullName));
        assertThat(draft(EmailDraftRequest.Kind.thank_you, null, null).body()).startsWith("Hi there,");
    }

    // --- follow up ------------------------------------------------------------------------------------------------

    @Test
    void followUpGreetsTheRecruiterByFirstNameAndMentionsHowLongItHasBeen() {
        application.setRecruiterName("Rita Shah");
        set(application, "stageEnteredAt", Instant.now().minus(12, ChronoUnit.DAYS));

        String body = draft(EmailDraftRequest.Kind.follow_up, null, null).body();

        assertThat(body).startsWith("Hi Rita,").contains("It has been 12 days");
    }

    @Test
    void followUpFallsBackWhenThereIsNoRecruiterOrNoTimeInStage() {
        set(application, "stageEnteredAt", null);
        assertThat(draft(EmailDraftRequest.Kind.follow_up, null, null).body())
                .startsWith("Hi there,").doesNotContain("It has been");

        application.setRecruiterName("   ");
        set(application, "stageEnteredAt", Instant.now());
        assertThat(draft(EmailDraftRequest.Kind.follow_up, null, null).body())
                .startsWith("Hi there,").doesNotContain("It has been");
    }

    // --- negotiation ----------------------------------------------------------------------------------------------

    @Test
    void negotiationWithoutAnOfferStillAsksAboutCompensation() {
        EmailDraftResponse response = draft(EmailDraftRequest.Kind.negotiation, null, null);

        assertThat(response.subject()).isEqualTo("Your offer for the Engineer role");
        assertThat(response.body()).contains("room to move").doesNotContain("base salary of 1");
    }

    @Test
    void negotiationQuotesTheOfferAndItsDeadline() {
        Offer offer = new Offer(userId, application.getId(), new BigDecimal("1200000.00"));
        offer.setCurrency("INR");
        offer.setSigningBonus(new BigDecimal("50000"));
        offer.setResponseDeadline(LocalDate.of(2026, 7, 1));
        when(offers.findByUserIdAndApplicationId(userId, application.getId())).thenReturn(Optional.of(offer));

        String body = draft(EmailDraftRequest.Kind.negotiation, null, null).body();

        assertThat(body).contains("base salary of 1200000 INR").contains("signing bonus of 50000")
                .contains("response is due by 2026-07-01");
    }

    @Test
    void negotiationSkipsAZeroOrMissingSigningBonusAndAMissingDeadline() {
        Offer zeroBonus = new Offer(userId, application.getId(), new BigDecimal("90000"));
        zeroBonus.setCurrency("USD");
        zeroBonus.setSigningBonus(BigDecimal.ZERO);
        when(offers.findByUserIdAndApplicationId(userId, application.getId())).thenReturn(Optional.of(zeroBonus));
        assertThat(draft(EmailDraftRequest.Kind.negotiation, null, null).body())
                .contains("base salary of 90000 USD").doesNotContain("signing bonus").doesNotContain("response is due");

        Offer noBonus = new Offer(userId, application.getId(), new BigDecimal("90000"));
        noBonus.setCurrency("USD");
        when(offers.findByUserIdAndApplicationId(userId, application.getId())).thenReturn(Optional.of(noBonus));
        assertThat(draft(EmailDraftRequest.Kind.negotiation, null, null).body()).doesNotContain("signing bonus");
    }

    // --- contact messages from an application ---------------------------------------------------------------------

    private Contact contact(String name, String title) {
        Contact contact = new Contact(userId, name);
        contact.setRoleTitle(title);
        set(contact, "id", UUID.randomUUID());
        return contact;
    }

    @Test
    void aNamedContactIsUsedForAReferralRequest() {
        Contact contact = contact("Dana Wu", "Staff Engineer");
        when(contacts.findByIdAndUserId(contact.getId(), userId)).thenReturn(Optional.of(contact));

        EmailDraftResponse response = draft(EmailDraftRequest.Kind.referral_request, null, contact.getId());

        assertThat(response.subject()).isEqualTo("Referral for the Engineer role at Acme");
        assertThat(response.body()).startsWith("Hi Dana,").contains("you work there as Staff Engineer");
    }

    @Test
    void aContactWithABlankNameIsGreetedGenerically() {
        Contact contact = contact("   ", null);
        when(contacts.findByIdAndUserId(contact.getId(), userId)).thenReturn(Optional.of(contact));

        assertThat(draft(EmailDraftRequest.Kind.referral_request, null, contact.getId()).body()).startsWith("Hi there,");
    }

    @Test
    void anUnknownContactIsRejected() {
        assertThatThrownBy(() -> draft(EmailDraftRequest.Kind.referral_request, null, UUID.randomUUID()))
                .isInstanceOf(ContactNotFoundException.class);
    }

    @Test
    void withoutAContactIdTheNewestContactForTheApplicationIsUsedOrNone() {
        Contact newest = contact("Lee Chan", null);
        when(contacts.findAllByUserIdAndApplicationIdOrderByCreatedAtDesc(userId, application.getId()))
                .thenReturn(List.of(newest));
        assertThat(draft(EmailDraftRequest.Kind.referral_thanks, null, null).body()).startsWith("Hi Lee,");

        when(contacts.findAllByUserIdAndApplicationIdOrderByCreatedAtDesc(userId, application.getId())).thenReturn(List.of());
        assertThat(draft(EmailDraftRequest.Kind.referral_thanks, null, null).body()).startsWith("Hi there,");
    }

    // --- contact drafts -------------------------------------------------------------------------------------------

    @Test
    void draftingForAnUnknownContactIsRejected() {
        assertThatThrownBy(() -> service.draftForContact(userId, UUID.randomUUID(),
                new ContactDraftRequest(ContactDraftRequest.Kind.reconnect))).isInstanceOf(ContactNotFoundException.class);
    }

    @Test
    void aContactWithItsOwnCompanyAndNoApplicationReadsGenerically() {
        UUID companyId = UUID.randomUUID();
        Company globex = new Company("Globex", "globex", userId);
        when(companies.findByIdAndUserId(companyId, userId)).thenReturn(Optional.of(globex));
        Contact contact = contact("Kim", " ");
        contact.setCompanyId(companyId);
        when(contacts.findByIdAndUserId(contact.getId(), userId)).thenReturn(Optional.of(contact));

        EmailDraftResponse response = service.draftForContact(userId, contact.getId(),
                new ContactDraftRequest(ContactDraftRequest.Kind.referral_request));

        assertThat(response.subject()).isEqualTo("Could you refer me at Globex?");
        assertThat(response.body()).startsWith("Hi Kim,").contains("a role at Globex")
                .contains("because you are there");
    }

    @Test
    void aContactTakesItsCompanyFromTheLinkedApplicationWhenItHasNone() {
        Contact contact = contact("Kim Park", null);
        contact.setApplicationId(application.getId());
        when(contacts.findByIdAndUserId(contact.getId(), userId)).thenReturn(Optional.of(contact));

        EmailDraftResponse response = service.draftForContact(userId, contact.getId(),
                new ContactDraftRequest(ContactDraftRequest.Kind.referral_thanks));

        assertThat(response.subject()).isEqualTo("Thank you for the referral");
        assertThat(response.body()).contains("the Engineer role at Acme");
    }

    @Test
    void aContactWithNoCompanyAtAllReadsAsTheCompany() {
        Contact contact = contact("Kim Park", null);
        contact.setApplicationId(UUID.randomUUID()); // an application the user no longer has
        when(contacts.findByIdAndUserId(contact.getId(), userId)).thenReturn(Optional.of(contact));

        EmailDraftResponse response = service.draftForContact(userId, contact.getId(),
                new ContactDraftRequest(ContactDraftRequest.Kind.referral_request));

        assertThat(response.subject()).isEqualTo("Could you refer me at the company?");
    }

    @Test
    void aCompanyIdThatNoLongerResolvesReadsAsTheCompany() {
        Contact contact = contact("Kim Park", null);
        contact.setCompanyId(UUID.randomUUID());
        when(contacts.findByIdAndUserId(contact.getId(), userId)).thenReturn(Optional.of(contact));
        when(companies.findByIdAndUserId(contact.getCompanyId(), userId)).thenReturn(Optional.empty());

        assertThat(service.draftForContact(userId, contact.getId(),
                new ContactDraftRequest(ContactDraftRequest.Kind.referral_request)).subject())
                .isEqualTo("Could you refer me at the company?");
    }

    // --- reconnect wording ----------------------------------------------------------------------------------------

    private String reconnectBody(Instant lastContacted, boolean withCompany) {
        Contact contact = contact("Alex Roy", null);
        contact.setLastContactedAt(lastContacted);
        if (withCompany) {
            contact.setApplicationId(application.getId());
        }
        when(contacts.findByIdAndUserId(contact.getId(), userId)).thenReturn(Optional.of(contact));
        return service.draftForContact(userId, contact.getId(), new ContactDraftRequest(ContactDraftRequest.Kind.reconnect)).body();
    }

    @Test
    void reconnectDescribesHowLongItHasBeen() {
        assertThat(reconnectBody(null, true)).contains("since we last spoke.").contains("at Acme");
        assertThat(reconnectBody(Instant.now().minus(5, ChronoUnit.DAYS), true)).contains("since we last spoke.");
        assertThat(reconnectBody(Instant.now().minus(35, ChronoUnit.DAYS), true)).contains("about 1 month ago");
        assertThat(reconnectBody(Instant.now().minus(95, ChronoUnit.DAYS), true)).contains("about 3 months ago");
    }

    @Test
    void reconnectWithoutAnApplicationOmitsTheRoleAndCompany() {
        String body = reconnectBody(null, false);

        assertThat(body).doesNotContain("I am also looking at").doesNotContain(" at Acme");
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
