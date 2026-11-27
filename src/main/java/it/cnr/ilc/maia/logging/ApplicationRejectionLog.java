package it.cnr.ilc.maia.logging;

import it.cnr.ilc.maia.exception.ExpectedRequestException.Reason;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ApplicationRejectionLog {

    private static final Logger LOG = LoggerFactory.getLogger("maia.application");

    private ApplicationRejectionLog() {
    }

    public static void warn(HttpServletRequest request, Reason reason, int status) {
        LOG.warn("event={} request_id={} route={} reason={} client_status={} message=\"{}\"",
                reason.event(), RequestLog.id(request), RequestLog.route(request), reason, status, reason.logMessage());
    }
}
