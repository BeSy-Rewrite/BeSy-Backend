package de.hs_esslingen.besy.documents.paperless;

/**
 * Paperless is unreachable, timed out, rejected our credentials or answered
 * unexpectedly. Details are logged, never shown to end users (-> HTTP 502).
 */
public class PaperlessUnavailableException extends RuntimeException {

    public PaperlessUnavailableException() {
        super("Paperless ist derzeit nicht erreichbar oder hat unerwartet geantwortet.");
    }

    public PaperlessUnavailableException(Throwable cause) {
        super("Paperless ist derzeit nicht erreichbar oder hat unerwartet geantwortet.", cause);
    }
}
