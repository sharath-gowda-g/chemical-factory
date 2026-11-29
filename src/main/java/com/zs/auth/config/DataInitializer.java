package com.zs.auth.config;

import com.zs.auth.enums.Role;
import com.zs.auth.model.User;
import com.zs.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the accounts needed to get started.
 * <ul>
 *   <li><b>Demo users</b> (well-known passwords, for local development and tests only) are created
 *       only when {@code app.seed.demo-users=true}. Never enable this in production.</li>
 *   <li><b>First administrator</b>: if no administrator exists yet and
 *       {@code app.bootstrap.admin-email} / {@code app.bootstrap.admin-password} are set
 *       (env {@code BOOTSTRAP_ADMIN_EMAIL} / {@code BOOTSTRAP_ADMIN_PASSWORD}), that account is
 *       created. Since public registration only creates customers, every other staff account is
 *       then provisioned by an administrator.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements CommandLineRunner {

    static final String ADMIN_EMAIL = "admin@chemicalfactory.com";
    static final String CUSTOMER_EMAIL = "customer@apexpharma.com";

    private static final String PASSWORD_POLICY = "^(?=.*[A-Za-z])(?=.*\\d).{8,128}$";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.seed.demo-users:false}")
    private boolean seedDemoUsers;

    @Value("${app.bootstrap.admin-email:}")
    private String bootstrapAdminEmail;

    @Value("${app.bootstrap.admin-password:}")
    private String bootstrapAdminPassword;

    @Override
    @Transactional
    public void run(String... args) {
        if (seedDemoUsers) {
            log.warn("app.seed.demo-users=true: ensuring demo accounts with well-known passwords exist. Never enable this in production.");
            seedAdmin();
            seedCustomer();
        }
        bootstrapFirstAdmin();
    }

    private void bootstrapFirstAdmin() {
        if (userRepository.existsByRole(Role.ROLE_ADMIN)) {
            return;
        }
        if (bootstrapAdminEmail.isBlank() || bootstrapAdminPassword.isBlank()) {
            log.warn("No administrator account exists. Set BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD to create one.");
            return;
        }
        if (!bootstrapAdminPassword.matches(PASSWORD_POLICY)) {
            log.error("BOOTSTRAP_ADMIN_PASSWORD must be at least 8 characters with a letter and a digit; administrator not created.");
            return;
        }
        String email = bootstrapAdminEmail.trim().toLowerCase();
        userRepository.save(User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(bootstrapAdminPassword))
                .fullName("Administrator")
                .role(Role.ROLE_ADMIN)
                .isActive(true)
                .isEmailVerified(true)
                .build());
        log.info("Created first administrator account {}", email);
    }

    private void seedAdmin() {
        userRepository.findByEmailIgnoreCase(ADMIN_EMAIL).ifPresentOrElse(
                existing -> {
                    // Databases created before roles were enforced seeded this account as ROLE_MANUFACTURER.
                    if (existing.getRole() != Role.ROLE_ADMIN) {
                        existing.setRole(Role.ROLE_ADMIN);
                        userRepository.save(existing);
                        log.info("Upgraded seeded account {} to ROLE_ADMIN", ADMIN_EMAIL);
                    }
                },
                () -> {
                    userRepository.save(User.builder()
                            .email(ADMIN_EMAIL)
                            .passwordHash(passwordEncoder.encode("Admin@1234"))
                            .fullName("Factory Operations Admin")
                            .role(Role.ROLE_ADMIN)
                            .companyName("Chemical Factory Direct")
                            .isActive(true)
                            .isEmailVerified(true)
                            .build());
                    log.info("Seeded default admin user: {} (ROLE_ADMIN)", ADMIN_EMAIL);
                });
    }

    private void seedCustomer() {
        if (userRepository.existsByEmailIgnoreCase(CUSTOMER_EMAIL)) {
            return;
        }
        userRepository.save(User.builder()
                .email(CUSTOMER_EMAIL)
                .passwordHash(passwordEncoder.encode("Customer@1234"))
                .fullName("Apex Procurement Team")
                .role(Role.ROLE_CUSTOMER)
                .companyName("Apex Pharma Labs Ltd")
                .isActive(true)
                .isEmailVerified(true)
                .build());
        log.info("Seeded default customer user: {} (ROLE_CUSTOMER)", CUSTOMER_EMAIL);
    }
}
