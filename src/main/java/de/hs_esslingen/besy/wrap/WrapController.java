package de.hs_esslingen.besy.wrap;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import de.hs_esslingen.besy.exceptions.NotAuthorizedException;
import de.hs_esslingen.besy.services.UserService;
import lombok.RequiredArgsConstructor;

/** Year in review of the logged-in user. Usage data of other users is deliberately not available. */
@RestController
@RequiredArgsConstructor
@RequestMapping("${api.prefix}/users/me/wrap")
public class WrapController {

    private final WrapService wrapService;
    private final UserService userService;

    @GetMapping("/years")
    public ResponseEntity<List<Integer>> getYears(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(wrapService.getYears(currentUserId(jwt)));
    }

    @GetMapping("/{year}")
    public ResponseEntity<WrapResponseDTO> getWrap(@AuthenticationPrincipal Jwt jwt, @PathVariable("year") int year) {
        return ResponseEntity.ok(wrapService.getWrap(currentUserId(jwt), year, LocalDateTime.now()));
    }

    private long currentUserId(Jwt jwt) {
        if (jwt == null) {
            throw new NotAuthorizedException("Für den Rückblick ist eine Anmeldung nötig.");
        }
        return userService.resolveUserFromJwt(jwt).getId();
    }
}
