package com.cohort.api.service.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Small branches of the AI helpers: provider selection, the rate window, reply screening and skill extraction. */
class AiMiscBranchTest {

    private AiProvider provider(String name, String key) {
        return new AiProviderConfig().aiProvider(new ObjectMapper(), name, 1000, 2000, "http://localhost:11434", "llama",
                "http://localhost:9999", "gemini-model", key);
    }

    @Test
    void geminiIsUsedOnlyWhenChosenAndAKeyIsSet() {
        assertThat(provider("gemini", "KEY")).isInstanceOf(GeminiProvider.class);
        assertThat(provider("GEMINI", "KEY")).isInstanceOf(GeminiProvider.class);
        assertThat(provider("gemini", "")).isInstanceOf(OllamaProvider.class);
        assertThat(provider("ollama", "KEY")).isInstanceOf(OllamaProvider.class);
    }

    @Test
    void oldRequestsFallOutOfTheRateWindow() throws Exception {
        AiRateLimiter limiter = new AiRateLimiter(1, 0); // a zero-minute window: every earlier request is already stale
        UUID user = UUID.randomUUID();

        limiter.acquire(user);
        Thread.sleep(5);
        limiter.acquire(user); // would be refused if the first request still counted
    }

    @Test
    void theRateLimitStillAppliesInsideTheWindow() {
        AiRateLimiter limiter = new AiRateLimiter(1, 60);
        UUID user = UUID.randomUUID();
        limiter.acquire(user);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> limiter.acquire(user))
                .isInstanceOf(com.cohort.api.exception.AiRateLimitExceededException.class);
    }

    @Test
    void aNullTooShortOrTooLongReplyIsRejected() {
        assertThat(DraftOutput.accept(null, "reference", 10)).isNull();
        assertThat(DraftOutput.accept("short", "reference", 10)).isNull();
        assertThat(DraftOutput.accept("x".repeat(4001), "reference", 10)).isNull();
        assertThat(DraftOutput.accept("a proper reply of enough length", "reference", 10)).isEqualTo("a proper reply of enough length");
        assertThat(DraftOutput.accept("a reply that invents the number 99 in it", "reference 5", 10)).isNull();
    }

    @Test
    void noSkillsAreFoundInMissingOrBlankText() {
        SkillExtractor extractor = new SkillExtractor();

        assertThat(extractor.skillsIn(null)).isEmpty();
        assertThat(extractor.skillsIn("   ")).isEmpty();
        assertThat(extractor.skillsIn("We use Java and SQL")).isNotEmpty();
    }
}
