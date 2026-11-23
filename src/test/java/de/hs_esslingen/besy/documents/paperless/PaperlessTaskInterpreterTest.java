package de.hs_esslingen.besy.documents.paperless;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.hs_esslingen.besy.documents.DocumentErrorCode;
import de.hs_esslingen.besy.documents.paperless.PaperlessTaskInterpreter.Outcome;
import de.hs_esslingen.besy.documents.paperless.PaperlessTaskInterpreter.Outcome.DuplicateOf;
import de.hs_esslingen.besy.documents.paperless.PaperlessTaskInterpreter.Outcome.Failed;
import de.hs_esslingen.besy.documents.paperless.PaperlessTaskInterpreter.Outcome.Pending;
import de.hs_esslingen.besy.documents.paperless.PaperlessTaskInterpreter.Outcome.Succeeded;

class PaperlessTaskInterpreterTest {

    private static PaperlessTask task(String status, String result, String relatedDocument) {
        return new PaperlessTask("t-1", status, result, relatedDocument);
    }

    @Test
    void success_usesRelatedDocument() {
        Outcome outcome = PaperlessTaskInterpreter
                .interpret(task("SUCCESS", "Success. New document id 60 created", "60"));

        assertThat(outcome).isEqualTo(new Succeeded(60L));
    }

    @Test
    void success_fallsBackToResultText_whenRelatedDocumentMissingOrInvalid() {
        assertThat(PaperlessTaskInterpreter.interpret(task("SUCCESS", "Success. New document id 60 created", null)))
                .isEqualTo(new Succeeded(60L));
        assertThat(PaperlessTaskInterpreter.interpret(task("SUCCESS", "Success. New document id 61 created", "n/a")))
                .isEqualTo(new Succeeded(61L));
    }

    @Test
    void success_withoutAnyId_isFailedUnknown() {
        Outcome outcome = PaperlessTaskInterpreter.interpret(task("SUCCESS", "done", null));

        assertThat(outcome).isInstanceOfSatisfying(Failed.class,
                failed -> assertThat(failed.errorCode()).isEqualTo(DocumentErrorCode.UNKNOWN));
    }

    @ParameterizedTest
    @ValueSource(strings = { "PENDING", "STARTED", "RECEIVED", "RETRY", "SOMETHING_NEW", "started" })
    void notFinishedStates_arePending(String status) {
        assertThat(PaperlessTaskInterpreter.interpret(task(status, null, null))).isInstanceOf(Pending.class);
    }

    @Test
    void nullStatus_isPending() {
        assertThat(PaperlessTaskInterpreter.interpret(task(null, null, null))).isInstanceOf(Pending.class);
    }

    // Real answers of Paperless 2.19.2
    private static final String REAL_DUPLICATE = "Dokumentation_Labor_2-1.pdf: Not consuming Dokumentation_Labor_2-1.pdf: "
            + "It is a duplicate of Dokumentation_Labor_2-1 (#56).";
    private static final String REAL_INPUT_FILE_ERROR = "kaputt.pdf: Error occurred while consuming document kaputt.pdf: InputFileError: ";

    @Test
    void failure_realDuplicate_isDuplicateOfExistingDocument() {
        Outcome outcome = PaperlessTaskInterpreter.interpret(task("FAILURE", REAL_DUPLICATE, "56"));

        assertThat(outcome).isEqualTo(new DuplicateOf(56L, REAL_DUPLICATE));
    }

    @Test
    void failure_duplicateWithoutIdInText_usesRelatedDocument() {
        Outcome outcome = PaperlessTaskInterpreter.interpret(task("FAILURE", "It is a duplicate", "56"));

        assertThat(outcome).isEqualTo(new DuplicateOf(56L, "It is a duplicate"));
    }

    @Test
    void failure_realInputFileError_isUnreadable() {
        Outcome outcome = PaperlessTaskInterpreter.interpret(task("FAILURE", REAL_INPUT_FILE_ERROR, null));

        assertThat(outcome).isEqualTo(new Failed(DocumentErrorCode.UNREADABLE,
                "kaputt.pdf: Error occurred while consuming document kaputt.pdf: InputFileError:"));
    }

    /**
     * Wording derived from ocrmypdf class names, NOT verified against a real
     * encrypted PDF.
     */
    @Test
    void failure_encryptedPdfError_isEncrypted() {
        Outcome outcome = PaperlessTaskInterpreter
                .interpret(task("FAILURE",
                        "x.pdf: Error occurred while consuming document x.pdf: EncryptedPdfError: pw", null));

        assertThat(outcome).isInstanceOfSatisfying(Failed.class,
                failed -> assertThat(failed.errorCode()).isEqualTo(DocumentErrorCode.ENCRYPTED));
    }

    @Test
    void failure_duplicateWithoutId_isFailedDuplicate() {
        Outcome outcome = PaperlessTaskInterpreter.interpret(task("FAILURE", "It is a duplicate", null));

        assertThat(outcome).isEqualTo(new Failed(DocumentErrorCode.DUPLICATE, "It is a duplicate"));
    }

    @Test
    void failure_otherMessage_isUnknownWithRawText() {
        Outcome outcome = PaperlessTaskInterpreter.interpret(task("FAILURE", "  Something exploded  ", null));

        assertThat(outcome).isEqualTo(new Failed(DocumentErrorCode.UNKNOWN, "Something exploded"));
    }

    @Test
    void failure_blankMessage_getsDefaultText() {
        Outcome outcome = PaperlessTaskInterpreter.interpret(task("FAILURE", "  ", null));

        assertThat(outcome).isInstanceOfSatisfying(Failed.class, failed -> {
            assertThat(failed.errorCode()).isEqualTo(DocumentErrorCode.UNKNOWN);
            assertThat(failed.message()).isNotBlank();
        });
    }

    @Test
    void failure_veryLongMessage_isTruncated() {
        Outcome outcome = PaperlessTaskInterpreter.interpret(task("FAILURE", "x".repeat(10_000), null));

        assertThat(outcome).isInstanceOfSatisfying(Failed.class,
                failed -> assertThat(failed.message()).hasSize(PaperlessTaskInterpreter.MAX_MESSAGE_LENGTH));
    }

    @Test
    void revoked_isFailedUnknown() {
        Outcome outcome = PaperlessTaskInterpreter.interpret(task("REVOKED", null, null));

        assertThat(outcome).isInstanceOfSatisfying(Failed.class,
                failed -> assertThat(failed.errorCode()).isEqualTo(DocumentErrorCode.UNKNOWN));
    }
}
