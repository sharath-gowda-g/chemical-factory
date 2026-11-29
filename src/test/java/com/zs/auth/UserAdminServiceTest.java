package com.zs.auth;

import org.springframework.data.domain.Sort;
import com.zs.auth.dto.CreateUserRequest;
import com.zs.auth.dto.UserSummaryResponse;
import com.zs.auth.enums.Role;
import com.zs.auth.model.User;
import com.zs.auth.repository.UserRepository;
import com.zs.auth.service.UserAdminService;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.service.SupplierService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserAdminServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private SupplierService supplierService;

    @InjectMocks
    private UserAdminService userAdminService;

    private CreateUserRequest request;

    @BeforeEach
    void setUp() {
        request = CreateUserRequest.builder()
                .email("  Operator@ChemicalFactory.com ")
                .password("Operator@1234")
                .fullName(" Plant Operator ")
                .role(Role.ROLE_MANUFACTURER)
                .companyName("Chemical Factory Direct")
                .build();
    }

    @Test
    @DisplayName("Creates an active, verified account with the requested role and a hashed password")
    void createUser_success() {
        when(userRepository.existsByEmailIgnoreCase("operator@chemicalfactory.com")).thenReturn(false);
        when(passwordEncoder.encode("Operator@1234")).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserSummaryResponse response = userAdminService.createUser(request);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        User user = saved.getValue();
        assertThat(user.getEmail()).isEqualTo("operator@chemicalfactory.com");
        assertThat(user.getFullName()).isEqualTo("Plant Operator");
        assertThat(user.getPasswordHash()).isEqualTo("hashed");
        assertThat(user.getRole()).isEqualTo(Role.ROLE_MANUFACTURER);
        assertThat(user.getIsActive()).isTrue();
        assertThat(user.getIsEmailVerified()).isTrue();

        assertThat(response.getRole()).isEqualTo(Role.ROLE_MANUFACTURER);
        assertThat(response.getEmail()).isEqualTo("operator@chemicalfactory.com");
    }

    @Test
    @DisplayName("Rejects an email that is already registered")
    void createUser_duplicateEmail_throws() {
        when(userRepository.existsByEmailIgnoreCase("operator@chemicalfactory.com")).thenReturn(true);

        assertThatThrownBy(() -> userAdminService.createUser(request))
                .isInstanceOf(DuplicateResourceException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Lists users without exposing password hashes")
    void listUsers_mapsToSummaries() {
        User admin = User.builder()
                .email("admin@chemicalfactory.com")
                .passwordHash("secret-hash")
                .fullName("Admin")
                .role(Role.ROLE_ADMIN)
                .isActive(true)
                .isEmailVerified(true)
                .build();
        when(userRepository.findAll(any(Sort.class))).thenReturn(List.of(admin));

        List<UserSummaryResponse> users = userAdminService.listUsers();

        assertThat(users).singleElement()
                .satisfies(u -> {
                    assertThat(u.getEmail()).isEqualTo("admin@chemicalfactory.com");
                    assertThat(u.getRole()).isEqualTo(Role.ROLE_ADMIN);
                });
        assertThat(UserSummaryResponse.class.getDeclaredFields())
                .extracting("name")
                .doesNotContain("passwordHash");
    }

    @Test
    @DisplayName("Creates a supplier login linked to its supplier, defaulting company name to the supplier's")
    void createUser_supplierLogin_linkedToSupplier() {
        Supplier supplier = Supplier.builder().supplierCode("SUPP-1").name("Global Acids").build();
        supplier.setId(7L);
        request.setRole(Role.ROLE_SUPPLIER);
        request.setSupplierId(7L);
        request.setCompanyName(null);
        when(userRepository.existsByEmailIgnoreCase("operator@chemicalfactory.com")).thenReturn(false);
        when(supplierService.getSupplierEntity(7L)).thenReturn(supplier);
        when(passwordEncoder.encode("Operator@1234")).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserSummaryResponse response = userAdminService.createUser(request);

        assertThat(response.getRole()).isEqualTo(Role.ROLE_SUPPLIER);
        assertThat(response.getSupplierId()).isEqualTo(7L);
        assertThat(response.getCompanyName()).isEqualTo("Global Acids");
    }

    @Test
    @DisplayName("Rejects a supplier login without a supplier")
    void createUser_supplierLoginWithoutSupplier_throws() {
        request.setRole(Role.ROLE_SUPPLIER);
        request.setSupplierId(null);
        when(userRepository.existsByEmailIgnoreCase("operator@chemicalfactory.com")).thenReturn(false);

        assertThatThrownBy(() -> userAdminService.createUser(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("supplierId is required");
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rejects a supplier link on a non-supplier account")
    void createUser_staffWithSupplierLink_throws() {
        request.setSupplierId(7L);
        when(userRepository.existsByEmailIgnoreCase("operator@chemicalfactory.com")).thenReturn(false);

        assertThatThrownBy(() -> userAdminService.createUser(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("only be set for a ROLE_SUPPLIER");
        verify(userRepository, never()).save(any());
    }
}
