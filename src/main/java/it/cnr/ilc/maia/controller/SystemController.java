package it.cnr.ilc.maia.controller;

import it.cnr.ilc.maia.SecurityInterceptor;
import it.cnr.ilc.maia.dto.UserDto;
import it.cnr.ilc.maia.model.Role;
import it.cnr.ilc.maia.service.ActivityService;
import it.cnr.ilc.maia.service.ActivityService.ActivitySnapshot;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import it.cnr.ilc.maia.utils.UserUtils;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.AbstractEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value = "/api/system")
@RequiredArgsConstructor
public class SystemController {

    private final ActivityService activity;

    @Autowired
    protected Environment environment;

    @GetMapping("info")
    public Map<String, Object> info() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("application.name", environment.getProperty("application.name"));
        info.put("application.version", environment.getProperty("application.version"));
        return info;
    }

    @GetMapping("activity")
    public ResponseEntity<ActivitySnapshot> activity(HttpServletRequest request) {
        UserDto user = SecurityInterceptor.authenticatedUser(request);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (user.getRole() != Role.ADMINISTRATOR) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(activity.snapshot(user.getId()));
    }

    @GetMapping("environment")
    public Map<String, Map<String, String>> environment() throws Exception {
        if (!UserUtils.getLoggedUser().getRole().equals(Role.ADMINISTRATOR)) {
            throw new Exception("not allowed");
        }
        Map<String, Map<String, String>> map = new HashMap();
        for (PropertySource propertySource : ((AbstractEnvironment) environment).getPropertySources()) {
            if (propertySource instanceof MapPropertySource mapPropertySource) {
                map.put(mapPropertySource.getName(),
                        mapPropertySource.getSource().entrySet().stream()
                                .filter(e -> !e.getKey().toLowerCase().contains("password"))
                                .collect(Collectors.toMap(e -> e.getKey(), e -> e.getValue().toString())));
            }
        }
        return map;
    }

}
