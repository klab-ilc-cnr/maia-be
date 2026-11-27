package it.cnr.ilc.maia.controller;

import it.cnr.ilc.maia.dto.AuthenticationDto;
import it.cnr.ilc.maia.dto.UserDto;
import it.cnr.ilc.maia.logging.AuthenticationAudit;
import it.cnr.ilc.maia.service.AuthenticationService;
import it.cnr.ilc.maia.service.AuthenticationService.AuthenticationException;
import jakarta.servlet.http.HttpServletRequest;
import it.cnr.ilc.maia.service.UserService;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.constraints.NotNull;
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

    @PostMapping("authenticate")
    public ResponseEntity<String> create(@RequestBody @NotNull AuthenticationDto authenticationDto,
            HttpServletRequest request) throws Exception {
        String username = authenticationDto.getUsername();
        try {
            UserDto userDto = userService.getUserByUsernameAndPassword(username, authenticationDto.getPassword());
            if (userDto == null) {
                audit.loginRejected(request, username);
                return new ResponseEntity<>("authentication failed", HttpStatus.UNAUTHORIZED);
            }
            String jwtToken = authenticationService.createJwt(userDto);
            audit.loginSucceeded(request, userDto.getId());
            return ResponseEntity.ok(jwtToken);
        } catch (AuthenticationException | RuntimeException exception) {
            audit.loginError(request);
            throw exception;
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

    @GetMapping("publicKey")
    public ResponseEntity<String> getPublicKey() throws Exception {
        String publicKey = authenticationService.getPublicKey();
        return ResponseEntity.ok(publicKey);
    }

}
