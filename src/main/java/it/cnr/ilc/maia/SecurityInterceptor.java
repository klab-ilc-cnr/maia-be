package it.cnr.ilc.maia;

import it.cnr.ilc.maia.dto.UserDto;
import it.cnr.ilc.maia.service.ActivityService;
import it.cnr.ilc.maia.service.AuthenticationService;
import it.cnr.ilc.maia.service.AuthenticationService.AuthenticationException;
import it.cnr.ilc.maia.utils.LoggedUserHolder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

/**
 *
 * @author oakgen
 */
@RequiredArgsConstructor
public class SecurityInterceptor implements HandlerInterceptor {

    private static final String AUTHENTICATED_USER = SecurityInterceptor.class.getName() + ".user";

    @NonNull
    private final AuthenticationService authenticationService;
    @NonNull
    private final ActivityService activity;

    public static UserDto authenticatedUser(HttpServletRequest request) {
        return (UserDto) request.getAttribute(AUTHENTICATED_USER);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws AuthenticationException {
        if (!request.getMethod().equals(RequestMethod.OPTIONS.name())) {
            String jwtToken = request.getHeader("authorization");
            if (jwtToken == null) {
                throw new AuthenticationException("jwt token missing");
            }
            if (!jwtToken.toLowerCase().startsWith("bearer ")) {
                throw new AuthenticationException("invalid token type");
            }
            jwtToken = jwtToken.substring(7);
            UserDto userDto = authenticationService.validate(jwtToken);
            LoggedUserHolder.setUser(userDto);
            if (userDto != null) {
                request.setAttribute(AUTHENTICATED_USER, userDto);
                if (!ActivityService.STATUS_PATH.equals(request.getServletPath())) {
                    activity.recordAuthenticatedActivity(userDto.getId(), userDto.getUsername());
                }
            }
        }
        return true;
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler, @Nullable ModelAndView modelAndView) throws Exception {
        LoggedUserHolder.remove();
    }
}
