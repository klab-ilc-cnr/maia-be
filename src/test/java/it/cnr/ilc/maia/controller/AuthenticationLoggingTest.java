package it.cnr.ilc.maia.controller;

import it.cnr.ilc.maia.RestExceptionHandler;
import it.cnr.ilc.maia.dto.UserDto;
import it.cnr.ilc.maia.logging.AuthenticationAudit;
import it.cnr.ilc.maia.service.ActivityService;
import it.cnr.ilc.maia.service.AuthenticationService;
import it.cnr.ilc.maia.service.AuthenticationService.AuthenticationException;
import it.cnr.ilc.maia.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import java.util.Optional;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class AuthenticationLoggingTest {

    private static final String AUTH = "/api/authentication/";
    private static final String LOGIN = "{\"username\":\"test-account@example.invalid\",\"password\":\"test-password-secret\"}";
    private UserService users;
    private AuthenticationService tokens;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        users = mock(UserService.class);
        tokens = mock(AuthenticationService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AuthenticationController(users, tokens, new AuthenticationAudit("test-key"), new ActivityService()))
                .setControllerAdvice(new RestExceptionHandler())
                .build();
    }

    @Test
    void logsSuccessfulLoginAndPreservesPlainTextToken(CapturedOutput output) throws Exception {
        UserDto user = new UserDto();
        user.setId(42L);
        user.setUsername("verified.login");
        when(users.getUserByUsernameAndPassword("test-account@example.invalid", "test-password-secret")).thenReturn(user);
        when(tokens.createJwt(user)).thenReturn("test-issued-token");

        mvc.perform(post(AUTH + "authenticate").contentType(MediaType.APPLICATION_JSON).content(LOGIN))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string("test-issued-token"));

        assertThat(output.getAll()).contains("event=login_succeeded request_id=", "client_ip=127.0.0.1 user_id=42 username=verified.login")
                .doesNotContain("test-account@example.invalid", "test-password-secret", "test-issued-token");
    }

    @Test
    void omitsUnsafeStoredUsernameFromAuditWithoutChangingLogin(CapturedOutput output) throws Exception {
        UserDto user = new UserDto();
        user.setId(42L);
        user.setUsername("unexpected\nforged-log-line");
        when(users.getUserByUsernameAndPassword("test-account@example.invalid", "test-password-secret")).thenReturn(user);
        when(tokens.createJwt(user)).thenReturn("test-issued-token");

        mvc.perform(post(AUTH + "authenticate").contentType(MediaType.APPLICATION_JSON).content(LOGIN))
                .andExpect(status().isOk());
        assertThat(output.getAll()).contains("user_id=42 username=-").doesNotContain("forged-log-line");
    }

    @Test
    void logsRejectedLoginWithStablePseudonymAndIgnoresUntrustedForwardedHeader(CapturedOutput output) throws Exception {
        for (int i = 0; i < 2; i++) {
            mvc.perform(post(AUTH + "authenticate").contentType(MediaType.APPLICATION_JSON).content(LOGIN)
                            .header("X-Forwarded-For", "203.0.113.77"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().string("authentication failed"));
        }
        var references = java.util.regex.Pattern.compile("username_ref=([a-f0-9]{64})").matcher(output.getAll())
                .results().map(result -> result.group(1)).toList();
        assertThat(references).hasSize(2);
        assertThat(references.get(0)).isEqualTo(references.get(1));
        assertThat(output.getAll()).contains("event=login_rejected request_id=", "client_ip=127.0.0.1 username=-")
                .doesNotContain("203.0.113.77", "test-account@example.invalid", "test-password-secret");
    }

    @Test
    void logsStoredUsernameOnRejectedLoginWithoutEchoingTheSubmittedName(CapturedOutput output) throws Exception {
        when(users.findStoredUsername("test-account@example.invalid")).thenReturn(Optional.of("Verified.Account"));
        mvc.perform(post(AUTH + "authenticate").contentType(MediaType.APPLICATION_JSON).content(LOGIN))
                .andExpect(status().isUnauthorized()).andExpect(content().string("authentication failed"));
        assertThat(output.getAll()).contains("username=Verified.Account username_ref=")
                .doesNotContain("test-account@example.invalid", "test-password-secret");
    }

    @Test
    void auditLookupFailureDoesNotChangeTheRejectedLoginResponse(CapturedOutput output) throws Exception {
        when(users.findStoredUsername("test-account@example.invalid"))
                .thenThrow(new DataAccessResourceFailureException("test-private-db-error"));
        mvc.perform(post(AUTH + "authenticate").contentType(MediaType.APPLICATION_JSON).content(LOGIN))
                .andExpect(status().isUnauthorized()).andExpect(content().string("authentication failed"));
        assertThat(output.getAll()).contains("username=- username_ref=").doesNotContain("test-private-db-error");
    }

    @Test
    void reportsTokenSigningFailureWithoutLoggingExceptionDetails(CapturedOutput output) throws Exception {
        UserDto user = new UserDto();
        when(users.getUserByUsernameAndPassword("test-account@example.invalid", "test-password-secret")).thenReturn(user);
        when(tokens.createJwt(user)).thenThrow(new AuthenticationException("test-signing-detail"));

        mvc.perform(post(AUTH + "authenticate").contentType(MediaType.APPLICATION_JSON).content(LOGIN))
                .andExpect(status().isUnauthorized()).andExpect(content().string("test-signing-detail"));
        assertThat(output.getAll()).contains("event=login_error request_id=")
                .doesNotContain("event=login_succeeded", "test-signing-detail", "test-password-secret");
    }

    @Test
    void logsOnlyRejectedRenewalsWithoutLoggingTokensOrExceptionMessages(CapturedOutput output) throws Exception {
        when(tokens.renewJwt("test-invalid-token")).thenThrow(new AuthenticationException("test-exception-detail"));
        when(tokens.renewJwt("test-valid-token")).thenReturn("test-renewed-token");

        mvc.perform(post(AUTH + "renew").contentType(MediaType.TEXT_PLAIN).content("test-invalid-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string("test-exception-detail"));
        mvc.perform(post(AUTH + "renew").contentType(MediaType.TEXT_PLAIN).content("test-valid-token"))
                .andExpect(status().isOk()).andExpect(content().string("test-renewed-token"));

        assertThat(output.getAll().lines().filter(line -> line.contains("event=token_renewal_failed"))).hasSize(1);
        assertThat(output.getAll()).doesNotContain("test-invalid-token", "test-valid-token", "test-renewed-token", "test-exception-detail");
    }
}
