package de.hs_esslingen.besy.documents;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import de.hs_esslingen.besy.exceptions.GlobalExceptionHandler;
import de.hs_esslingen.besy.exceptions.NotFoundException;

@ExtendWith(MockitoExtension.class)
class DocumentEventsControllerTest {

    private static final String URL = "/api/v1/orders/7/documents/events";

    @Mock
    private DocumentService documentService;
    @Mock
    private DocumentEventHub hub;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new DocumentEventsController(documentService, hub))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addPlaceholderValue("api.prefix", "/api/v1")
                .build();
    }

    @Test
    void opensTheStreamOfTheOrder() throws Exception {
        when(hub.subscribe(7L)).thenReturn(new SseEmitter());

        mvc.perform(get(URL).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted());

        verify(hub).subscribe(7L);
    }

    @Test
    void unknownOrder_isAnOrdinaryJson404_eventhoughTheClientOnlyAcceptsEventStream() throws Exception {
        doThrow(new NotFoundException("Bestellung nicht gefunden.")).when(documentService).requireOrder(7L);

        mvc.perform(get(URL).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Bestellung nicht gefunden."));
    }
}
