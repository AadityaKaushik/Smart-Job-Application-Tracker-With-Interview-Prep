package com.cohort.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

class MailAsyncConfigTest {

    @Test
    void sendsOnABackgroundPoolByDefault() {
        var executor = new MailAsyncConfig().mailTaskExecutor(true);

        assertThat(executor).isInstanceOf(ThreadPoolTaskExecutor.class);
        assertThat(((ThreadPoolTaskExecutor) executor).getThreadNamePrefix()).isEqualTo("mail-");
    }

    @Test
    void sendsOnTheCallingThreadWhenAsyncIsOff() {
        assertThat(new MailAsyncConfig().mailTaskExecutor(false)).isInstanceOf(SyncTaskExecutor.class);
    }
}
