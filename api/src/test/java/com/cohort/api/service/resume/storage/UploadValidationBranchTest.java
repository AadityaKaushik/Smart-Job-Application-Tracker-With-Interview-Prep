package com.cohort.api.service.resume.storage;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cohort.api.exception.InvalidFileException;
import com.cohort.api.service.resume.storage.validation.ExtensionValidationHandler;
import com.cohort.api.service.resume.storage.validation.MagicByteValidationHandler;
import com.cohort.api.service.resume.storage.validation.MimeTypeValidationHandler;
import org.junit.jupiter.api.Test;

/** Branch coverage for the upload checks: file extension, declared type and the first bytes of the file. */
class UploadValidationBranchTest {
    private final byte[] pdf = {'%', 'P', 'D', 'F', '-', '1'};

    @Test
    void theExtensionMustBePdfDocOrDocx() {
        ExtensionValidationHandler handler = new ExtensionValidationHandler();

        assertThatCode(() -> handler.handle(new FileUpload("cv.PDF", "application/pdf", pdf))).doesNotThrowAnyException();
        assertThatCode(() -> handler.handle(new FileUpload("cv.docx", "application/pdf", pdf))).doesNotThrowAnyException();
        assertThatThrownBy(() -> handler.handle(new FileUpload("cv.exe", "application/pdf", pdf))).isInstanceOf(InvalidFileException.class);
        assertThatThrownBy(() -> handler.handle(new FileUpload("cv", "application/pdf", pdf))).isInstanceOf(InvalidFileException.class);
        assertThatThrownBy(() -> handler.handle(new FileUpload("cv.", "application/pdf", pdf))).isInstanceOf(InvalidFileException.class);
        assertThatThrownBy(() -> handler.handle(new FileUpload(null, "application/pdf", pdf))).isInstanceOf(InvalidFileException.class);
    }

    @Test
    void theDeclaredContentTypeMustBeAllowedIgnoringCase() {
        MimeTypeValidationHandler handler = new MimeTypeValidationHandler();

        assertThatCode(() -> handler.handle(new FileUpload("cv.pdf", "Application/PDF", pdf))).doesNotThrowAnyException();
        assertThatThrownBy(() -> handler.handle(new FileUpload("cv.pdf", "text/html", pdf))).isInstanceOf(InvalidFileException.class);
        assertThatThrownBy(() -> handler.handle(new FileUpload("cv.pdf", null, pdf))).isInstanceOf(InvalidFileException.class);
    }

    @Test
    void theFileMustStartWithAPdfZipOrOfficeSignature() {
        MagicByteValidationHandler handler = new MagicByteValidationHandler();
        byte[] zip = {'P', 'K', 3, 4, 0};
        byte[] ole2 = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};

        assertThatCode(() -> handler.handle(new FileUpload("a.pdf", "application/pdf", pdf))).doesNotThrowAnyException();
        assertThatCode(() -> handler.handle(new FileUpload("a.docx", "application/zip", zip))).doesNotThrowAnyException();
        assertThatCode(() -> handler.handle(new FileUpload("a.doc", "application/msword", ole2))).doesNotThrowAnyException();
        assertThatThrownBy(() -> handler.handle(new FileUpload("a.pdf", "application/pdf", new byte[] {'M', 'Z', 0, 0, 0})))
                .isInstanceOf(InvalidFileException.class);
        assertThatThrownBy(() -> handler.handle(new FileUpload("a.pdf", "application/pdf", new byte[] {'%'}))).isInstanceOf(InvalidFileException.class);
        assertThatThrownBy(() -> handler.handle(new FileUpload("a.pdf", "application/pdf", null))).isInstanceOf(InvalidFileException.class);
    }
}
