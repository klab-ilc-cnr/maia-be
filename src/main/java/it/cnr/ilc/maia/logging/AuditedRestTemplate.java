package it.cnr.ilc.maia.logging;

import jakarta.servlet.http.HttpServletRequest;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.RequestCallback;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.ResponseExtractor;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

public final class AuditedRestTemplate extends RestTemplate {

    public enum Upstream { TEXTO, LEXO }

    private static final Logger LOG = LoggerFactory.getLogger("maia.upstream");
    private final Upstream upstream;

    public AuditedRestTemplate(Upstream upstream) {
        this.upstream = upstream;
    }

    @Override
    protected <T> T doExecute(URI url, String uriTemplate, HttpMethod method,
            RequestCallback requestCallback, ResponseExtractor<T> responseExtractor) {
        long started = System.nanoTime();
        try {
            return super.doExecute(url, uriTemplate, method, requestCallback, responseExtractor);
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            failure(method, status, status == 401 || status == 403 ? "upstream_auth" : "upstream_http",
                    status >= 500 ? Level.ERROR : Level.WARN, started);
            throw exception;
        } catch (ResourceAccessException exception) {
            String reason = exception.contains(SocketTimeoutException.class) ? "timeout" : "transport";
            failure(method, null, reason, Level.ERROR, started);
            throw exception;
        } catch (RestClientException exception) {
            failure(method, null, "client", Level.ERROR, started);
            throw exception;
        }
    }

    private void failure(HttpMethod method, Integer status, String reason, Level level, long started) {
        HttpServletRequest request = RequestLog.currentRequest();
        UpstreamOperation operation = UpstreamOperation.from(request);
        // Only log static route patterns, never the expanded upstream URI or exception.
        LOG.atLevel(level).log(
                "event=upstream_failure request_id={} service={} method={} route={} upstream_status={} reason={} duration_ms={} operation={} message=\"{}\"",
                RequestLog.id(request), upstream, method, operation.route(), status == null ? "-" : status,
                reason, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started), operation.name(), describeFailure(status, reason));
    }

    private String describeFailure(Integer status, String reason) {
        String service = upstream == Upstream.TEXTO ? "TexO" : "LexO";
        return switch (reason) {
            case "upstream_auth" -> status != null && status == 401
                    ? service + " ha rifiutato l'autenticazione della richiesta"
                    : service + " ha negato l'accesso alla risorsa";
            case "upstream_http" -> service + " ha risposto con un errore HTTP " + status;
            case "timeout" -> service + " non ha risposto entro il tempo previsto";
            case "transport" -> "Errore di comunicazione con " + service;
            default -> "Maia non ha potuto elaborare la chiamata a " + service;
        };
    }

    public static void logClientError(HttpServletRequest request, int status) {
        LOG.warn("event=upstream_error_response request_id={} client_status={} message=\"Maia ha risposto al client con HTTP {} dopo un errore verso un servizio a monte\"",
                RequestLog.id(request), status, status);
    }
}
