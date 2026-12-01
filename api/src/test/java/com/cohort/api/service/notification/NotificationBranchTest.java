package com.cohort.api.service.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.entity.ApplicationStatus;
import com.cohort.api.entity.InterviewRoundType;
import com.cohort.api.entity.Notification;
import com.cohort.api.entity.User;
import com.cohort.api.event.ColdContactEvent;
import com.cohort.api.event.MissingDebriefEvent;
import com.cohort.api.event.StalledApplicationEvent;
import com.cohort.api.event.UpcomingInterviewEvent;
import com.cohort.api.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Branch coverage for the notification listener, its labels, and the service that fans messages out to channels. */
class NotificationBranchTest {
    private NotificationService notifications;
    private UserRepository users;
    private NotificationListener listener;

    private final UUID userId = UUID.randomUUID();
    private final Instant when = Instant.parse("2026-06-10T09:30:00Z");

    @BeforeEach
    void setUp() {
        notifications = mock(NotificationService.class);
        users = mock(UserRepository.class);
        listener = new NotificationListener(notifications, users);
    }

    private NotificationMessage lastMessage() {
        ArgumentCaptor<NotificationMessage> captor = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(notifications, org.mockito.Mockito.atLeastOnce()).dispatch(captor.capture());
        return captor.getValue();
    }

    private void timezone(String timezone) {
        User user = new User("a@example.com", "hash", "A");
        user.setTimezone(timezone);
        when(users.findById(userId)).thenReturn(Optional.of(user));
    }

    @Test
    void everyStageAndRoundHasAReadableLabel() {
        for (ApplicationStatus stage : ApplicationStatus.values()) {
            assertThat(NotificationListener.stageLabel(stage)).as(stage.name()).isNotBlank();
        }
        for (InterviewRoundType type : InterviewRoundType.values()) {
            assertThat(NotificationListener.roundLabel((short) 2, type)).as(type.name()).startsWith("Round 2 (");
        }
        assertThat(NotificationListener.stageLabel(ApplicationStatus.DECLINED)).isEqualTo("Declined");
        assertThat(NotificationListener.roundLabel((short) 1, InterviewRoundType.OA)).isEqualTo("Round 1 (Online assessment)");
        assertThat(NotificationListener.roundLabel((short) 3, InterviewRoundType.FINAL)).isEqualTo("Round 3 (Final)");
    }

    @Test
    void aStalledApplicationNotificationDescribesTheStageAndTheWait() {
        listener.onStalledApplication(new StalledApplicationEvent(userId, UUID.randomUUID(), "Acme", "Engineer",
                ApplicationStatus.REJECTED, when, 21.7, 14.2));

        assertThat(lastMessage().body()).contains("Rejected stage for 21 days").contains("past the 14-day point");
    }

    @Test
    void anUpcomingInterviewShowsTheTimeInTheUsersZoneOrUtc() {
        UpcomingInterviewEvent event = new UpcomingInterviewEvent(userId, UUID.randomUUID(), UUID.randomUUID(), "Acme", "Engineer",
                (short) 1, InterviewRoundType.TECHNICAL, when);

        when(users.findById(userId)).thenReturn(Optional.empty());
        listener.onUpcomingInterview(event);
        assertThat(lastMessage().body()).contains("(UTC)");

        timezone("Asia/Kolkata");
        listener.onUpcomingInterview(event);
        assertThat(lastMessage().body()).contains("15:00 (Asia/Kolkata)");

        timezone(null);
        listener.onUpcomingInterview(event);
        assertThat(lastMessage().body()).contains("(UTC)");

        timezone("   ");
        listener.onUpcomingInterview(event);
        assertThat(lastMessage().body()).contains("(UTC)");

        timezone("Not/AZone");
        listener.onUpcomingInterview(event);
        assertThat(lastMessage().body()).contains("(UTC)");
    }

    @Test
    void aMissingDebriefIsAskedForOrFinishedDependingOnWhetherADraftExists() {
        when(users.findById(userId)).thenReturn(Optional.empty());
        UUID interview = UUID.randomUUID();

        listener.onMissingDebrief(new MissingDebriefEvent(userId, interview, UUID.randomUUID(), "Acme", "Engineer", (short) 2,
                InterviewRoundType.HR, when, false));
        assertThat(lastMessage().title()).isEqualTo("Debrief your Acme interview");
        assertThat(lastMessage().body()).contains("Log how it went");

        listener.onMissingDebrief(new MissingDebriefEvent(userId, interview, UUID.randomUUID(), "Acme", "Engineer", (short) 2,
                InterviewRoundType.HR, when, true));
        assertThat(lastMessage().title()).isEqualTo("Finish your Acme debrief");
        assertThat(lastMessage().body()).contains("haven't submitted it yet");
    }

    @Test
    void aColdContactMentionsAnOpenReferralAndTheCompanyWhenKnown() {
        listener.onColdContact(new ColdContactEvent(userId, UUID.randomUUID(), "Dana", "Acme", true, when, 45));
        assertThat(lastMessage().body()).contains("Dana at Acme 45 days ago").contains("referral request is still open");

        listener.onColdContact(new ColdContactEvent(userId, UUID.randomUUID(), "Sam", null, false, when, 30));
        assertThat(lastMessage().body()).contains("You last spoke with Sam 30 days ago").contains("keeps the relationship warm");
    }

    // --- the message itself ---------------------------------------------------------------------------------------

    @Test
    void aNotificationMessageNeedsItsFieldsAndAMatchingEntityPair() {
        assertThatThrownBy(() -> new NotificationMessage(userId, null, "t", "b", null, null, "k")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new NotificationMessage(userId, Notification.Type.cold_contact, null, "b", null, null, "k"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new NotificationMessage(userId, Notification.Type.cold_contact, "t", null, null, null, "k"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new NotificationMessage(userId, Notification.Type.cold_contact, "t", "b",
                Notification.RelatedEntityType.contact, null, "k")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotificationMessage(userId, Notification.Type.cold_contact, "t", "b", null, UUID.randomUUID(), "k"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new NotificationMessage(userId, Notification.Type.cold_contact, "t", "b", null, null, "k").title()).isEqualTo("t");
    }

    // --- the service ----------------------------------------------------------------------------------------------

    private NotificationChannel channel(String id, boolean delivers) {
        NotificationChannel channel = mock(NotificationChannel.class);
        when(channel.id()).thenReturn(id);
        when(channel.deliver(any())).thenReturn(delivers);
        return channel;
    }

    @Test
    void messagesGoToEveryEnabledChannelAndCountOnlyDeliveredOnes() {
        NotificationChannel inApp = channel("in_app", true);
        NotificationChannel duplicate = channel("email", false);
        NotificationChannel broken = channel("push", true);
        doThrow(new IllegalStateException("down")).when(broken).deliver(any());
        NotificationService service = new NotificationService(List.of(inApp, duplicate, broken), List.of("in_app", "email", "push", "in_app"));
        NotificationMessage message = new NotificationMessage(userId, Notification.Type.cold_contact, "t", "b", null, null, "k");

        assertThat(service.dispatch(message)).isEqualTo(1);
    }

    @Test
    void channelConfigurationMistakesFailAtStartup() {
        assertThatThrownBy(() -> new NotificationService(List.of(channel("in_app", true), channel("in_app", true)), List.of("in_app")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("share the id");
        assertThatThrownBy(() -> new NotificationService(List.of(channel("in_app", true)), List.of("in_app", "carrier_pigeon")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("carrier_pigeon");
    }
}
