package it.cnr.ilc.maia;

import it.cnr.ilc.maia.service.ActivityService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class ActivityTrackingFilter extends OncePerRequestFilter {

    private final ActivityService activity;

    public ActivityTrackingFilter(ActivityService activity) {
        this.activity = activity;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        if (ActivityService.STATUS_PATH.equals(path) || "OPTIONS".equals(request.getMethod())) {
            return true;
        }
        return !inNamespace(path, "/api") && !inNamespace(path, "/texto") && !inNamespace(path, "/lexo");
    }

    private static boolean inNamespace(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        activity.requestStarted();
        try {
            chain.doFilter(request, response);
        } finally {
            activity.requestFinished();
        }
    }
}
