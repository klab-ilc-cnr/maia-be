package it.cnr.ilc.maia.controller;

import io.jsonwebtoken.Jwts;
import it.cnr.ilc.maia.dto.UserDto;
import it.cnr.ilc.maia.logging.AuthenticationAudit;
import it.cnr.ilc.maia.service.ActivityService;
import it.cnr.ilc.maia.service.AuthenticationService;
import it.cnr.ilc.maia.service.UserService;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class LogoutLoggingTest {

    private static final String PATH = "/api/authentication/logout";
    private static final String USERNAME = "private-logout-user";
    private static KeyPair signer;

    private AuthenticationService tokens;
    private MockMvc mvc;

    @BeforeAll
    static void generateTestSigner() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        signer = generator.generateKeyPair();
    }

    @BeforeEach
    void setUp() {
        var users = mock(UserService.class);
        var user = new UserDto();
        user.setId(42);
        when(users.getUserByUsername(USERNAME)).thenReturn(user);

        tokens = new AuthenticationService();
        ReflectionTestUtils.setField(tokens, "userService", users);
        ReflectionTestUtils.setField(tokens, "publicKey", Base64.getEncoder().encodeToString(signer.getPublic().getEncoded()));
        mvc = MockMvcBuilders.standaloneSetup(new AuthenticationController(users, tokens, new AuthenticationAudit("test-only"), new ActivityService())).build();
    }

    @Test
    void validLogoutReturnsNoContentAndAuditsTheUserWithoutRevokingTheJwt(CapturedOutput output) throws Exception {
        String jwt = sign(USERNAME, Instant.now().plusSeconds(300));
        mvc.perform(post(PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        assertThat(tokens.validate(jwt).getId()).isEqualTo(42);
        assertThat(output.getAll().lines().filter(line -> line.contains("event=logout_requested")))
                .singleElement().asString().contains("client_ip=127.0.0.1 user_id=42", "request_id=");
        assertThat(output.getAll()).doesNotContain(jwt, USERNAME);
    }

    @Test
    void rejectsMissingInvalidExpiredAndUnknownUserTokensWithoutAuditingLogout(CapturedOutput output) throws Exception {
        String expired = sign(USERNAME, Instant.now().minusSeconds(60));
        String unknownUser = sign("unregistered-test-user", Instant.now().plusSeconds(300));

        mvc.perform(post(PATH)).andExpect(status().isUnauthorized()).andExpect(content().string(""));
        for (String authorization : new String[]{"Bearer ", "Bearer bad-jwt", "Bearer " + expired, "Bearer " + unknownUser}) {
            mvc.perform(post(PATH).header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isUnauthorized()).andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpect(content().string(""));
        }
        assertThat(output.getAll()).doesNotContain("event=logout_requested", expired, unknownUser, "bad-jwt", USERNAME);
    }

    private static String sign(String username, Instant expiration) {
        return Jwts.builder().claim("username", username).expiration(Date.from(expiration)).signWith(signer.getPrivate()).compact();
    }
}
