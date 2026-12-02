package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.ReorderResumeSectionsRequest;
import com.cohort.api.dto.ResumeSectionRequest;
import com.cohort.api.entity.Resume;
import com.cohort.api.entity.ResumeSection;
import com.cohort.api.exception.ResumeNotFoundException;
import com.cohort.api.exception.ResumeSectionNotFoundException;
import com.cohort.api.repository.ResumeRepository;
import com.cohort.api.repository.ResumeSectionRepository;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** White-box tests for every branch of {@link ResumeSectionService}. */
class ResumeSectionServiceBranchTest {
    private ResumeRepository resumes;
    private ResumeSectionRepository sections;
    private ResumeSectionService service;

    private final UUID userId = UUID.randomUUID();
    private UUID resumeId;
    private ResumeSection first;
    private ResumeSection second;

    @BeforeEach
    void setUp() {
        resumes = mock(ResumeRepository.class);
        sections = mock(ResumeSectionRepository.class);
        service = new ResumeSectionService(resumes, sections);

        Resume resume = new Resume(userId, "Main");
        resumeId = UUID.randomUUID();
        set(resume, "id", resumeId);
        when(resumes.findByIdAndUserId(resumeId, userId)).thenReturn(Optional.of(resume));
        first = section(ResumeSection.SectionType.experience, 0);
        second = section(ResumeSection.SectionType.project, 1);
        when(sections.findByResumeIdOrderBySortOrder(resumeId)).thenReturn(List.of(first, second));
        when(sections.save(any(ResumeSection.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private ResumeSection section(ResumeSection.SectionType type, int order) {
        ResumeSection section = new ResumeSection(resumeId, type);
        section.setSortOrder(order);
        set(section, "id", UUID.randomUUID());
        when(sections.findById(section.getId())).thenReturn(Optional.of(section));
        return section;
    }

    @Test
    void listAndAddRequireAnOwnedResume() {
        assertThat(service.list(userId, resumeId)).hasSize(2);

        ResumeSectionRequest request = new ResumeSectionRequest(ResumeSection.SectionType.skill, "Skills", "Self",
                LocalDate.of(2020, 1, 1), LocalDate.of(2021, 1, 1), "Java");
        var added = service.add(userId, resumeId, request);
        assertThat(added.sortOrder()).isEqualTo(2);
        assertThat(added.title()).isEqualTo("Skills");

        UUID unknown = UUID.randomUUID();
        assertThatThrownBy(() -> service.list(userId, unknown)).isInstanceOf(ResumeNotFoundException.class);
    }

    @Test
    void updateRejectsASectionFromAnotherResumeOrOneThatDoesNotExist() {
        ResumeSectionRequest request = new ResumeSectionRequest(ResumeSection.SectionType.experience, "T", null, null, null, null);
        assertThat(service.update(userId, resumeId, first.getId(), request).title()).isEqualTo("T");

        ResumeSection foreign = new ResumeSection(UUID.randomUUID(), ResumeSection.SectionType.experience);
        set(foreign, "id", UUID.randomUUID());
        when(sections.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        assertThatThrownBy(() -> service.update(userId, resumeId, foreign.getId(), request)).isInstanceOf(ResumeSectionNotFoundException.class);
        assertThatThrownBy(() -> service.update(userId, resumeId, UUID.randomUUID(), request)).isInstanceOf(ResumeSectionNotFoundException.class);
    }

    @Test
    void deleteRenumbersTheRemainingSections() {
        service.delete(userId, resumeId, first.getId());

        verify(sections).delete(first);
        assertThat(second.getSortOrder()).isZero();
        verify(sections).saveAll(anyList());
    }

    @Test
    void reorderAppliesTheNewOrder() {
        var result = service.reorder(userId, resumeId, new ReorderResumeSectionsRequest(List.of(second.getId(), first.getId())));

        assertThat(second.getSortOrder()).isZero();
        assertThat(first.getSortOrder()).isEqualTo(1);
        assertThat(result).hasSize(2);
    }

    @Test
    void reorderRejectsAMissingExtraOrUnknownSectionId() {
        assertThatThrownBy(() -> service.reorder(userId, resumeId, new ReorderResumeSectionsRequest(List.of(first.getId()))))
                .isInstanceOf(ResumeSectionNotFoundException.class);
        assertThatThrownBy(() -> service.reorder(userId, resumeId,
                new ReorderResumeSectionsRequest(new ArrayList<>(List.of(first.getId(), UUID.randomUUID())))))
                .isInstanceOf(ResumeSectionNotFoundException.class);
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
