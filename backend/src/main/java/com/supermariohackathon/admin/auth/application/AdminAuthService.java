package com.supermariohackathon.admin.auth.application;

import com.supermariohackathon.config.SecurityProperties;
import com.supermariohackathon.entity.Admin;
import com.supermariohackathon.exception.ApiException;
import com.supermariohackathon.repository.AdminRepository;
import com.supermariohackathon.security.AdminPrincipal;
import com.supermariohackathon.security.RateLimitService;
import java.time.Instant;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminAuthService {

    private final AdminRepository adminRepository;
    private final PasswordEncoder passwordEncoder;
    private final RateLimitService rateLimitService;
    private final SecurityProperties properties;

    public AdminAuthService(
            AdminRepository adminRepository,
            PasswordEncoder passwordEncoder,
            RateLimitService rateLimitService,
            SecurityProperties properties) {
        this.adminRepository = adminRepository;
        this.passwordEncoder = passwordEncoder;
        this.rateLimitService = rateLimitService;
        this.properties = properties;
    }

    @Transactional
    public AdminPrincipal login(String rawEmail, String rawPassword, String clientIp) {
        String email = normalizeEmail(rawEmail);
        String ipKey = "admin-login:ip:" + clientIp;
        String accountKey = "admin-login:account:" + email;
        if (!rateLimitService.isAllowed(
                        ipKey, properties.adminLoginMaxAttempts(), properties.adminLoginRateLimitWindow())
                || !rateLimitService.isAllowed(
                        accountKey, properties.adminLoginMaxAttempts(), properties.adminLoginRateLimitWindow())) {
            throw rateLimited();
        }

        Admin admin = adminRepository.findByEmailIgnoreCase(email).orElse(null);
        if (admin == null
                || !admin.isActive()
                || !passwordEncoder.matches(rawPassword, admin.getPasswordHash())) {
            rateLimitService.recordFailure(ipKey, properties.adminLoginRateLimitWindow());
            rateLimitService.recordFailure(accountKey, properties.adminLoginRateLimitWindow());
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password");
        }
        admin.recordLogin(Instant.now());
        return new AdminPrincipal(admin.getId(), admin.getEmail(), admin.getDisplayName());
    }

    private ApiException rateLimited() {
        return new ApiException(
                HttpStatus.TOO_MANY_REQUESTS,
                "RATE_LIMITED",
                "Too many login attempts. Please try again later.");
    }

    static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
