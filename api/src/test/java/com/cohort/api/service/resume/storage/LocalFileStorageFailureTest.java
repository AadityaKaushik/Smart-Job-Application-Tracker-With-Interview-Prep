package com.cohort.api.service.resume.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cohort.api.exception.FileStorageException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The failure paths of the local file store. */
class LocalFileStorageFailureTest {
    @TempDir
    Path root;

    @Test
    void aStorageRootThatCannotBeCreatedFailsAtStartup() throws Exception {
        Path file = Files.createFile(root.resolve("not-a-directory"));

        assertThatThrownBy(() -> new LocalFileStorageImpl(file.resolve("inside").toString()))
                .isInstanceOf(UncheckedIOException.class).hasMessageContaining("resume storage directory");
    }

    @Test
    void aStoreThatCannotWriteIsReportedWithTheOwner() throws Exception {
        LocalFileStorageImpl storage = new LocalFileStorageImpl(root.resolve("store").toString());
        Path store = root.resolve("store");
        Files.setPosixFilePermissions(store, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            UUID owner = UUID.randomUUID();

            assertThatThrownBy(() -> storage.store(owner, new FileUpload("cv.pdf", "application/pdf", new byte[] {1})))
                    .isInstanceOf(FileStorageException.class).hasMessageContaining(owner.toString());
        } finally {
            Files.setPosixFilePermissions(store, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    @Test
    void aFileThatCannotBeDeletedIsReported() throws Exception {
        LocalFileStorageImpl storage = new LocalFileStorageImpl(root.resolve("store").toString());
        Path folder = Files.createDirectories(root.resolve("store").resolve("owner"));
        Files.writeString(folder.resolve("child"), "x");

        assertThatThrownBy(() -> storage.delete("owner")).isInstanceOf(FileStorageException.class).hasMessageContaining("owner");
    }

    @Test
    void aBlankOrEscapingKeyIsRefused() {
        LocalFileStorageImpl storage = new LocalFileStorageImpl(root.resolve("store").toString());

        assertThatThrownBy(() -> storage.load(null)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("blank");
        assertThatThrownBy(() -> storage.delete("   ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.load("../outside")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("escapes");
        assertThat(root.resolve("store")).isDirectory();
    }
}
