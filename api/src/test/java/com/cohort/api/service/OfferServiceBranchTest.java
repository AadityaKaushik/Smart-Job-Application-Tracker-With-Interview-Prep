package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.CreateOfferRequest;
import com.cohort.api.dto.OfferResponse;
import com.cohort.api.dto.UpdateOfferRequest;
import com.cohort.api.entity.Application;
import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.Company;
import com.cohort.api.entity.Offer;
import com.cohort.api.exception.ApplicationNotFoundException;
import com.cohort.api.exception.DuplicateOfferException;
import com.cohort.api.exception.OfferNotFoundException;
import com.cohort.api.mapper.OfferMapper;
import com.cohort.api.repository.ApplicationRepository;
import com.cohort.api.repository.CompanyRepository;
import com.cohort.api.repository.OfferRepository;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** White-box tests for every branch of {@link OfferService}. */
class OfferServiceBranchTest {
    private OfferRepository offers;
    private ApplicationRepository applications;
    private CompanyRepository companies;
    private OfferMapper mapper;
    private OfferService service;

    private final UUID userId = UUID.randomUUID();
    private Application application;

    @BeforeEach
    void setUp() {
        offers = mock(OfferRepository.class);
        applications = mock(ApplicationRepository.class);
        companies = mock(CompanyRepository.class);
        mapper = mock(OfferMapper.class);
        service = new OfferService(offers, applications, companies, mapper);

        Company company = new Company("Acme", "acme", userId);
        set(company, "id", UUID.randomUUID());
        application = new Application(userId, company.getId(), "Engineer", LocalDate.of(2026, 1, 1), ApplicationStatus.OFFER);
        set(application, "id", UUID.randomUUID());
        when(applications.findByIdAndUserId(application.getId(), userId)).thenReturn(Optional.of(application));
        when(applications.findAllByUserId(userId)).thenReturn(List.of(application));
        when(companies.findAllByUserId(userId)).thenReturn(List.of(company));
        when(offers.save(any(Offer.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Offer offer() {
        Offer offer = new Offer(userId, application.getId(), new BigDecimal("100"));
        set(offer, "id", UUID.randomUUID());
        when(offers.findByIdAndUserId(offer.getId(), userId)).thenReturn(Optional.of(offer));
        return offer;
    }

    private OfferResponse response(LocalDate deadline) {
        OfferResponse response = mock(OfferResponse.class);
        when(response.responseDeadline()).thenReturn(deadline);
        return response;
    }

    @Test
    void listSortsByDeadlineWithUndatedOffersLast() {
        Offer first = offer();
        Offer second = offer();
        Offer third = offer();
        when(offers.findAllByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(first, second, third));
        OfferResponse late = response(LocalDate.of(2026, 9, 1));
        OfferResponse undated = response(null);
        OfferResponse early = response(LocalDate.of(2026, 3, 1));
        when(mapper.toResponse(any(Offer.class), anyString(), anyString(), any(LocalDate.class))).thenReturn(late, undated, early);

        assertThat(service.list(userId)).containsExactly(early, late, undated);
    }

    @Test
    void getReturnsAnOwnedOfferOrThrows() {
        Offer owned = offer();
        OfferResponse mapped = response(null);
        when(mapper.toResponse(any(Offer.class), anyString(), anyString(), any(LocalDate.class))).thenReturn(mapped);

        assertThat(service.get(userId, owned.getId())).isSameAs(mapped);
        assertThatThrownBy(() -> service.get(userId, UUID.randomUUID())).isInstanceOf(OfferNotFoundException.class);
    }

    @Test
    void createStoresEveryProvidedField() {
        CreateOfferRequest request = new CreateOfferRequest(application.getId(), new BigDecimal("120"), new BigDecimal("10"),
                new BigDecimal("5"), new BigDecimal("2"), "USD", "Pune", Offer.WorkMode.hybrid, "Health", "Notes",
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 7, 1), Offer.Status.negotiating);
        OfferResponse stub = response(null);
        when(mapper.toResponse(any(Offer.class), anyString(), anyString(), any(LocalDate.class))).thenReturn(stub);

        service.create(userId, request);

        ArgumentCaptor<Offer> saved = ArgumentCaptor.forClass(Offer.class);
        verify(offers).save(saved.capture());
        assertThat(saved.getValue().getCurrency()).isEqualTo("USD");
        assertThat(saved.getValue().getStatus()).isEqualTo(Offer.Status.negotiating);
        assertThat(saved.getValue().getLocation()).isEqualTo("Pune");
    }

    @Test
    void createKeepsTheDefaultCurrencyAndStatusWhenNoneAreGiven() {
        CreateOfferRequest request = new CreateOfferRequest(application.getId(), new BigDecimal("120"), null, null, null, null,
                null, null, null, null, null, null, null);
        OfferResponse stub = response(null);
        when(mapper.toResponse(any(Offer.class), anyString(), anyString(), any(LocalDate.class))).thenReturn(stub);
        Offer defaults = new Offer(userId, application.getId(), BigDecimal.ONE);

        service.create(userId, request);

        ArgumentCaptor<Offer> saved = ArgumentCaptor.forClass(Offer.class);
        verify(offers).save(saved.capture());
        assertThat(saved.getValue().getCurrency()).isEqualTo(defaults.getCurrency());
        assertThat(saved.getValue().getStatus()).isEqualTo(defaults.getStatus());
    }

    @Test
    void createRejectsAnUnknownApplicationAndASecondOfferForTheSameOne() {
        CreateOfferRequest unknown = new CreateOfferRequest(UUID.randomUUID(), BigDecimal.ONE, null, null, null, null, null, null,
                null, null, null, null, null);
        assertThatThrownBy(() -> service.create(userId, unknown)).isInstanceOf(ApplicationNotFoundException.class);

        CreateOfferRequest duplicate = new CreateOfferRequest(application.getId(), BigDecimal.ONE, null, null, null, null, null,
                null, null, null, null, null, null);
        when(offers.existsByApplicationIdAndUserId(application.getId(), userId)).thenReturn(true);
        assertThatThrownBy(() -> service.create(userId, duplicate)).isInstanceOf(DuplicateOfferException.class);
        verify(offers, never()).save(any());
    }

    @Test
    void updateAppliesEveryProvidedFieldAndNothingElse() {
        Offer offer = offer();
        OfferResponse stub = response(null);
        when(mapper.toResponse(any(Offer.class), anyString(), anyString(), any(LocalDate.class))).thenReturn(stub);

        service.update(userId, offer.getId(), new UpdateOfferRequest(new BigDecimal("200"), new BigDecimal("20"),
                new BigDecimal("30"), new BigDecimal("40"), "EUR", "Berlin", Offer.WorkMode.remote, "Benefits", "Notes",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 8, 1), Offer.Status.accepted));

        assertThat(offer.getBaseSalary()).isEqualByComparingTo("200");
        assertThat(offer.getBonus()).isEqualByComparingTo("20");
        assertThat(offer.getEquityValue()).isEqualByComparingTo("30");
        assertThat(offer.getSigningBonus()).isEqualByComparingTo("40");
        assertThat(offer.getCurrency()).isEqualTo("EUR");
        assertThat(offer.getLocation()).isEqualTo("Berlin");
        assertThat(offer.getWorkMode()).isEqualTo(Offer.WorkMode.remote);
        assertThat(offer.getBenefits()).isEqualTo("Benefits");
        assertThat(offer.getNotes()).isEqualTo("Notes");
        assertThat(offer.getStartDate()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(offer.getResponseDeadline()).isEqualTo(LocalDate.of(2026, 8, 1));
        assertThat(offer.getStatus()).isEqualTo(Offer.Status.accepted);

        service.update(userId, offer.getId(), new UpdateOfferRequest(null, null, null, null, null, null, null, null, null,
                null, null, null));
        assertThat(offer.getBaseSalary()).isEqualByComparingTo("200");
    }

    @Test
    void deleteChecksOwnership() {
        Offer offer = offer();

        service.delete(userId, offer.getId());

        verify(offers).deleteByIdAndUserId(offer.getId(), userId);
        assertThatThrownBy(() -> service.delete(userId, UUID.randomUUID())).isInstanceOf(OfferNotFoundException.class);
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
