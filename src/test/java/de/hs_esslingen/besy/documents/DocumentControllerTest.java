package de.hs_esslingen.besy.documents;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import de.hs_esslingen.besy.documents.paperless.PaperlessFile;
import de.hs_esslingen.besy.documents.paperless.PaperlessRejectedException;
import de.hs_esslingen.besy.documents.paperless.PaperlessUnavailableException;
import de.hs_esslingen.besy.exceptions.ConflictException;
import de.hs_esslingen.besy.exceptions.GlobalExceptionHandler;

@ExtendWith(MockitoExtension.class)
class DocumentControllerTest {

    private static final String BASE = "/api/v1/orders/7/documents";

    @Mock
    private DocumentService documentService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders
                .standaloneSetup(new DocumentController(documentService, new DocumentMapperImpl()))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addPlaceholderValue("api.prefix", "/api/v1")
                .build();
    }

    private static Document doc(DocumentState state) {
        return Document.builder()
                .documentId(new DocumentId(7L, 1L))
                .comment("c")
                .createdAt(OffsetDateTime.now())
                .state(state)
                .version(0L)
                .build();
    }

    private static MockMultipartFile file() {
        return new MockMultipartFile("file", "a.pdf", "application/pdf", "%PDF".getBytes());
    }

    @Test
    void create_returns201() throws Exception {
        when(documentService.createDocument(any(), eq(7L))).thenReturn(doc(DocumentState.NONE));

        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"c\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("NONE"));
    }

    @Test
    void create_withoutComment_isBadRequest() throws Exception {
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void patch_bindsBodyFromJson() throws Exception {
        when(documentService.updateDocument(eq(7L), eq(1L), any())).thenReturn(doc(DocumentState.NONE));

        mvc.perform(patch(BASE + "/1").contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"neu\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<DocumentUpdateDTO> captor = ArgumentCaptor.forClass(DocumentUpdateDTO.class);
        verify(documentService).updateDocument(eq(7L), eq(1L), captor.capture());
        Assertions.assertThat(captor.getValue().getComment()).isEqualTo("neu");
    }

    @Test
    void upload_returns202() throws Exception {
        when(documentService.uploadFile(eq(7L), eq(1L), any())).thenReturn(doc(DocumentState.PROCESSING));

        mvc.perform(multipart(HttpMethod.PUT, BASE + "/1/file").file(file()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.state").value("PROCESSING"));
    }

    @Test
    void upload_whileProcessing_returns409() throws Exception {
        when(documentService.uploadFile(eq(7L), eq(1L), any())).thenThrow(new ConflictException("läuft"));

        mvc.perform(multipart(HttpMethod.PUT, BASE + "/1/file").file(file()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void upload_rejectedByPaperless_returns422WithCode() throws Exception {
        when(documentService.uploadFile(eq(7L), eq(1L), any()))
                .thenThrow(new PaperlessRejectedException(DocumentErrorCode.UNSUPPORTED_TYPE, "raw"));

        mvc.perform(multipart(HttpMethod.PUT, BASE + "/1/file").file(file()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_TYPE"))
                .andExpect(jsonPath("$.detail").value("raw"));
    }

    @Test
    void upload_paperlessDown_returns502() throws Exception {
        when(documentService.uploadFile(eq(7L), eq(1L), any())).thenThrow(new PaperlessUnavailableException());

        mvc.perform(multipart(HttpMethod.PUT, BASE + "/1/file").file(file()))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAPERLESS_UNAVAILABLE"));
    }

    @Test
    void getFile_usesPaperlessContentTypeAndFilename() throws Exception {
        when(documentService.getFile(7L, 1L))
                .thenReturn(new PaperlessFile("PDF".getBytes(), MediaType.APPLICATION_PDF, "Beleg.pdf"));

        mvc.perform(get(BASE + "/1/file"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("Beleg.pdf")))
                .andExpect(content().bytes("PDF".getBytes()));
    }
}
