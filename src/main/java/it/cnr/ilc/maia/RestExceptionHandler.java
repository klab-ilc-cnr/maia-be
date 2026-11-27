package it.cnr.ilc.maia;

import it.cnr.ilc.maia.exception.ExpectedRequestException;
import it.cnr.ilc.maia.logging.ApplicationRejectionLog;
import it.cnr.ilc.maia.logging.AuditedRestTemplate;
import it.cnr.ilc.maia.service.AuthenticationService.AuthenticationException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@ControllerAdvice
public class RestExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(RestClientException.class)
    public void handleUpstreamException(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // Keep the existing 500/error dispatch, without an uncaught exception printed by the container.
        int status = HttpStatus.INTERNAL_SERVER_ERROR.value();
        response.sendError(status);
        AuditedRestTemplate.logClientError(request, status);
    }

    @ExceptionHandler(ExpectedRequestException.class)
    public void handleExpectedRejection(ExpectedRequestException exception, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        int status = HttpStatus.INTERNAL_SERVER_ERROR.value();
        // Preserve the legacy error dispatch and message. Changing the status is a separate API change.
        response.sendError(status, exception.getMessage());
        ApplicationRejectionLog.warn(request, exception.reason(), status);
    }

    @ExceptionHandler({AuthenticationException.class})
    public ResponseEntity<Object> handleAuthenticationException(AuthenticationException ex, WebRequest request) {
        return new ResponseEntity<>(ex.getMessage(), new HttpHeaders(), HttpStatus.UNAUTHORIZED);
    }
}
