package it.cnr.ilc.maia.logging;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class AuthenticationAudit {

    private static final Logger LOG = LoggerFactory.getLogger("maia.audit.authentication");
    private static final String HMAC = "HmacSHA256";
    private final SecretKeySpec key;

    public AuthenticationAudit(@Value("${maia.audit.username-key:}") String secret) {
        byte[] bytes = secret.isBlank() ? new SecureRandom().generateSeed(32) : secret.getBytes(StandardCharsets.UTF_8);
        key = new SecretKeySpec(bytes, HMAC);
    }

    public void loginSucceeded(HttpServletRequest request, long userId) {
        LOG.info("event=login_succeeded request_id={} client_ip={} user_id={}",
                RequestLog.id(request), request.getRemoteAddr(), userId);
    }

    public void loginRejected(HttpServletRequest request, String username) {
        if (LOG.isWarnEnabled()) {
            LOG.warn("event=login_rejected request_id={} client_ip={} username_ref={}",
                    RequestLog.id(request), request.getRemoteAddr(), fingerprint(username));
        }
    }

    public void loginError(HttpServletRequest request) {
        LOG.error("event=login_error request_id={} client_ip={}", RequestLog.id(request), request.getRemoteAddr());
    }

    public void renewalFailed(HttpServletRequest request) {
        LOG.warn("event=token_renewal_failed request_id={} client_ip={}", RequestLog.id(request), request.getRemoteAddr());
    }

    private String fingerprint(String username) {
        if (username == null) {
            return "-";
        }
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(username.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ignored) {
            // Audit should not change the outcome of a login attempt.
            return "unavailable";
        }
    }
}
