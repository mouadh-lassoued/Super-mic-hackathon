package com.supermariohackathon.registration.api;

import com.supermariohackathon.config.SecurityProperties;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.registration.application.RegistrationService;
import com.supermariohackathon.security.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/registration/teams")
public class RegistrationController {

    private final RegistrationService registrationService;
    private final RateLimitService rateLimitService;
    private final SecurityProperties properties;

    public RegistrationController(
            RegistrationService registrationService,
            RateLimitService rateLimitService,
            SecurityProperties properties) {
        this.registrationService = registrationService;
        this.rateLimitService = rateLimitService;
        this.properties = properties;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrationResponse register(
            @Valid @RequestBody RegisterTeamRequest request, HttpServletRequest httpRequest) {
        String key = "registration:" + httpRequest.getRemoteAddr();
        if (!rateLimitService.isAllowed(
                key, properties.registrationMaxAttempts(), properties.registrationRateLimitWindow())) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "RATE_LIMITED",
                    "Too many registration attempts. Please wait a few minutes and try again.");
        }
        rateLimitService.recordFailure(key, properties.registrationRateLimitWindow());
        return registrationService.register(request);
    }
}
