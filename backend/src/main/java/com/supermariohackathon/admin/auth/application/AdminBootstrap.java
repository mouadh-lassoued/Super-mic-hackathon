package com.supermariohackathon.admin.auth.application;

import com.supermariohackathon.config.SecurityProperties;
import com.supermariohackathon.entity.Admin;
import com.supermariohackathon.repository.AdminRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AdminRepository adminRepository;
    private final PasswordEncoder passwordEncoder;
    private final SecurityProperties properties;

    public AdminBootstrap(
            AdminRepository adminRepository,
            PasswordEncoder passwordEncoder,
            SecurityProperties properties) {
        this.adminRepository = adminRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String email = AdminAuthService.normalizeEmail(properties.bootstrapAdminEmail());
        String password = properties.bootstrapAdminPassword();
        if (email.isBlank() || password == null || password.isBlank()) {
            return;
        }
        if (adminRepository.existsByEmailIgnoreCase(email)) {
            return;
        }
        adminRepository.save(new Admin(email, passwordEncoder.encode(password), "Administrator"));
        log.info("Bootstrap administrator account created for {}", email);
    }
}
