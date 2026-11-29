package it.cnr.ilc.maia.controller;

import com.sun.net.httpserver.HttpServer;
import it.cnr.ilc.maia.RestExceptionHandler;
import it.cnr.ilc.maia.logging.AuditedRestTemplate;
import it.cnr.ilc.maia.logging.AuditedRestTemplate.Upstream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class UpstreamLoggingTest {

    @Test
    void proxiesSuccessAndLogsUpstreamAndClientErrorsWithoutSensitiveData(CapturedOutput output) throws Exception {
        var authorization = new AtomicReference<String>();
        var query = new AtomicReference<String>();
        HttpServer stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/mock-texto/ok", exchange -> {
            try (exchange) {
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                query.set(exchange.getRequestURI().getQuery());
                byte[] data = "test-upstream-success-body".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, data.length);
                exchange.getResponseBody().write(data);
            }
        });
        for (int code : new int[]{401, 403, 503}) {
            String stubPath = switch (code) {
                case 403 -> "/mock-texto/layer/test-layer-id-secret/features";
                case 503 -> "/mock-lexo/test-path-secret-503";
                default -> "/mock-texto/test-path-secret-401";
            };
            stub.createContext(stubPath, exchange -> {
                try (exchange) {
                    byte[] data = "test-upstream-error-body".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(code, data.length);
                    exchange.getResponseBody().write(data);
                }
            });
        }
        stub.start();
        try {
            String url = "http://127.0.0.1:" + stub.getAddress().getPort();
            MockEnvironment environment = new MockEnvironment()
                    .withProperty("texto.url", url + "/mock-texto")
                    .withProperty("lexo.url", url + "/mock-lexo");
            var texto = new TextoController();
            var lexo = new LexoController();
            texto.environment = environment;
            lexo.environment = environment;
            var mvc = MockMvcBuilders.standaloneSetup(texto, lexo).setControllerAdvice(new RestExceptionHandler()).build();

            mvc.perform(get("/texto/ok?q=test-query-secret").servletPath("/texto/ok")
                            .header("Authorization", "Bearer test-bearer-secret")
                            .with(request -> { texto.httpServletRequest = request; return request; }))
                    .andExpect(status().isOk()).andExpect(content().string("test-upstream-success-body"));
            assertThat(authorization.get()).isEqualTo("Bearer test-bearer-secret");
            assertThat(query.get()).isEqualTo("q=test-query-secret");
            assertThat(output.getAll()).doesNotContain("event=upstream_failure");

            for (String path : new String[]{"/texto/test-path-secret-401", "/texto/layer/test-layer-id-secret/features", "/lexo/test-path-secret-503"}) {
                ExternController controller = path.startsWith("/texto/") ? texto : lexo;
                mvc.perform(get(path + "?q=test-query-secret").servletPath(path)
                                .header("Authorization", "Bearer test-bearer-secret")
                                .with(request -> { controller.httpServletRequest = request; return request; }))
                        .andExpect(status().isInternalServerError());
            }

            var ids = Pattern.compile("event=upstream_failure request_id=([0-9a-f-]{36})").matcher(output.getAll())
                    .results().map(result -> result.group(1)).toList();
            assertThat(ids).hasSize(3).doesNotHaveDuplicates();
            ids.forEach(id -> assertThat(output.getAll()).contains("event=upstream_error_response request_id=" + id + " client_status=500"));
            assertThat(output.getAll())
                    .contains("service=TEXTO method=GET route=/texto/** upstream_status=401 reason=upstream_auth",
                            "service=TEXTO method=GET route=/texto/layer/{layerId}/features upstream_status=403 reason=upstream_auth",
                            "operation=list_layer_features",
                            "service=LEXO method=GET route=/lexo/** upstream_status=503 reason=upstream_http")
                    .doesNotContain("test-query-secret", "test-bearer-secret", "test-upstream-success-body", "test-upstream-error-body",
                            "test-path-secret", "test-layer-id-secret");
        } finally {
            stub.stop(0);
        }
    }

    @Test
    void logsTransportFailureWithoutExceptionMessage(CapturedOutput output) {
        var client = new AuditedRestTemplate(Upstream.TEXTO);
        var stub = MockRestServiceServer.bindTo(client).build();
        stub.expect(method(HttpMethod.GET)).andRespond(withException(new IOException("test-transport-secret")));
        stub.expect(method(HttpMethod.GET)).andRespond(withException(new SocketTimeoutException("test-timeout-secret")));

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> client.getForObject("http://unused.invalid/?q=test-query-secret", String.class))
                    .isInstanceOf(ResourceAccessException.class);
        }
        stub.verify();
        assertThat(output.getAll()).contains("service=TEXTO method=GET route=- upstream_status=- reason=transport",
                        "service=TEXTO method=GET route=- upstream_status=- reason=timeout")
                .doesNotContain("test-transport-secret", "test-timeout-secret", "test-query-secret");
    }
}
