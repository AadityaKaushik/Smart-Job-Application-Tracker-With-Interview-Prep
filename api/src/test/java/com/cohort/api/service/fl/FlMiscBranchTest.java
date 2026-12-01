package com.cohort.api.service.fl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.cohort.api.dto.FlDemoStatusResponse;
import com.cohort.api.entity.User;
import com.cohort.api.repository.FlRoundRepository;
import com.cohort.api.repository.UserDataExportRepository;
import com.cohort.api.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Branch coverage for the federated-learning helpers: schedules, failure handling and empty responses. */
class FlMiscBranchTest {
    private final UUID userId = UUID.randomUUID();

    // --- scheduled jobs -------------------------------------------------------------------------------------------

    @Test
    void theRoundJobRunsTheNextRound() {
        PrivacyLedgerService ledger = mock(PrivacyLedgerService.class);

        new PrivacyLedgerRoundJob(ledger).runOnSchedule();

        verify(ledger).runNextRoundAndPersist();
    }

    @Test
    void theExportJobExportsEveryOptedInUserOnSchedule() {
        UserRepository users = mock(UserRepository.class);
        when(users.findAllByFlOptInTrue()).thenReturn(List.of());

        new FlFeatureExportJob(users, mock(FlFeatureExtractionService.class), mock(FlExportClient.class)).exportOnSchedule();

        verify(users).findAllByFlOptInTrue();
    }

    // --- consent --------------------------------------------------------------------------------------------------

    @Test
    void consentForAVanishedUserFailsLoudly() {
        UserRepository users = mock(UserRepository.class);
        FlConsentService consent = new FlConsentService(users);
        User user = new User("a@example.com", "hash", "A");
        when(users.findById(userId)).thenReturn(Optional.of(user), Optional.empty());

        assertThat(consent.optIn(userId)).isTrue();
        assertThatThrownBy(() -> consent.isOptedIn(userId)).isInstanceOf(IllegalStateException.class);
    }

    // --- the gateway ----------------------------------------------------------------------------------------------

    @Test
    void theDefaultRoundOverloadIgnoresTheNoiseLevel() {
        FlRoundOutcome outcome = mock(FlRoundOutcome.class);
        FederatedLearningGateway gateway = new FederatedLearningGateway() {
            @Override
            public FlModelInfo fetchCurrentModel() {
                return null;
            }

            @Override
            public FlRoundOutcome runRound(int roundNumber, List<String> clientIds) {
                return outcome;
            }
        };

        assertThat(gateway.runRound(1, List.of("a"), 0.5)).isSameAs(outcome);
    }

    @Test
    void anEmptyModelOrRoundResponseIsReportedAsUnavailable() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://fl");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        FlowerServiceAdapter adapter = new FlowerServiceAdapter(builder.build());
        server.expect(requestTo("http://fl/fl/model")).andRespond(withSuccess("null", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://fl/fl/round")).andRespond(withSuccess("null", MediaType.APPLICATION_JSON));

        assertThatThrownBy(adapter::fetchCurrentModel).isInstanceOf(FlServiceUnavailableException.class).hasMessageContaining("empty");
        assertThatThrownBy(() -> adapter.runRound(1, List.of("a"))).isInstanceOf(FlServiceUnavailableException.class).hasMessageContaining("empty");
    }

    @Test
    void aRoundWithoutASatOutCountCountsAsZero() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://fl");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        FlowerServiceAdapter adapter = new FlowerServiceAdapter(builder.build());
        server.expect(requestTo("http://fl/fl/round")).andRespond(withSuccess("""
                {"roundNumber": 3, "accepted": true, "reason": null, "cohortSize": 4, "entries": [],
                 "satOutCount": null, "modelVersion": 2, "checkAccuracy": 0.8}
                """, MediaType.APPLICATION_JSON));

        FlRoundOutcome outcome = adapter.runRound(3, List.of("a", "b"), 0.5);

        assertThat(outcome.satOutCount()).isZero();
        assertThat(outcome.cohortSize()).isEqualTo(4);
    }

    @Test
    void aReportedSatOutCountIsKept() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://fl");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        FlowerServiceAdapter adapter = new FlowerServiceAdapter(builder.build());
        server.expect(requestTo("http://fl/fl/round")).andRespond(withSuccess("""
                {"roundNumber": 3, "accepted": false, "reason": "too few", "cohortSize": 2, "entries": [],
                 "satOutCount": 2, "modelVersion": null, "checkAccuracy": null}
                """, MediaType.APPLICATION_JSON));

        assertThat(adapter.runRound(3, List.of("a")).satOutCount()).isEqualTo(2);
    }

    // --- the demo page --------------------------------------------------------------------------------------------

    @Test
    void aFailingDemoCallIsReportedAsUnavailable() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://fl");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        FlDemoClient client = new FlDemoClient(builder.build());
        server.expect(requestTo("http://fl/fl/models")).andRespond(withServerError());

        assertThatThrownBy(client::modelHistory).isInstanceOf(FlServiceUnavailableException.class).hasMessageContaining("demo call failed");
    }

    @Test
    void theDemoStatusStillShowsLocalFactsWhenTheFlServiceIsDown() {
        FlDemoClient client = mock(FlDemoClient.class);
        FlRoundRepository rounds = mock(FlRoundRepository.class);
        UserRepository users = mock(UserRepository.class);
        FlFeatureExtractionService extraction = mock(FlFeatureExtractionService.class);
        FlDemoService service = new FlDemoService(client, rounds, users, extraction, mock(FederatedLiftCalculator.class));
        when(users.findById(userId)).thenReturn(Optional.empty());
        when(extraction.trainingExamples(userId)).thenReturn(List.of());
        when(rounds.findTop20ByOrderByCreatedAtDesc()).thenReturn(List.of());
        when(client.modelHistory()).thenThrow(new FlServiceUnavailableException("fl-service is down", null));

        FlDemoStatusResponse status = service.status(userId);

        assertThat(status.available()).isFalse();
        assertThat(status.rounds()).isEmpty();
    }

    // --- the data export ------------------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void anUnreadableExportedRowFailsLoudly() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        UserDataExportRepository repository = new UserDataExportRepository(jdbc, new ObjectMapper());
        when(jdbc.query(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(RowMapper.class),
                org.mockito.ArgumentMatchers.any(Object.class))).thenAnswer(invocation -> {
            RowMapper<Object> mapper = invocation.getArgument(1);
            java.sql.ResultSet rs = mock(java.sql.ResultSet.class);
            when(rs.getString(1)).thenReturn("not json {");
            return List.of(mapper.mapRow(rs, 0));
        });

        assertThatThrownBy(() -> repository.findAllOwnedBy(userId)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exported row");
    }
}
