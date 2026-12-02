package com.cohort.api.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cohort.api.entity.AuthToken.Purpose;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The few entity methods that do more than read or write a field. */
class EntityBehaviorTest {

    @Test
    void aUserIsMarkedOnboardedOnce() {
        User user = new User("a@example.com", "hash", "A");
        assertThat(user.getOnboardedAt()).isNull();

        user.markOnboarded();

        assertThat(user.getOnboardedAt()).isNotNull();
    }

    @Test
    void aCompositeTagKeyIsEqualOnlyWhenBothIdsMatch() {
        UUID application = UUID.randomUUID();
        UUID tag = UUID.randomUUID();
        ApplicationTagId key = new ApplicationTagId(application, tag);

        assertThat(key).isEqualTo(key);
        assertThat(key).isEqualTo(new ApplicationTagId(application, tag));
        assertThat(key.hashCode()).isEqualTo(new ApplicationTagId(application, tag).hashCode());
        assertThat(key).isNotEqualTo(new ApplicationTagId(UUID.randomUUID(), tag));
        assertThat(key).isNotEqualTo(new ApplicationTagId(application, UUID.randomUUID()));
        assertThat(key).isNotEqualTo("not a key");
        assertThat(key).isNotEqualTo(null);
        assertThat(new ApplicationTagId()).isEqualTo(new ApplicationTagId());
    }

    @Test
    void nullSectionMetadataBecomesAnEmptyMap() {
        ResumeSection section = new ResumeSection(UUID.randomUUID(), ResumeSection.SectionType.project);

        section.setMetadata(null);
        assertThat(section.getMetadata()).isEmpty();

        section.setMetadata(Map.of("stack", "java"));
        assertThat(section.getMetadata()).containsEntry("stack", "java");
    }

    @Test
    void anAuthTokenIsUsableOnlyBeforeItExpiresAndBeforeItIsUsed() {
        Instant now = Instant.parse("2026-05-01T12:00:00Z");
        AuthToken fresh = new AuthToken(new User("a@example.com", "hash", "A"), Purpose.email_verification, "hash", now.plusSeconds(60));
        AuthToken expired = new AuthToken(new User("a@example.com", "hash", "A"), Purpose.email_verification, "hash", now.minusSeconds(60));
        AuthToken used = new AuthToken(new User("a@example.com", "hash", "A"), Purpose.email_verification, "hash", now.plusSeconds(60));
        used.markUsed(now);

        assertThat(fresh.isUsable(now)).isTrue();
        assertThat(expired.isUsable(now)).isFalse();
        assertThat(used.isUsable(now)).isFalse();
    }

    @Test
    void theRoundTypeConverterStoresLowerCaseNamesAndHandlesNull() {
        InterviewRoundTypeConverter converter = new InterviewRoundTypeConverter();

        assertThat(converter.convertToDatabaseColumn(InterviewRoundType.PHONE_SCREEN)).isEqualTo("phone_screen");
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute("final")).isEqualTo(InterviewRoundType.FINAL);
        assertThat(converter.convertToEntityAttribute(null)).isNull();
    }
}
