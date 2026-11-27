package it.cnr.ilc.maia.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import it.cnr.ilc.maia.RestExceptionHandler;
import it.cnr.ilc.maia.exception.ExpectedRequestException;
import it.cnr.ilc.maia.exception.ExpectedRequestException.Reason;
import it.cnr.ilc.maia.logging.AuditedRestTemplate;
import it.cnr.ilc.maia.logging.AuditedRestTemplate.Upstream;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = UpstreamErrorResponseTest.Config.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "server.servlet.context-path=/", "server.ssl.enabled=false"})
@ExtendWith(OutputCaptureExtension.class)
class UpstreamErrorResponseTest {

    @LocalServerPort
    private int port;

    @Test
    void retainsBootErrorResponseWithoutTheContainerLoggingTheUpstreamBody(CapturedOutput output) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/test-proxy"))
                .header("Accept", "application/json").build();
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(500);
            assertThat(response.body()).contains("\"status\":500", "\"error\":\"Internal Server Error\"", "\"path\":\"/test-proxy\"");
        }
        assertThat(output.getAll()).contains("upstream_status=401", "TexO ha rifiutato l'autenticazione della richiesta",
                        "Maia ha risposto al client con HTTP 500 dopo un errore verso un servizio a monte")
                .containsPattern("WARN[^\\r\\n]*maia\\.upstream[^\\r\\n]*event=upstream_error_response request_id=[0-9a-f-]{36} client_status=500")
                .doesNotContain("stub-upstream-body-secret", "stub-upstream-query-secret");
    }

    @Test
    void expectedRejectionLogsOneSafeWarningAndRetainsLegacyErrorBody(CapturedOutput output) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + "/test-rejected?id=private-test-id");
        var mapper = new ObjectMapper();
        try (var client = HttpClient.newHttpClient()) {
            var request = HttpRequest.newBuilder(uri).header("Accept", "application/json").build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(500);
            assertThat(output.getAll()).containsPattern("WARN[^\\r\\n]*maia\\.application[^\\r\\n]*event=lexo_delete_rejected")
                    .contains("route=/test-rejected reason=LEXO_DELETE_REFERENCED client_status=500")
                    .doesNotContain("private-test-id", "ExpectedRequestException", "threw exception");
            var baselineRequest = HttpRequest.newBuilder(uri).header("Accept", "application/json").header("X-Test-Legacy", "true").build();
            var baseline = client.send(baselineRequest, HttpResponse.BodyHandlers.ofString());
            assertThat(baseline.statusCode()).isEqualTo(response.statusCode());
            var legacyBody = mapper.readValue(baseline.body(), java.util.Map.class);
            var newBody = mapper.readValue(response.body(), java.util.Map.class);
            legacyBody.remove("timestamp");
            newBody.remove("timestamp");
            assertThat(newBody).isEqualTo(legacyBody);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @Import({RestExceptionHandler.class, Fixture.class})
    static class Config {
    }

    @RestController
    static class Fixture {

        private final AuditedRestTemplate client = new AuditedRestTemplate(Upstream.TEXTO);

        @GetMapping("/test-proxy")
        String proxy(HttpServletRequest request) {
            String url = "http://127.0.0.1:" + request.getLocalPort() + "/test-upstream?q=stub-upstream-query-secret";
            return client.getForObject(url, String.class);
        }

        @GetMapping(value = "/test-rejected", headers = "!X-Test-Legacy")
        void knownRejection() {
            throw new ExpectedRequestException(Reason.LEXO_DELETE_REFERENCED);
        }

        @GetMapping(value = "/test-rejected", headers = "X-Test-Legacy=true")
        void oldRejection() throws Exception {
            throw new Exception("Deletion not allowed: entity is referenced by existing annotations.");
        }

        @GetMapping("/test-upstream")
        ResponseEntity<String> rejected() {
            return ResponseEntity.status(401).body("stub-upstream-body-secret");
        }
    }
}
