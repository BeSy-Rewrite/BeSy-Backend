package de.hs_esslingen.besy.wrap;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import de.hs_esslingen.besy.exceptions.NotAuthorizedException;
import de.hs_esslingen.besy.services.UserService;

@ExtendWith(MockitoExtension.class)
class WrapControllerTest {

    @Mock
    private WrapService wrapService;

    @Mock
    private UserService userService;

    @InjectMocks
    private WrapController controller;

    @Test
    void should_reject_requests_without_token() {
        assertThatThrownBy(() -> controller.getWrap(null, 2026)).isInstanceOf(NotAuthorizedException.class);
        assertThatThrownBy(() -> controller.getYears(null)).isInstanceOf(NotAuthorizedException.class);
        verifyNoInteractions(wrapService, userService);
    }
}
