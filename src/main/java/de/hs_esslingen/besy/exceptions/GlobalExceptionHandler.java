package de.hs_esslingen.besy.exceptions;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import de.hs_esslingen.besy.documents.paperless.PaperlessRejectedException;
import de.hs_esslingen.besy.documents.paperless.PaperlessUnavailableException;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ApiResponse(responseCode = "404", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponseDTO.class)))
    public ResponseEntity<ErrorResponseDTO> handleNotFoundException(NotFoundException ex,
            HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_JSON)
                .body(error(HttpStatus.NOT_FOUND, ex.getMessage(), request));
    }

    /**
     * Missing PDF template = server-side configuration/deployment fault, so 500
     * (not 404 — the order itself exists). The technical location is logged, not
     * returned to the client.
     */
    @ExceptionHandler(PdfTemplateNotFoundException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    @ApiResponse(responseCode = "500", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponseDTO.class)))
    public ResponseEntity<ErrorResponseDTO> handlePdfTemplateNotFoundException(
            PdfTemplateNotFoundException ex, HttpServletRequest request) {
        log.error("PDF-Vorlage nicht gefunden: {}", ex.getLocation(), ex);

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error(HttpStatus.INTERNAL_SERVER_ERROR,
                "Die PDF-Vorlage für die Bestellung konnte nicht geladen werden. Wenden Sie sich bitte an die Administration.",
                request));
    }

    @ExceptionHandler(NotAuthorizedException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    @ApiResponse(responseCode = "401", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponseDTO.class)))
    public ResponseEntity<ErrorResponseDTO> handleNotAuthorizedException(NotAuthorizedException ex,
            HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(error(HttpStatus.UNAUTHORIZED, ex.getMessage(), request));
    }

    @ExceptionHandler(BadRequestException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ApiResponse(responseCode = "400", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponseDTO.class)))
    public ResponseEntity<ErrorResponseDTO> handleBadRequestException(BadRequestException ex,
            HttpServletRequest request) {

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error(HttpStatus.BAD_REQUEST,
                ex.getMessage() != null ? ex.getMessage() : "Ungültige Anfrage.", request));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ApiResponse(responseCode = "400", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponseDTO.class)))
    public ResponseEntity<ErrorResponseDTO> handleConstraintViolationException(ConstraintViolationException ex,
            HttpServletRequest request) {

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(error(HttpStatus.BAD_REQUEST, ex.getMessage(), request));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    @ApiResponse(responseCode = "409", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponseDTO.class)))
    public ResponseEntity<ErrorResponseDTO> handleDataIntegrityViolation(DataIntegrityViolationException ex,
            HttpServletRequest request) {
        Throwable rootCause = getRootCause(ex);

        String message = "Ein Datenintegritätsfehler ist aufgetreten.";
        if (rootCause.getMessage().contains("violates foreign key constraint")) {
            message = "Verweis auf eine nicht existierende Entität.";
        }

        return ResponseEntity.status(HttpStatus.CONFLICT).body(error(HttpStatus.CONFLICT, message, request));
    }

    @ExceptionHandler(EntityAlreadyExistsException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    @ApiResponse(responseCode = "409", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponseDTO.class)))
    public ResponseEntity<ErrorResponseDTO> handleEntityAlreadyExists(EntityAlreadyExistsException ex,
            HttpServletRequest request) {

        return ResponseEntity.status(HttpStatus.CONFLICT).body(error(HttpStatus.CONFLICT,
                ex.getMessage() != null ? ex.getMessage() : "Entität existiert bereits.", request));
    }

    @ExceptionHandler(PropertyReferenceException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ApiResponse(responseCode = "400", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponseDTO.class)))
    public ResponseEntity<ErrorResponseDTO> handlePropertyReferenceException(PropertyReferenceException ex,
            HttpServletRequest request) {

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(error(HttpStatus.BAD_REQUEST, ex.getMessage(), request));
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<Map<String, Object>> handleConflict(ConflictException ex) {
        return error(HttpStatus.CONFLICT, ex.getMessage(), "CONFLICT", null);
    }

    /**
     * Paperless refused the file itself (e.g. unsupported type): the user has to
     * pick another file.
     */
    @ExceptionHandler(PaperlessRejectedException.class)
    public ResponseEntity<Map<String, Object>> handlePaperlessRejected(PaperlessRejectedException ex) {
        String message = switch (ex.getErrorCode()) {
            case UNSUPPORTED_TYPE -> "Dieser Dateityp wird nicht unterstützt.";
            default -> "Die Datei wurde von Paperless abgelehnt.";
        };
        return error(HttpStatus.UNPROCESSABLE_ENTITY, message, ex.getErrorCode().name(), ex.getMessage());
    }

    /**
     * Details are already logged by the client; end users only get the generic
     * text.
     */
    @ExceptionHandler(PaperlessUnavailableException.class)
    public ResponseEntity<Map<String, Object>> handlePaperlessUnavailable(PaperlessUnavailableException ex) {
        return error(HttpStatus.BAD_GATEWAY, ex.getMessage(), "PAPERLESS_UNAVAILABLE", null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleUploadTooLarge(MaxUploadSizeExceededException ex) {
        return error(HttpStatus.PAYLOAD_TOO_LARGE, "Die Datei ist zu groß (maximal 10 MB).", "FILE_TOO_LARGE", null);
    }

    private ResponseEntity<Map<String, Object>> error(HttpStatus status, String message, String code, String detail) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        if (code != null) {
            body.put("code", code);
        }
        if (detail != null) {
            body.put("detail", detail);
        }
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<Map<String, Object>> handleOptimisticLock(OptimisticLockingFailureException ex) {
        return error(HttpStatus.CONFLICT,
                "Der Datensatz wurde gleichzeitig geändert. Bitte laden Sie neu und versuchen Sie es erneut.",
                "CONCURRENT_MODIFICATION", null);
    }

    private Throwable getRootCause(Throwable ex) {
        Throwable cause = ex.getCause();
        if (cause == null || cause == ex) {
            return ex;
        }
        return getRootCause(cause);
    }

    private ErrorResponseDTO error(
            HttpStatus status,
            String message,
            HttpServletRequest request) {

        return new ErrorResponseDTO(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                request.getRequestURI());

    }

}
