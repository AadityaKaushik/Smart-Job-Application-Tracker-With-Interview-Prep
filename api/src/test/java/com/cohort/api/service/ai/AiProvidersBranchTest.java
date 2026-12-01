package com.cohort.api.service.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.exception.AiUnavailableException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The failure and edge paths of the Ollama and Gemini providers, driven through a stubbed HTTP client. */
class AiProvidersBranchTest {
    private static final AiPrompt PROMPT = AiPrompt.text("system text", List.of(AiMessage.user("hello"), AiMessage.assistant("earlier")));
    private static final AiPrompt JSON_PROMPT = AiPrompt.json("system text", "give json");

    private HttpClient client;
    private OllamaProvider ollama;
    private GeminiProvider gemini;

    @BeforeEach
    void setUp() {
        client = mock(HttpClient.class);
        ollama = new OllamaProvider(client, new ObjectMapper(), "http://localhost:11434/", "model", Duration.ofSeconds(1));
        gemini = new GeminiProvider(client, new ObjectMapper(), "http://localhost:9999//", "gemini-model", "KEY", Duration.ofSeconds(1));
    }

    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    @SuppressWarnings("unchecked")
    private <T> HttpResponse<T> response(int status, T body) {
        HttpResponse<T> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return response;
    }

    @SuppressWarnings("unchecked")
    private void answerWith(HttpResponse<?> response) throws Exception {
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn((HttpResponse) response);
    }

    // --- identity -------------------------------------------------------------------------------------------------

    @Test
    void theProvidersDescribeThemselves() {
        assertThat(ollama.id()).isEqualTo("ollama");
        assertThat(ollama.hosted()).isFalse();
        assertThat(gemini.id()).isEqualTo("gemini");
        assertThat(gemini.hosted()).isTrue();
    }

    // --- ollama ---------------------------------------------------------------------------------------------------

    @Test
    void ollamaReadsTheReplyAndAsksForJsonWhenThePromptWantsIt() throws Exception {
        answerWith(response(200, "{\"message\": {\"content\": \"hi there\"}}"));

        assertThat(ollama.complete(PROMPT)).isEqualTo("hi there");
        assertThat(ollama.complete(JSON_PROMPT)).isEqualTo("hi there");

        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(client, org.mockito.Mockito.times(2)).send(request.capture(), any(HttpResponse.BodyHandler.class));
        assertThat(request.getAllValues().get(0).uri().toString()).isEqualTo("http://localhost:11434/api/chat");
    }

    @Test
    void ollamaTreatsAnUnreadableReplyAsUnavailable() throws Exception {
        answerWith(response(200, "not json {"));

        assertThatThrownBy(() -> ollama.complete(PROMPT)).isInstanceOf(AiUnavailableException.class);
    }

    @Test
    void ollamaTreatsAnErrorStatusAsUnavailable() throws Exception {
        answerWith(response(503, "busy"));

        assertThatThrownBy(() -> ollama.complete(PROMPT)).isInstanceOf(AiUnavailableException.class);
    }

    @Test
    void ollamaTreatsNetworkFailureAndInterruptionAsUnavailable() throws Exception {
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenThrow(new IOException("down"));
        assertThatThrownBy(() -> ollama.complete(PROMPT)).isInstanceOf(AiUnavailableException.class);

        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenThrow(new InterruptedException("stop"));
        assertThatThrownBy(() -> ollama.complete(PROMPT)).isInstanceOf(AiUnavailableException.class);
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }

    @Test
    void ollamaStreamsEachNonBlankChunkAndSkipsEmptyOnes() throws Exception {
        answerWith(response(200, Stream.of("{\"message\": {\"content\": \"Hel\"}}", "", "{\"message\": {\"content\": \"\"}}",
                "{\"message\": {\"content\": \"lo\"}}")));
        List<String> tokens = new ArrayList<>();

        ollama.stream(PROMPT, tokens::add);

        assertThat(tokens).containsExactly("Hel", "lo");
    }

    @Test
    void ollamaStreamFailsOnAMalformedChunk() throws Exception {
        answerWith(response(200, Stream.of("garbage {")));

        assertThatThrownBy(() -> ollama.stream(PROMPT, token -> { })).isInstanceOf(AiUnavailableException.class);
    }

    // --- gemini ---------------------------------------------------------------------------------------------------

    @Test
    void geminiJoinsTheReplyPartsAndAsksForJsonWhenWanted() throws Exception {
        answerWith(response(200, "{\"candidates\": [{\"content\": {\"parts\": [{\"text\": \"one \"}, {\"text\": \"two\"}]}}]}"));

        assertThat(gemini.complete(PROMPT)).isEqualTo("one two");
        assertThat(gemini.complete(JSON_PROMPT)).isEqualTo("one two");

        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(client, org.mockito.Mockito.times(2)).send(request.capture(), any(HttpResponse.BodyHandler.class));
        assertThat(request.getAllValues().get(0).uri().toString())
                .isEqualTo("http://localhost:9999/v1beta/models/gemini-model:generateContent?key=KEY");
    }

    @Test
    void geminiTreatsAnUnreadableReplyAndAnErrorStatusAsUnavailable() throws Exception {
        answerWith(response(200, "not json {"));
        assertThatThrownBy(() -> gemini.complete(PROMPT)).isInstanceOf(AiUnavailableException.class);

        answerWith(response(500, "oops"));
        assertThatThrownBy(() -> gemini.complete(PROMPT)).isInstanceOf(AiUnavailableException.class);
    }

    @Test
    void geminiTreatsNetworkFailureAndInterruptionAsUnavailable() throws Exception {
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenThrow(new IOException("down"));
        assertThatThrownBy(() -> gemini.complete(PROMPT)).isInstanceOf(AiUnavailableException.class);

        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenThrow(new InterruptedException("stop"));
        assertThatThrownBy(() -> gemini.complete(PROMPT)).isInstanceOf(AiUnavailableException.class);
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }

    @Test
    void geminiStreamsDataLinesAndIgnoresEverythingElse() throws Exception {
        answerWith(response(200, Stream.of(": comment", "data: {\"candidates\": [{\"content\": {\"parts\": [{\"text\": \"Hel\"}]}}]}",
                "data: {\"candidates\": [{\"content\": {\"parts\": [{\"text\": \"\"}]}}]}",
                "data: {\"candidates\": [{\"content\": {\"parts\": [{\"text\": \"lo\"}]}}]}")));
        List<String> tokens = new ArrayList<>();

        gemini.stream(PROMPT, tokens::add);

        assertThat(tokens).containsExactly("Hel", "lo");
    }

    @Test
    void geminiStreamFailsOnAMalformedDataLine() throws Exception {
        answerWith(response(200, Stream.of("data: garbage {")));

        assertThatThrownBy(() -> gemini.stream(PROMPT, token -> { })).isInstanceOf(AiUnavailableException.class);
    }
}
