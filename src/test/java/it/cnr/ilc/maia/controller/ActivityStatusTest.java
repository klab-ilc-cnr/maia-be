package it.cnr.ilc.maia.controller;

import it.cnr.ilc.maia.ActivityTrackingFilter;
import it.cnr.ilc.maia.RestExceptionHandler;
import it.cnr.ilc.maia.SecurityInterceptor;
import it.cnr.ilc.maia.dto.UserDto;
import it.cnr.ilc.maia.model.Role;
import it.cnr.ilc.maia.service.ActivityService;
import it.cnr.ilc.maia.service.AuthenticationService;
import it.cnr.ilc.maia.service.AuthenticationService.AuthenticationException;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ActivityStatusTest {

    @Test
    void onlyAdministratorCanReadStatusAndTheStatusRequestIsNotCounted() throws Exception {
        var activity = new ActivityService();
        var authentication = mock(AuthenticationService.class);
        when(authentication.validate("staff")).thenReturn(user(2, Role.ADMINISTRATOR));
        when(authentication.validate("viewer")).thenReturn(user(3, Role.VIEWER));
        when(authentication.validate("invalid")).thenThrow(new AuthenticationException("test invalid jwt"));
        when(authentication.validate("unknown-user")).thenReturn(null);

        var system = new SystemController(activity);
        system.environment = new org.springframework.mock.env.MockEnvironment();
        var mvc = MockMvcBuilders.standaloneSetup(system)
                .setControllerAdvice(new RestExceptionHandler())
                .addInterceptors(new SecurityInterceptor(authentication, activity))
                .addFilters(new ActivityTrackingFilter(activity)).build();
        String path = ActivityService.STATUS_PATH;
        mvc.perform(get(path).servletPath(path).header(HttpHeaders.AUTHORIZATION, "Bearer staff"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.activeUsers").value(0))
                .andExpect(jsonPath("$.otherActiveUsers").value(0))
                .andExpect(jsonPath("$.otherActiveUserDetails").isEmpty())
                .andExpect(jsonPath("$.inFlightRequests").value(0))
                .andExpect(jsonPath("$.windowMinutes").value(10))
                .andExpect(jsonPath("$.observedSince").exists());
        mvc.perform(get(path).servletPath(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).servletPath(path).header(HttpHeaders.AUTHORIZATION, "Bearer viewer"))
                .andExpect(status().isForbidden());
        mvc.perform(get(path).servletPath(path).header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(path).servletPath(path).header(HttpHeaders.AUTHORIZATION, "Bearer unknown-user"))
                .andExpect(status().isUnauthorized());
        assertThat(activity.snapshot(2).lastAuthenticatedActivityAt()).isNull();

        mvc.perform(get("/api/system/info").servletPath("/api/system/info").header(HttpHeaders.AUTHORIZATION, "Bearer viewer"))
                .andExpect(status().isOk());
        mvc.perform(get(path).servletPath(path).header(HttpHeaders.AUTHORIZATION, "Bearer staff"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeUsers").value(1))
                .andExpect(jsonPath("$.otherActiveUsers").value(1));

        mvc.perform(get("/api/system/info").servletPath("/api/system/info").header(HttpHeaders.AUTHORIZATION, "Bearer staff"))
                .andExpect(status().isOk());
        mvc.perform(get(path).servletPath(path).header(HttpHeaders.AUTHORIZATION, "Bearer staff"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeUsers").value(2))
                .andExpect(jsonPath("$.otherActiveUsers").value(1))
                .andExpect(jsonPath("$.otherActiveUserDetails.length()").value(1))
                .andExpect(jsonPath("$.otherActiveUserDetails[0].username").value("test-user-3"))
                .andExpect(jsonPath("$.otherActiveUserDetails[0].lastActivityAt").isString())
                .andExpect(jsonPath("$.otherActiveUserDetails[0].userId").doesNotExist());
        assertThat(activity.snapshot(2).inFlightRequests()).isZero();
    }

    @Test
    void countsPublicUpstreamRequestsInFlightAndDecrementsOnFailure() {
        var activity = new ActivityService();
        var filter = new ActivityTrackingFilter(activity);
        var request = new MockHttpServletRequest("GET", "/maia/lexo/repository/namespaces");
        request.setContextPath("/maia");
        request.setServletPath("/lexo/repository/namespaces");
        assertThatThrownBy(() -> filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            assertThat(activity.snapshot(2).inFlightRequests()).isEqualTo(1);
            assertThat(activity.snapshot(2).activeUsers()).isZero();
            throw new ServletException("expected fixture failure");
        })).isInstanceOf(ServletException.class);
        assertThat(activity.snapshot(2).inFlightRequests()).isZero();
    }

    private static UserDto user(long id, Role role) {
        var user = new UserDto();
        user.setId(id);
        user.setUsername("test-user-" + id);
        user.setRole(role);
        return user;
    }
}
