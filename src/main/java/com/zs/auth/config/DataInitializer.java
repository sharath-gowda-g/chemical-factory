package com.zs.auth.config;

import com.zs.auth.enums.Role;
import com.zs.auth.model.User;
import com.zs.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Initializes default user credentials on first startup for immediate testing and verification.
 * <p>
 * The seeded administrator is the bootstrap account: since public registration only creates
 * customers, every other staff account is provisioned by an administrator.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements CommandLineRunner {

    static final String ADMIN_EMAIL = "admin@chemicalfactory.com";
    static final String CUSTOMER_EMAIL = "customer@apexpharma.com";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(String... args) {
        seedAdmin();
        seedCustomer();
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
