package com.cohort.api.service.fl;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** The calls the API makes to the FL service to hand over, and later forget, a user's features. */
class FlExportClientTest {

    @Test
    void exportSendsTheVectorAndEachLabelledExample() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://fl");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        FlExportClient client = new FlExportClient(builder.build());
        UUID user = UUID.randomUUID();
        FlFeatureVector vector = mock(FlFeatureVector.class);
        when(vector.toOrderedArray()).thenReturn(new double[] {0.5, 0.25});
        FlFeatureVector confidentFeatures = mock(FlFeatureVector.class);
        when(confidentFeatures.toOrderedArray()).thenReturn(new double[] {1.0});
        FlFeatureVector unsureFeatures = mock(FlFeatureVector.class);
        when(unsureFeatures.toOrderedArray()).thenReturn(new double[] {0.0});
        server.expect(requestTo("http://fl/fl/client-features/" + user)).andExpect(method(HttpMethod.PUT))
                .andExpect(content().json("""
                        {"schemaVersion": 1, "features": [0.5, 0.25],
                         "examples": [{"features": [1.0], "label": 1}, {"features": [0.0], "label": 0}]}
                        """)).andRespond(withSuccess());

        client.export(user, vector, List.of(new FlTrainingExample(confidentFeatures, true), new FlTrainingExample(unsureFeatures, false)));

        server.verify();
    }

    @Test
    void deleteAsksTheServiceToForgetTheUser() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://fl");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        FlExportClient client = new FlExportClient(builder.build());
        UUID user = UUID.randomUUID();
        server.expect(requestTo("http://fl/fl/client-features/" + user)).andExpect(method(HttpMethod.DELETE)).andRespond(withSuccess());

        client.delete(user);

        server.verify();
    }
}
