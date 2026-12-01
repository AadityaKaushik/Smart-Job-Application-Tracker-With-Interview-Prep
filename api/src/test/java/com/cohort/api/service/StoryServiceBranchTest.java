package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.CreateStoryRequest;
import com.cohort.api.dto.UpdateStoryRequest;
import com.cohort.api.entity.Story;
import com.cohort.api.exception.InterviewNotFoundException;
import com.cohort.api.exception.StoryNotFoundException;
import com.cohort.api.mapper.StoryMapper;
import com.cohort.api.repository.InterviewRepository;
import com.cohort.api.repository.StoryRepository;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** White-box tests for every branch of {@link StoryService}. */
class StoryServiceBranchTest {
    private StoryRepository stories;
    private InterviewRepository interviews;
    private StoryMapper mapper;
    private StoryService service;

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        stories = mock(StoryRepository.class);
        interviews = mock(InterviewRepository.class);
        mapper = mock(StoryMapper.class);
        service = new StoryService(stories, interviews, mapper);
        when(stories.save(any(Story.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Story story(String title, String... competencies) {
        Story story = new Story(userId, title);
        story.setCompetencies(List.of(competencies));
        set(story, "id", UUID.randomUUID());
        when(stories.findByIdAndUserId(story.getId(), userId)).thenReturn(Optional.of(story));
        return story;
    }

    @Test
    void listFiltersByCompetencyWhenOneIsGiven() {
        Story leader = story("Led a team", "leadership");
        Story other = story("Fixed a bug", "problem_solving");
        when(stories.findAllByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(leader, other));

        assertThat(service.list(userId, null)).hasSize(2);
        assertThat(service.list(userId, "leadership")).hasSize(1);
        verify(mapper, org.mockito.Mockito.times(2)).toResponse(leader);
    }

    @Test
    void getReturnsAnOwnedStoryOrThrows() {
        Story owned = story("A story");

        service.get(userId, owned.getId());

        verify(mapper).toResponse(owned);
        assertThatThrownBy(() -> service.get(userId, UUID.randomUUID())).isInstanceOf(StoryNotFoundException.class);
    }

    @Test
    void createTrimsTheTitleDeduplicatesCompetenciesAndChecksTheInterview() {
        UUID interviewId = UUID.randomUUID();
        when(interviews.existsByIdAndUserId(interviewId, userId)).thenReturn(true);

        service.create(userId, new CreateStoryRequest("  Led a team ", "Situation", "Task", "Action", "Result",
                List.of("leadership", "leadership", "teamwork"), interviewId));

        ArgumentCaptor<Story> saved = ArgumentCaptor.forClass(Story.class);
        verify(stories).save(saved.capture());
        assertThat(saved.getValue().getTitle()).isEqualTo("Led a team");
        assertThat(saved.getValue().getCompetencies()).containsExactly("leadership", "teamwork");
        assertThat(saved.getValue().getInterviewId()).isEqualTo(interviewId);
    }

    @Test
    void createWithoutCompetenciesOrAnInterviewIsFine() {
        service.create(userId, new CreateStoryRequest("A story", null, null, null, null, null, null));

        ArgumentCaptor<Story> saved = ArgumentCaptor.forClass(Story.class);
        verify(stories).save(saved.capture());
        assertThat(saved.getValue().getCompetencies()).isEmpty();
    }

    @Test
    void anInterviewTheUserDoesNotOwnIsRejected() {
        UUID foreign = UUID.randomUUID();
        when(interviews.existsByIdAndUserId(foreign, userId)).thenReturn(false);

        assertThatThrownBy(() -> service.create(userId, new CreateStoryRequest("A story", null, null, null, null, null, foreign)))
                .isInstanceOf(InterviewNotFoundException.class);
        Story owned = story("Owned");
        assertThatThrownBy(() -> service.update(userId, owned.getId(), new UpdateStoryRequest(null, null, null, null, null, null, foreign)))
                .isInstanceOf(InterviewNotFoundException.class);
    }

    @Test
    void updateAppliesEveryProvidedField() {
        Story story = story("Old title", "teamwork");
        UUID interviewId = UUID.randomUUID();
        when(interviews.existsByIdAndUserId(interviewId, userId)).thenReturn(true);

        service.update(userId, story.getId(), new UpdateStoryRequest(" New title ", "S", "T", "A", "R",
                List.of("impact", "impact"), interviewId));

        assertThat(story.getTitle()).isEqualTo("New title");
        assertThat(story.getSituation()).isEqualTo("S");
        assertThat(story.getTask()).isEqualTo("T");
        assertThat(story.getAction()).isEqualTo("A");
        assertThat(story.getResult()).isEqualTo("R");
        assertThat(story.getCompetencies()).containsExactly("impact");
        assertThat(story.getInterviewId()).isEqualTo(interviewId);
    }

    @Test
    void updateWithNothingProvidedChangesNothing() {
        Story story = story("Same title", "teamwork");

        service.update(userId, story.getId(), new UpdateStoryRequest(null, null, null, null, null, null, null));

        assertThat(story.getTitle()).isEqualTo("Same title");
        assertThat(story.getCompetencies()).containsExactly("teamwork");
    }

    @Test
    void deleteChecksOwnership() {
        Story story = story("Gone");

        service.delete(userId, story.getId());

        verify(stories).deleteByIdAndUserId(story.getId(), userId);
        assertThatThrownBy(() -> service.delete(userId, UUID.randomUUID())).isInstanceOf(StoryNotFoundException.class);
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
