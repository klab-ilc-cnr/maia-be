package it.cnr.ilc.maia.logging;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

final class RequestLog {

    private static final String ID_ATTRIBUTE = RequestLog.class.getName() + ".id";

    private RequestLog() {
    }

    static HttpServletRequest currentRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest() : null;
    }

    static String id(HttpServletRequest request) {
        if (request == null) {
            return "-";
        }
        if (request.getAttribute(ID_ATTRIBUTE) instanceof String id) {
            return id;
        }
        String id = UUID.randomUUID().toString();
        request.setAttribute(ID_ATTRIBUTE, id);
        return id;
    }

    static String route(HttpServletRequest request) {
        Object pattern = request == null ? null : request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern == null ? "-" : pattern.toString();
    }
}
