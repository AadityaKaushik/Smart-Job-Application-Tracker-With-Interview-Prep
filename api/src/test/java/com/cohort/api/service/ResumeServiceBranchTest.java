package com.cohort.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cohort.api.dto.CreateResumeRequest;
import com.cohort.api.dto.UpdateResumeRequest;
import com.cohort.api.entity.Resume;
import com.cohort.api.entity.ResumeSection;
import com.cohort.api.exception.ResumeFileNotFoundException;
import com.cohort.api.exception.ResumeNotFoundException;
import com.cohort.api.mapper.ResumeMapper;
import com.cohort.api.repository.ResumeRepository;
import com.cohort.api.repository.ResumeSectionRepository;
import com.cohort.api.service.resume.ResumePdfBuilder;
import com.cohort.api.service.resume.storage.FileStorageStrategy;
import com.cohort.api.service.resume.storage.FileUpload;
import com.cohort.api.service.resume.storage.StoredFile;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** White-box tests for every branch of {@link ResumeService}. */
class ResumeServiceBranchTest {
    private ResumeRepository resumes;
    private ResumeSectionRepository sections;
    private FileStorageStrategy storage;
    private ResumeMapper mapper;
    private ResumePdfBuilder pdf;
    private ResumeService service;

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        resumes = mock(ResumeRepository.class);
        sections = mock(ResumeSectionRepository.class);
        storage = mock(FileStorageStrategy.class);
        mapper = mock(ResumeMapper.class);
        pdf = mock(ResumePdfBuilder.class);
        service = new ResumeService(resumes, sections, storage, mapper, pdf);
        when(resumes.save(any(Resume.class))).thenAnswer(invocation -> {
            Resume saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                set(saved, "id", UUID.randomUUID());
            }
            return saved;
        });
    }

    private Resume resume(String name, String versionLabel) {
        Resume resume = new Resume(userId, name);
        resume.setVersionLabel(versionLabel);
        set(resume, "id", UUID.randomUUID());
        when(resumes.findByIdAndUserId(resume.getId(), userId)).thenReturn(Optional.of(resume));
        return resume;
    }

    @Test
    void createClearsTheOldDefaultOnlyWhenTheNewOneWantsToBeDefault() {
        service.create(userId, new CreateResumeRequest("Main", "v1", "Engineer", "Summary", true));
        verify(resumes).clearDefaultForUser(userId);

        org.mockito.Mockito.clearInvocations(resumes);
        service.create(userId, new CreateResumeRequest("Other", null, null, null, null));
        verify(resumes, never()).clearDefaultForUser(any());

        ArgumentCaptor<Resume> saved = ArgumentCaptor.forClass(Resume.class);
        verify(resumes).save(saved.capture());
        assertThat(saved.getValue().isDefault()).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void listSortsByNameOrByCreationDateInEitherDirection() {
        when(resumes.findAllByUserId(any(UUID.class), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 5), 0));

        service.list(userId, 0, 5, "name", "asc");
        service.list(userId, 0, 5, "other", null);
        service.list(userId, 0, 5, null, "ASC");

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(resumes, org.mockito.Mockito.times(3)).findAllByUserId(any(UUID.class), pageable.capture());
        Sort byName = pageable.getAllValues().get(0).getSort();
        assertThat(byName.getOrderFor("name").getDirection()).isEqualTo(Sort.Direction.ASC);
        Sort byCreatedDesc = pageable.getAllValues().get(1).getSort();
        assertThat(byCreatedDesc.getOrderFor("createdAt").getDirection()).isEqualTo(Sort.Direction.DESC);
        Sort byCreatedAsc = pageable.getAllValues().get(2).getSort();
        assertThat(byCreatedAsc.getOrderFor("createdAt").getDirection()).isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void getByIdReturnsTheOwnedResumeOrThrows() {
        Resume owned = resume("Main", null);

        service.getById(userId, owned.getId());

        verify(mapper).toDetail(owned);
        assertThatThrownBy(() -> service.getById(userId, UUID.randomUUID())).isInstanceOf(ResumeNotFoundException.class);
    }

    @Test
    void updateAppliesEveryProvidedFieldAndClearsTheOldDefault() {
        Resume resume = resume("Main", null);

        service.update(userId, resume.getId(), new UpdateResumeRequest("Renamed", "v3", "Staff", "New summary", true));

        assertThat(resume.getName()).isEqualTo("Renamed");
        assertThat(resume.getVersionLabel()).isEqualTo("v3");
        assertThat(resume.getTargetRole()).isEqualTo("Staff");
        assertThat(resume.getSummary()).isEqualTo("New summary");
        assertThat(resume.isDefault()).isTrue();
        verify(resumes).clearDefaultForUser(userId);
    }

    @Test
    void updateWithNothingProvidedLeavesTheResumeAlone() {
        Resume resume = resume("Main", "v1");

        service.update(userId, resume.getId(), new UpdateResumeRequest(null, null, null, null, false));

        assertThat(resume.getName()).isEqualTo("Main");
        assertThat(resume.getVersionLabel()).isEqualTo("v1");
        assertThat(resume.isDefault()).isFalse();
        verify(resumes, never()).clearDefaultForUser(any());
    }

    @Test
    void deleteRemovesTheStoredFileOnlyWhenThereIsOne() {
        Resume withFile = resume("With file", null);
        withFile.applyStoredFile("key-1", "cv.pdf", "application/pdf", 10L);
        Resume withoutFile = resume("No file", null);

        service.delete(userId, withFile.getId());
        verify(storage).delete("key-1");

        service.delete(userId, withoutFile.getId());
        verify(storage, org.mockito.Mockito.times(1)).delete(any());
        verify(resumes).deleteByIdAndUserId(withoutFile.getId(), userId);
    }

    @Test
    void uploadingAReplacementDeletesThePreviousFileAfterStoringTheNewOne() {
        Resume resume = resume("Main", null);
        resume.applyStoredFile("old-key", "old.pdf", "application/pdf", 5L);
        when(storage.store(any(UUID.class), any(FileUpload.class))).thenReturn(new StoredFile("new-key", "new.pdf", "application/pdf", 9L));

        service.uploadFile(userId, resume.getId(), "new.pdf", "application/pdf", new byte[] {1});

        assertThat(resume.getFilePath()).isEqualTo("new-key");
        verify(storage).delete("old-key");
    }

    @Test
    void aFirstUploadHasNothingToDelete() {
        Resume resume = resume("Main", null);
        when(storage.store(any(UUID.class), any(FileUpload.class))).thenReturn(new StoredFile("key", "a.pdf", "application/pdf", 1L));

        service.uploadFile(userId, resume.getId(), "a.pdf", "application/pdf", new byte[] {1});

        verify(storage, never()).delete(any());
    }

    @Test
    void downloadNeedsAFileToExist() {
        Resume withFile = resume("With", null);
        withFile.applyStoredFile("key", "cv.pdf", "application/pdf", 3L);
        when(storage.load("key")).thenReturn(new byte[] {7, 7});
        Resume withoutFile = resume("Without", null);

        ResumeService.DownloadableFile file = service.downloadFile(userId, withFile.getId());

        assertThat(file.originalFilename()).isEqualTo("cv.pdf");
        assertThat(file.content()).containsExactly(7, 7);
        assertThatThrownBy(() -> service.downloadFile(userId, withoutFile.getId())).isInstanceOf(ResumeFileNotFoundException.class);
    }

    @Test
    void exportPdfSanitisesTheFilename() {
        Resume resume = resume("My CV / 2026!", null);
        when(sections.findByResumeIdOrderBySortOrder(resume.getId())).thenReturn(List.of());
        when(pdf.build(any(Resume.class), any())).thenReturn(new byte[] {1});

        assertThat(service.exportPdf(userId, resume.getId()).originalFilename()).isEqualTo("My_CV_2026_.pdf");
    }

    @Test
    void cloneNumbersTheNextVersionAndCopiesEverySection() {
        Resume source = resume("Main", "v3");
        source.setTargetRole("Engineer");
        source.setSummary("Summary");
        ResumeSection section = new ResumeSection(source.getId(), ResumeSection.SectionType.experience);
        section.setTitle("Dev");
        section.setSortOrder(2);
        when(sections.findByResumeIdOrderBySortOrder(source.getId())).thenReturn(List.of(section));

        service.clone(userId, source.getId());

        ArgumentCaptor<Resume> clone = ArgumentCaptor.forClass(Resume.class);
        verify(resumes).save(clone.capture());
        assertThat(clone.getValue().getVersionLabel()).isEqualTo("v4");
        assertThat(clone.getValue().getParentResumeId()).isEqualTo(source.getId());
        ArgumentCaptor<ResumeSection> copy = ArgumentCaptor.forClass(ResumeSection.class);
        verify(sections).save(copy.capture());
        assertThat(copy.getValue().getTitle()).isEqualTo("Dev");
        assertThat(copy.getValue().getSortOrder()).isEqualTo(2);
    }

    @Test
    void cloneLabelsDependOnTheSourceLabel() {
        for (String[] pair : new String[][] {{null, "v2"}, {"  ", "v2"}, {"V9", "v10"}, {"draft", "draft copy"}}) {
            Resume source = resume("Main", pair[0]);
            when(sections.findByResumeIdOrderBySortOrder(source.getId())).thenReturn(List.of());
            org.mockito.Mockito.clearInvocations(resumes);

            service.clone(userId, source.getId());

            ArgumentCaptor<Resume> clone = ArgumentCaptor.forClass(Resume.class);
            verify(resumes).save(clone.capture());
            assertThat(clone.getValue().getVersionLabel()).as("from %s", pair[0]).isEqualTo(pair[1]);
        }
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
