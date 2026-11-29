package it.cnr.ilc.maia.controller;

import it.cnr.ilc.maia.dto.AuthenticationDto;
import it.cnr.ilc.maia.dto.UserDto;
import it.cnr.ilc.maia.logging.AuthenticationAudit;
import it.cnr.ilc.maia.service.ActivityService;
import it.cnr.ilc.maia.service.AuthenticationService;
import it.cnr.ilc.maia.service.AuthenticationService.AuthenticationException;
import jakarta.servlet.http.HttpServletRequest;
import it.cnr.ilc.maia.service.UserService;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

@RequiredArgsConstructor
@RestController
@RequestMapping(value = "/api/authentication")
public class AuthenticationController {

    @NonNull
    private final UserService userService;
    @NonNull
    private final AuthenticationService authenticationService;
    @NonNull
    private final AuthenticationAudit audit;
    @NonNull
    private final ActivityService activity;

    @PostMapping("authenticate")
    public ResponseEntity<String> create(@RequestBody @NotNull AuthenticationDto authenticationDto,
            HttpServletRequest request) throws Exception {
        String username = authenticationDto.getUsername();
        try {
            UserDto userDto = userService.getUserByUsernameAndPassword(username, authenticationDto.getPassword());
            if (userDto == null) {
                audit.loginRejected(request, username, findAuditUsername(username));
                return new ResponseEntity<>("authentication failed", HttpStatus.UNAUTHORIZED);
            }
            String jwtToken = authenticationService.createJwt(userDto);
            audit.loginSucceeded(request, userDto.getId(), userDto.getUsername());
            activity.recordAuthenticatedActivity(userDto.getId(), userDto.getUsername());
            return ResponseEntity.ok(jwtToken);
        } catch (AuthenticationException | RuntimeException exception) {
            audit.loginError(request);
            throw exception;
        }
    }

    private String findAuditUsername(String attemptedUsername) {
        try {
            return userService.findStoredUsername(attemptedUsername).orElse(null);
        } catch (DataAccessException | TransactionException ignored) {
            // A best-effort audit lookup must not change the original login outcome.
            return null;
        }
    }

    @PostMapping("renew")
    public ResponseEntity<String> renew(@RequestBody @NotNull String jwtToken, HttpServletRequest request) throws Exception {
        try {
            return ResponseEntity.ok(authenticationService.renewJwt(jwtToken));
        } catch (AuthenticationException | RuntimeException exception) {
            audit.renewalFailed(request);
            throw exception;
        }
    }

    @PostMapping("logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        // Authentication routes bypass SecurityInterceptor, so verify the bearer here.
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return logoutUnauthorized();
        }
        String token = authorization.substring(7);
        if (token.isBlank()) {
            return logoutUnauthorized();
        }

        UserDto user;
        try {
            user = authenticationService.validate(token);
        } catch (AuthenticationException rejected) {
            return logoutUnauthorized();
        }
        if (user == null) {
            return logoutUnauthorized();
        }

        audit.logoutRequested(request, user.getId());
        activity.recordAuthenticatedActivity(user.getId(), user.getUsername());
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<Void> logoutUnauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer").build();
    }

    @GetMapping("publicKey")
    public ResponseEntity<String> getPublicKey() throws Exception {
        String publicKey = authenticationService.getPublicKey();
        return ResponseEntity.ok(publicKey);
    }

}
