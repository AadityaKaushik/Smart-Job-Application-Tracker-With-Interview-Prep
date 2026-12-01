package com.cohort.api.service.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.entity.AiUsage;
import com.cohort.api.exception.AiRateLimitExceededException;
import com.cohort.api.exception.AiUnavailableException;
import com.cohort.api.repository.AiUsageRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** White-box tests for every branch of {@link AiService}. */
class AiServiceBranchTest {
    private AiProvider provider;
    private AiRateLimiter limiter;
    private AiUsageRepository usage;
    private AiService service;

    private final UUID userId = UUID.randomUUID();
    private final AiPrompt prompt = AiPrompt.text("sys", List.of(AiMessage.user("hello")));

    @BeforeEach
    void setUp() {
        provider = mock(AiProvider.class);
        limiter = mock(AiRateLimiter.class);
        usage = mock(AiUsageRepository.class);
        service = new AiService(provider, limiter, usage);
        when(provider.id()).thenReturn("ollama");
        when(provider.hosted()).thenReturn(false);
    }

    @Test
    void statusReportsTheProvider() {
        AiStatus status = service.status();

        assertThat(status.provider()).isEqualTo("ollama");
        assertThat(status.hosted()).isFalse();
    }

    @Test
    void aSuccessfulCompletionIsRecordedWithItsLength() {
        when(provider.complete(prompt)).thenReturn("four");

        assertThat(service.complete(userId, "email_draft", prompt)).isEqualTo("four");

        ArgumentCaptor<AiUsage> saved = ArgumentCaptor.forClass(AiUsage.class);
        verify(usage).save(saved.capture());
        assertThat(saved.getValue().isSucceeded()).isTrue();
        assertThat(saved.getValue().getResponseChars()).isEqualTo(4);
        assertThat(saved.getValue().getPromptChars()).isEqualTo(prompt.characterCount());
    }

    @Test
    void aFailedCompletionIsRecordedAndRethrown() {
        AiUnavailableException failure = new AiUnavailableException();
        when(provider.complete(prompt)).thenThrow(failure);

        assertThatThrownBy(() -> service.complete(userId, "email_draft", prompt)).isSameAs(failure);

        ArgumentCaptor<AiUsage> saved = ArgumentCaptor.forClass(AiUsage.class);
        verify(usage).save(saved.capture());
        assertThat(saved.getValue().isSucceeded()).isFalse();
        assertThat(saved.getValue().getResponseChars()).isZero();
    }

    @Test
    void theRateLimitStopsARequestBeforeTheProviderIsCalled() {
        doThrow(new AiRateLimitExceededException()).when(limiter).acquire(userId);

        assertThatThrownBy(() -> service.complete(userId, "x", prompt)).isInstanceOf(AiRateLimitExceededException.class);
        assertThatThrownBy(() -> service.stream(userId, "x", prompt, token -> { })).isInstanceOf(AiRateLimitExceededException.class);
        org.mockito.Mockito.verifyNoInteractions(usage);
    }

    @Test
    void streamingPassesEachTokenOnAndRecordsTheTotalLength() {
        doAnswer(invocation -> {
            Consumer<String> sink = invocation.getArgument(1);
            sink.accept("ab");
            sink.accept("cde");
            return null;
        }).when(provider).stream(any(AiPrompt.class), any());
        List<String> tokens = new ArrayList<>();

        service.stream(userId, "prep_summary", prompt, tokens::add);

        assertThat(tokens).containsExactly("ab", "cde");
        ArgumentCaptor<AiUsage> saved = ArgumentCaptor.forClass(AiUsage.class);
        verify(usage).save(saved.capture());
        assertThat(saved.getValue().isSucceeded()).isTrue();
        assertThat(saved.getValue().getResponseChars()).isEqualTo(5);
    }

    @Test
    void aStreamThatFailsHalfWayIsRecordedWithWhatWasProduced() {
        doAnswer(invocation -> {
            Consumer<String> sink = invocation.getArgument(1);
            sink.accept("abc");
            throw new AiUnavailableException();
        }).when(provider).stream(any(AiPrompt.class), any());

        assertThatThrownBy(() -> service.stream(userId, "prep_summary", prompt, token -> { })).isInstanceOf(AiUnavailableException.class);

        ArgumentCaptor<AiUsage> saved = ArgumentCaptor.forClass(AiUsage.class);
        verify(usage).save(saved.capture());
        assertThat(saved.getValue().isSucceeded()).isFalse();
        assertThat(saved.getValue().getResponseChars()).isEqualTo(3);
    }
}
