package de.hs_esslingen.besy.documents.paperless;

import java.util.Arrays;

import org.springframework.http.MediaType;

/** Binary response of Paperless (download or thumbnail). */
public record PaperlessFile(byte[] content, MediaType contentType, String filename) {

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof PaperlessFile(var otherContent, var otherContentType, var otherFilename))) {
            return false;
        }
        return Arrays.equals(content, otherContent)
                && (contentType == null ? otherContentType == null : contentType.equals(otherContentType))
                && (filename == null ? otherFilename == null : filename.equals(otherFilename));
    }

    @Override
    public int hashCode() {
        int result = Arrays.hashCode(content);
        result = 31 * result + (contentType == null ? 0 : contentType.hashCode());
        result = 31 * result + (filename == null ? 0 : filename.hashCode());
        return result;
    }

    @Override
    public String toString() {
        return "PaperlessFile[content=" + Arrays.toString(content)
                + ", contentType=" + contentType
                + ", filename=" + filename + ']';
    }
}
