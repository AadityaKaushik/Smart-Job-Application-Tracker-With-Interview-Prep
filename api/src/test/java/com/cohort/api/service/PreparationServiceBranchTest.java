package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.CreatePracticeAttemptRequest;
import com.cohort.api.dto.CreatePreparationTaskRequest;
import com.cohort.api.dto.CreateQuestionRequest;
import com.cohort.api.dto.PreparationProgressResponse;
import com.cohort.api.dto.UpdatePreparationTaskRequest;
import com.cohort.api.dto.UpdateQuestionRequest;
import com.cohort.api.entity.Difficulty;
import com.cohort.api.entity.InterviewQuestion;
import com.cohort.api.entity.PracticeAttempt;
import com.cohort.api.entity.PreparationTask;
import com.cohort.api.entity.Question;
import com.cohort.api.entity.Topic;
import com.cohort.api.exception.InterviewQuestionNotFoundException;
import com.cohort.api.exception.PreparationTaskNotFoundException;
import com.cohort.api.exception.QuestionNotFoundException;
import com.cohort.api.exception.TopicNotFoundException;
import com.cohort.api.exception.TopicRequiredException;
import com.cohort.api.mapper.PreparationMapper;
import com.cohort.api.repository.InterviewQuestionRepository;
import com.cohort.api.repository.PracticeAttemptRepository;
import com.cohort.api.repository.PreparationTaskRepository;
import com.cohort.api.repository.QuestionRepository;
import com.cohort.api.repository.TopicRepository;
import com.cohort.api.service.preparation.MasteryEngine;
import com.cohort.api.service.preparation.MasteryResult;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

/** White-box tests for every branch of {@link PreparationService}. */
class PreparationServiceBranchTest {
    private TopicRepository topics;
    private QuestionRepository questions;
    private PracticeAttemptRepository attempts;
    private PreparationTaskRepository tasks;
    private InterviewQuestionRepository interviewQuestions;
    private MasteryEngine engine;
    private PreparationMapper mapper;
    private PreparationService service;

    private final UUID userId = UUID.randomUUID();
    private Topic arrays;
    private Topic design;
    private UUID arraysId;
    private UUID designId;

    @BeforeEach
    void setUp() {
        topics = mock(TopicRepository.class);
        questions = mock(QuestionRepository.class);
        attempts = mock(PracticeAttemptRepository.class);
        tasks = mock(PreparationTaskRepository.class);
        interviewQuestions = mock(InterviewQuestionRepository.class);
        engine = mock(MasteryEngine.class);
        mapper = mock(PreparationMapper.class);
        service = new PreparationService(topics, questions, attempts, tasks, interviewQuestions, engine, mapper);

        arrays = topic("Arrays", "arrays", Topic.Category.dsa);
        design = topic("Caching", "caching", Topic.Category.system_design);
        arraysId = arrays.getId();
        designId = design.getId();
        when(topics.findById(arraysId)).thenReturn(Optional.of(arrays));
        when(topics.findById(designId)).thenReturn(Optional.of(design));
        when(questions.save(any(Question.class))).thenAnswer(invocation -> {
            Question saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                set(saved, "id", UUID.randomUUID());
            }
            return saved;
        });
        when(tasks.save(any(PreparationTask.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(attempts.save(any(PracticeAttempt.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Topic topic(String name, String slug, Topic.Category category) {
        Topic topic = mock(Topic.class);
        when(topic.getId()).thenReturn(UUID.randomUUID());
        when(topic.getName()).thenReturn(name);
        when(topic.getSlug()).thenReturn(slug);
        when(topic.getCategory()).thenReturn(category);
        when(topic.getDefaultDifficulty()).thenReturn(Difficulty.medium);
        return topic;
    }

    private Question ownedQuestion(UUID topicId) {
        Question question = Question.ownedByUser(userId, topicId, "Explain this", Question.Category.dsa);
        question.setDifficulty(Difficulty.easy);
        set(question, "id", UUID.randomUUID());
        return question;
    }

    private Question systemQuestion(UUID topicId) {
        Question question = ownedQuestion(topicId);
        set(question, "isSystem", true);
        set(question, "userId", null);
        return question;
    }

    // --- topics ---------------------------------------------------------------------------------------------------

    @Test
    void topicsAndTheirPrerequisiteGraphAreMapped() {
        when(topics.findAllByOrderByCategoryAscNameAsc()).thenReturn(List.of(arrays, design));
        TopicRepository.TopicPrerequisiteEdge edge = mock(TopicRepository.TopicPrerequisiteEdge.class);
        when(edge.getTopicId()).thenReturn(designId);
        when(edge.getPrerequisiteTopicId()).thenReturn(arraysId);
        when(topics.findAllPrerequisiteEdges()).thenReturn(List.of(edge));

        assertThat(service.listTopics()).hasSize(2);
        assertThat(service.topicGraph().edges()).hasSize(1);
    }

    // --- questions ------------------------------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void listQuestionsResolvesEachTopicNameOnce() {
        Question first = ownedQuestion(arraysId);
        Question second = ownedQuestion(arraysId);
        when(questions.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(first, second), PageRequest.of(0, 10), 2));

        assertThat(service.listQuestions(userId, Question.Category.dsa, arraysId, Difficulty.easy, false, "arr", 0, 10)
                .total()).isEqualTo(2);

        verify(topics, org.mockito.Mockito.times(1)).findById(arraysId);
    }

    @Test
    void aQuestionIsVisibleWhenItIsSharedOrOwnedAndHiddenOtherwise() {
        Question shared = systemQuestion(arraysId);
        Question mine = ownedQuestion(arraysId);
        Question theirs = ownedQuestion(arraysId);
        set(theirs, "userId", UUID.randomUUID());
        when(questions.findById(shared.getId())).thenReturn(Optional.of(shared));
        when(questions.findById(mine.getId())).thenReturn(Optional.of(mine));
        when(questions.findById(theirs.getId())).thenReturn(Optional.of(theirs));

        service.getVisibleQuestion(userId, shared.getId());
        service.getVisibleQuestion(userId, mine.getId());
        assertThatThrownBy(() -> service.getVisibleQuestion(userId, theirs.getId())).isInstanceOf(QuestionNotFoundException.class);
        assertThatThrownBy(() -> service.getVisibleQuestion(userId, UUID.randomUUID())).isInstanceOf(QuestionNotFoundException.class);
    }

    @Test
    void aMissingTopicNameIsReportedAsNull() {
        Question orphan = ownedQuestion(UUID.randomUUID());
        when(questions.findById(orphan.getId())).thenReturn(Optional.of(orphan));
        when(topics.findById(orphan.getTopicId())).thenReturn(Optional.empty());

        service.getVisibleQuestion(userId, orphan.getId());

        verify(mapper).toResponse(orphan, (String) null);
    }

    @Test
    void createQuestionNeedsAnExistingTopic() {
        service.createQuestion(userId, new CreateQuestionRequest(arraysId, "Why?", Question.Category.dsa, Difficulty.hard));
        verify(questions).save(any(Question.class));

        assertThatThrownBy(() -> service.createQuestion(userId,
                new CreateQuestionRequest(UUID.randomUUID(), "Why?", Question.Category.dsa, null)))
                .isInstanceOf(TopicNotFoundException.class);
    }

    @Test
    void forkingCopiesAVisibleQuestionIntoTheUsersBank() {
        Question source = systemQuestion(arraysId);
        when(questions.findById(source.getId())).thenReturn(Optional.of(source));

        service.forkQuestion(userId, source.getId());

        ArgumentCaptor<Question> saved = ArgumentCaptor.forClass(Question.class);
        verify(questions).save(saved.capture());
        assertThat(saved.getValue().getSourceQuestionId()).isEqualTo(source.getId());
        assertThat(saved.getValue().getDifficulty()).isEqualTo(Difficulty.easy);
    }

    @Test
    void updatingAQuestionAppliesOnlyTheProvidedFields() {
        Question question = ownedQuestion(arraysId);
        when(questions.findByIdAndUserId(question.getId(), userId)).thenReturn(Optional.of(question));

        service.updateQuestion(userId, question.getId(),
                new UpdateQuestionRequest(designId, "New text", Question.Category.technical, Difficulty.hard));
        assertThat(question.getTopicId()).isEqualTo(designId);
        assertThat(question.getQuestionText()).isEqualTo("New text");
        assertThat(question.getCategory()).isEqualTo(Question.Category.technical);
        assertThat(question.getDifficulty()).isEqualTo(Difficulty.hard);

        service.updateQuestion(userId, question.getId(), new UpdateQuestionRequest(null, null, null, null));
        assertThat(question.getQuestionText()).isEqualTo("New text");

        assertThatThrownBy(() -> service.updateQuestion(userId, question.getId(),
                new UpdateQuestionRequest(UUID.randomUUID(), null, null, null))).isInstanceOf(TopicNotFoundException.class);
        assertThatThrownBy(() -> service.updateQuestion(userId, UUID.randomUUID(),
                new UpdateQuestionRequest(null, null, null, null))).isInstanceOf(QuestionNotFoundException.class);
    }

    @Test
    void deletingAQuestionRemovesOnlyOneTheUserOwns() {
        Question question = ownedQuestion(arraysId);
        when(questions.findByIdAndUserId(question.getId(), userId)).thenReturn(Optional.of(question));

        service.deleteQuestion(userId, question.getId());

        verify(questions).delete(question);
        assertThatThrownBy(() -> service.deleteQuestion(userId, UUID.randomUUID())).isInstanceOf(QuestionNotFoundException.class);
    }

    // --- saving an interview question -----------------------------------------------------------------------------

    private InterviewQuestion asked(UUID topicId, InterviewQuestion.Difficulty difficulty) {
        InterviewQuestion asked = new InterviewQuestion(UUID.randomUUID(), userId, "How does TCP work?",
                InterviewQuestion.Category.technical);
        asked.setTopicId(topicId);
        asked.setDifficulty(difficulty);
        set(asked, "id", UUID.randomUUID());
        when(interviewQuestions.findByIdAndUserId(asked.getId(), userId)).thenReturn(Optional.of(asked));
        return asked;
    }

    @Test
    void savingAnUnknownInterviewQuestionFails() {
        assertThatThrownBy(() -> service.saveInterviewQuestionToBank(userId, UUID.randomUUID(), null))
                .isInstanceOf(InterviewQuestionNotFoundException.class);
    }

    @Test
    void savingTwiceReturnsTheSameCopy() {
        InterviewQuestion asked = asked(arraysId, null);
        Question copy = ownedQuestion(arraysId);
        asked.setLinkedQuestionId(copy.getId());
        when(questions.findById(copy.getId())).thenReturn(Optional.of(copy));

        PreparationService.SavedQuestion result = service.saveInterviewQuestionToBank(userId, asked.getId(), null);

        assertThat(result.created()).isFalse();
        verify(questions, never()).save(any());
    }

    @Test
    void aLinkedCopyThatIsGoneOrBelongsToSomeoneElseIsReplaced() {
        InterviewQuestion gone = asked(arraysId, InterviewQuestion.Difficulty.hard);
        gone.setLinkedQuestionId(UUID.randomUUID());
        when(questions.findById(gone.getLinkedQuestionId())).thenReturn(Optional.empty());
        assertThat(service.saveInterviewQuestionToBank(userId, gone.getId(), null).created()).isTrue();

        InterviewQuestion foreign = asked(arraysId, null);
        Question someoneElses = ownedQuestion(arraysId);
        set(someoneElses, "userId", UUID.randomUUID());
        foreign.setLinkedQuestionId(someoneElses.getId());
        when(questions.findById(someoneElses.getId())).thenReturn(Optional.of(someoneElses));
        assertThat(service.saveInterviewQuestionToBank(userId, foreign.getId(), null).created()).isTrue();
    }

    @Test
    void theRequestedTopicWinsAndFillsInAMissingTopicOnTheAskedQuestion() {
        InterviewQuestion noTopic = asked(null, InterviewQuestion.Difficulty.medium);

        service.saveInterviewQuestionToBank(userId, noTopic.getId(), designId);

        assertThat(noTopic.getTopicId()).isEqualTo(designId);
        assertThat(noTopic.getLinkedQuestionId()).isNotNull();
        verify(interviewQuestions).save(noTopic);

        InterviewQuestion hasTopic = asked(arraysId, null);
        service.saveInterviewQuestionToBank(userId, hasTopic.getId(), designId);
        assertThat(hasTopic.getTopicId()).isEqualTo(arraysId);
    }

    @Test
    void aTopicIsRequiredAndMustExist() {
        InterviewQuestion noTopic = asked(null, null);
        assertThatThrownBy(() -> service.saveInterviewQuestionToBank(userId, noTopic.getId(), null))
                .isInstanceOf(TopicRequiredException.class);
        assertThatThrownBy(() -> service.saveInterviewQuestionToBank(userId, noTopic.getId(), UUID.randomUUID()))
                .isInstanceOf(TopicNotFoundException.class);
    }

    // --- practice attempts ----------------------------------------------------------------------------------------

    @Test
    void anAttemptDefaultsToNowButKeepsAnExplicitTime() {
        Question question = systemQuestion(arraysId);
        when(questions.findById(question.getId())).thenReturn(Optional.of(question));
        Instant explicit = Instant.parse("2026-02-02T10:00:00Z");

        service.recordAttempt(userId, question.getId(),
                new CreatePracticeAttemptRequest(PracticeAttempt.Status.confident, (short) 4, 12, "notes", explicit));
        service.recordAttempt(userId, question.getId(),
                new CreatePracticeAttemptRequest(PracticeAttempt.Status.needs_review, null, null, null, null));

        ArgumentCaptor<PracticeAttempt> saved = ArgumentCaptor.forClass(PracticeAttempt.class);
        verify(attempts, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(0).getAttemptedAt()).isEqualTo(explicit);
        assertThat(saved.getAllValues().get(1).getAttemptedAt()).isNotNull();
    }

    @Test
    void listingAttemptsChecksTheQuestionIsVisible() {
        Question question = systemQuestion(arraysId);
        when(questions.findById(question.getId())).thenReturn(Optional.of(question));
        when(attempts.findAllByUserIdAndQuestionIdOrderByAttemptedAtDesc(userId, question.getId()))
                .thenReturn(List.of(new PracticeAttempt(userId, question.getId(), PracticeAttempt.Status.confident, Instant.now())));

        assertThat(service.listAttempts(userId, question.getId())).hasSize(1);
    }

    // --- tasks ----------------------------------------------------------------------------------------------------

    private PreparationTask task(UUID topicId, PreparationTask.Status status) {
        PreparationTask task = new PreparationTask(userId, topicId, "Study");
        task.setStatus(status);
        set(task, "id", UUID.randomUUID());
        when(tasks.findByIdAndUserId(task.getId(), userId)).thenReturn(Optional.of(task));
        return task;
    }

    @Test
    void createTaskNeedsAnExistingTopic() {
        service.createTask(userId, new CreatePreparationTaskRequest(arraysId, "Study", "desc", LocalDate.now(), 30));
        verify(tasks).save(any(PreparationTask.class));

        assertThatThrownBy(() -> service.createTask(userId,
                new CreatePreparationTaskRequest(UUID.randomUUID(), "Study", null, null, null)))
                .isInstanceOf(TopicNotFoundException.class);
    }

    @Test
    void listTasksResolvesEachTopicNameOnce() {
        when(tasks.findAllByUserIdOrderByDueDateAscCreatedAtDesc(userId)).thenReturn(List.of(
                new PreparationTask(userId, arraysId, "One"), new PreparationTask(userId, arraysId, "Two")));

        assertThat(service.listTasks(userId)).hasSize(2);
        verify(topics, org.mockito.Mockito.times(1)).findById(arraysId);
    }

    @Test
    void updatingATaskAppliesEveryProvidedFieldAndTracksCompletion() {
        PreparationTask task = task(arraysId, PreparationTask.Status.open);

        service.updateTask(userId, task.getId(), new UpdatePreparationTaskRequest(designId, "Renamed", "Why",
                LocalDate.of(2026, 9, 1), 45, PreparationTask.Status.completed));

        assertThat(task.getTopicId()).isEqualTo(designId);
        assertThat(task.getTitle()).isEqualTo("Renamed");
        assertThat(task.getDescription()).isEqualTo("Why");
        assertThat(task.getDueDate()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(task.getEstimatedEffortMinutes()).isEqualTo(45);
        assertThat(task.getStatus()).isEqualTo(PreparationTask.Status.completed);
        assertThat(task.getCompletedAt()).isNotNull();

        service.updateTask(userId, task.getId(), new UpdatePreparationTaskRequest(null, null, null, null, null, PreparationTask.Status.open));
        assertThat(task.getCompletedAt()).isNull();
    }

    @Test
    void updatingATaskWithTheSameStatusOrNothingLeavesItAlone() {
        PreparationTask task = task(arraysId, PreparationTask.Status.open);
        Instant before = task.getCompletedAt();

        service.updateTask(userId, task.getId(), new UpdatePreparationTaskRequest(null, null, null, null, null, PreparationTask.Status.open));
        service.updateTask(userId, task.getId(), new UpdatePreparationTaskRequest(null, null, null, null, null, null));

        assertThat(task.getCompletedAt()).isEqualTo(before);
        assertThatThrownBy(() -> service.updateTask(userId, task.getId(),
                new UpdatePreparationTaskRequest(UUID.randomUUID(), null, null, null, null, null)))
                .isInstanceOf(TopicNotFoundException.class);
        assertThatThrownBy(() -> service.updateTask(userId, UUID.randomUUID(),
                new UpdatePreparationTaskRequest(null, null, null, null, null, null)))
                .isInstanceOf(PreparationTaskNotFoundException.class);
    }

    @Test
    void deletingATaskChecksOwnership() {
        PreparationTask task = task(arraysId, PreparationTask.Status.open);

        service.deleteTask(userId, task.getId());

        verify(tasks).deleteByIdAndUserId(task.getId(), userId);
        assertThatThrownBy(() -> service.deleteTask(userId, UUID.randomUUID())).isInstanceOf(PreparationTaskNotFoundException.class);
    }

    // --- progress -------------------------------------------------------------------------------------------------

    @Test
    void progressSummarisesEachCategoryWithEvidenceOnlyWhereThereIsEnough() {
        when(topics.findAllByOrderByCategoryAscNameAsc()).thenReturn(List.of(arrays, design));
        UUID question = UUID.randomUUID();
        PracticeAttempt withConfidence = new PracticeAttempt(userId, question, PracticeAttempt.Status.confident, Instant.now());
        withConfidence.setConfidence((short) 4);
        PracticeAttempt withoutConfidence = new PracticeAttempt(userId, question, PracticeAttempt.Status.confident, Instant.now());
        PracticeAttempt unknownQuestion = new PracticeAttempt(userId, UUID.randomUUID(), PracticeAttempt.Status.confident, Instant.now());
        unknownQuestion.setConfidence((short) 3);
        when(attempts.findAllByUserId(userId)).thenReturn(List.of(withConfidence, withoutConfidence, unknownQuestion));
        Question practiced = ownedQuestion(arraysId);
        set(practiced, "id", question);
        when(questions.findAllById(anyList())).thenReturn(List.of(practiced));

        InterviewQuestion rated = new InterviewQuestion(UUID.randomUUID(), userId, "Q", InterviewQuestion.Category.dsa);
        rated.setTopicId(designId);
        rated.setSelfRating((short) 4);
        when(interviewQuestions.findAllByUserIdAndTopicIdIsNotNullAndSelfRatingIsNotNull(userId)).thenReturn(List.of(rated));

        PreparationTask done = new PreparationTask(userId, arraysId, "Done");
        done.setStatus(PreparationTask.Status.completed);
        PreparationTask open = new PreparationTask(userId, arraysId, "Open");
        when(tasks.findAllByUserId(userId)).thenReturn(List.of(done, open));

        when(engine.computeMastery(anyList(), anyList(), any(), any())).thenAnswer(invocation -> {
            List<?> practice = invocation.getArgument(0);
            return practice.isEmpty() ? new MasteryResult(0, 0, 0, false) : new MasteryResult(0.6, 0.5, 3, true);
        });

        PreparationProgressResponse progress = service.progress(userId);

        assertThat(progress.topics()).hasSize(2);
        assertThat(progress.categories()).hasSize(2); // only the two categories that have topics
        var dsa = progress.categories().stream().filter(c -> c.category() == Topic.Category.dsa).findFirst().orElseThrow();
        assertThat(dsa.tasksTotal()).isEqualTo(2);
        assertThat(dsa.tasksCompleted()).isEqualTo(1);
        assertThat(dsa.averageMastery()).isEqualTo(0.5);
        var systemDesign = progress.categories().stream().filter(c -> c.category() == Topic.Category.system_design).findFirst().orElseThrow();
        assertThat(systemDesign.averageMastery()).isNull();
    }

    @Test
    void progressWithNoAttemptsSkipsThePracticeLookup() {
        when(topics.findAllByOrderByCategoryAscNameAsc()).thenReturn(List.of());
        when(attempts.findAllByUserId(userId)).thenReturn(List.of());
        when(tasks.findAllByUserId(userId)).thenReturn(List.of());
        when(interviewQuestions.findAllByUserIdAndTopicIdIsNotNullAndSelfRatingIsNotNull(userId)).thenReturn(List.of());

        assertThat(service.progress(userId).categories()).isEmpty();
        verify(questions, never()).findAllById(any());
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
