package com.zs.auth.config;

import com.zs.auth.enums.Role;
import com.zs.auth.model.User;
import com.zs.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Initializes default user credentials on first startup for immediate testing and verification.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (!userRepository.existsByEmailIgnoreCase("admin@chemicalfactory.com")) {
            User admin = User.builder()
                    .email("admin@chemicalfactory.com")
                    .passwordHash(passwordEncoder.encode("Admin@1234"))
                    .fullName("Factory Operations Admin")
                    .role(Role.ROLE_MANUFACTURER)
                    .companyName("Chemical Factory Direct")
                    .isActive(true)
                    .isEmailVerified(true)
                    .build();
            userRepository.save(admin);
            log.info("Seeded default admin user: admin@chemicalfactory.com / Admin@1234 (ROLE_MANUFACTURER)");
        }

        if (!userRepository.existsByEmailIgnoreCase("customer@apexpharma.com")) {
            User customer = User.builder()
                    .email("customer@apexpharma.com")
                    .passwordHash(passwordEncoder.encode("Customer@1234"))
                    .fullName("Apex Procurement Team")
                    .role(Role.ROLE_CUSTOMER)
                    .companyName("Apex Pharma Labs Ltd")
                    .isActive(true)
                    .isEmailVerified(true)
                    .build();
            userRepository.save(customer);
            log.info("Seeded default customer user: customer@apexpharma.com / Customer@1234 (ROLE_CUSTOMER)");
        }
    }
}
