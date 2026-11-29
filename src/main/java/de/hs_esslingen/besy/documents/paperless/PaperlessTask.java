package de.hs_esslingen.besy.documents.paperless;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** The subset of Paperless' {@code TasksView} that we need. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PaperlessTask(
        @JsonProperty("task_id") String taskId,
        @JsonProperty("status") String status,
        @JsonProperty("result") String result,
        @JsonProperty("related_document") String relatedDocument) {
}
