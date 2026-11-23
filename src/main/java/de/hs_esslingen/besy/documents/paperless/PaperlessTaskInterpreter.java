package de.hs_esslingen.besy.documents.paperless;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.hs_esslingen.besy.documents.DocumentErrorCode;

/**
 * Translates a Paperless task into what BeSy has to do next. Pure function, no
 * Spring.
 *
 * <p>
 * Verified against Paperless 2.19.2: SUCCESS, STARTED, PENDING, FAILURE
 * (duplicate, InputFileError).
 * NOT verified: the wording of encrypted-PDF failures. Everything unknown
 * becomes
 * {@link DocumentErrorCode#UNKNOWN} with the raw text, so nothing is silently
 * swallowed.
 */
public final class PaperlessTaskInterpreter {

    static final int MAX_MESSAGE_LENGTH = 2000;

    private static final Pattern NEW_DOCUMENT_ID = Pattern.compile("document id (\\d{1,18})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DUPLICATE_OF = Pattern.compile("duplicate.*?\\(#(\\d{1,18})\\)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private PaperlessTaskInterpreter() {
    }

    public sealed interface Outcome {
        /** Not finished (PENDING, STARTED, RECEIVED, RETRY or an unknown status). */
        record Pending() implements Outcome {
        }

        record Succeeded(long documentId) implements Outcome {
        }

        /**
         * Paperless refused the file as a duplicate of an existing document. The caller
         * must verify the existing document is reachable (it may be in the trash).
         */
        record DuplicateOf(long existingDocumentId, String message) implements Outcome {
        }

        record Failed(DocumentErrorCode errorCode, String message) implements Outcome {
        }
    }

    public static Outcome interpret(PaperlessTask task) {
        String status = task.status() == null ? "" : task.status().strip().toUpperCase(Locale.ROOT);
        return switch (status) {
            case "SUCCESS" -> interpretSuccess(task);
            case "FAILURE" -> interpretFailure(task);
            case "REVOKED" -> new Outcome.Failed(DocumentErrorCode.UNKNOWN,
                    "Die Verarbeitung wurde in Paperless abgebrochen.");
            default -> new Outcome.Pending();
        };
    }

    private static Outcome interpretSuccess(PaperlessTask task) {
        Long id = parseId(task.relatedDocument());
        if (id == null) {
            id = firstGroupAsLong(NEW_DOCUMENT_ID, task.result());
        }
        if (id == null) {
            return new Outcome.Failed(DocumentErrorCode.UNKNOWN,
                    "Paperless meldet Erfolg, aber keine Dokument-ID: " + truncate(task.result()));
        }
        return new Outcome.Succeeded(id);
    }

    private static Outcome interpretFailure(PaperlessTask task) {
        String message = truncate(task.result());
        if (message.isBlank()) {
            return new Outcome.Failed(DocumentErrorCode.UNKNOWN,
                    "Paperless hat die Verarbeitung ohne Fehlermeldung abgebrochen.");
        }
        if (message.toLowerCase(Locale.ROOT).contains("duplicate")) {
            Long existing = firstGroupAsLong(DUPLICATE_OF, message);
            if (existing == null) {
                existing = parseId(task.relatedDocument());
            }
            return existing != null
                    ? new Outcome.DuplicateOf(existing, message)
                    : new Outcome.Failed(DocumentErrorCode.DUPLICATE, message);
        }
        // ocrmypdf exception class names, as Paperless puts them into the result text
        if (message.contains("InputFileError")) {
            return new Outcome.Failed(DocumentErrorCode.UNREADABLE, message);
        }
        if (message.contains("EncryptedPdfError")) {
            return new Outcome.Failed(DocumentErrorCode.ENCRYPTED, message);
        }
        return new Outcome.Failed(DocumentErrorCode.UNKNOWN, message);
    }

    private static Long parseId(String value) {
        if (value == null || !value.strip().matches("\\d{1,18}")) {
            return null;
        }
        return Long.parseLong(value.strip());
    }

    private static Long firstGroupAsLong(Pattern pattern, String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? Long.parseLong(matcher.group(1)) : null;
    }

    static String truncate(String text) {
        if (text == null) {
            return "";
        }
        String stripped = text.strip();
        return stripped.length() <= MAX_MESSAGE_LENGTH
                ? stripped
                : stripped.substring(0, MAX_MESSAGE_LENGTH - 1) + "…";
    }
}
