package com.zs.supplier;

import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.supplier.dto.SupplierRequest;
import com.zs.supplier.dto.SupplierResponse;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.repository.SupplierRepository;
import com.zs.supplier.service.SupplierService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SupplierServiceTest {

    @Mock
    private SupplierRepository supplierRepository;

    @InjectMocks
    private SupplierService supplierService;

    private Supplier supplier;
    private SupplierRequest supplierRequest;

    @BeforeEach
    void setUp() {
        supplier = Supplier.builder()
                .supplierCode("SUPP-GLOBAL")
                .name("Global Reagents Inc")
                .email("sales@globalreagents.com")
                .phone("+1-555-0800")
                .address("50 Chem Port Blvd, TX")
                .isApproved(true)
                .isActive(true)
                .build();
        supplier.setId(1L);

        supplierRequest = SupplierRequest.builder()
                .supplierCode("SUPP-GLOBAL")
                .name("Global Reagents Inc")
                .email("sales@globalreagents.com")
                .phone("+1-555-0800")
                .address("50 Chem Port Blvd, TX")
                .isApproved(true)
                .build();
    }

    @Test
    @DisplayName("Should create and return supplier when code is unique")
    void createSupplier_success() {
        when(supplierRepository.existsBySupplierCode("SUPP-GLOBAL")).thenReturn(false);
        when(supplierRepository.save(any(Supplier.class))).thenReturn(supplier);

        SupplierResponse response = supplierService.createSupplier(supplierRequest);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getSupplierCode()).isEqualTo("SUPP-GLOBAL");
        assertThat(response.getIsApproved()).isTrue();
        verify(supplierRepository).save(any(Supplier.class));
    }

    @Test
    @DisplayName("Should throw DuplicateResourceException when supplier code already exists")
    void createSupplier_duplicateCode_throwsException() {
        when(supplierRepository.existsBySupplierCode("SUPP-GLOBAL")).thenReturn(true);

        assertThatThrownBy(() -> supplierService.createSupplier(supplierRequest))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("SUPP-GLOBAL");
    }

    @Test
    @DisplayName("Should find supplier by ID")
    void getSupplierById_success() {
        when(supplierRepository.findById(1L)).thenReturn(Optional.of(supplier));

        SupplierResponse response = supplierService.getSupplierById(1L);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getSupplierCode()).isEqualTo("SUPP-GLOBAL");
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when supplier ID not found")
    void getSupplierById_notFound_throwsException() {
        when(supplierRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> supplierService.getSupplierById(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Should find supplier by supplier code")
    void getSupplierByCode_success() {
        when(supplierRepository.findBySupplierCode("SUPP-GLOBAL")).thenReturn(Optional.of(supplier));

        SupplierResponse response = supplierService.getSupplierByCode("SUPP-GLOBAL");

        assertThat(response).isNotNull();
        assertThat(response.getSupplierCode()).isEqualTo("SUPP-GLOBAL");
    }

    @Test
    @DisplayName("Should list all suppliers")
    void getAllSuppliers_success() {
        when(supplierRepository.findAll()).thenReturn(List.of(supplier));

        List<SupplierResponse> responses = supplierService.getAllSuppliers();

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getSupplierCode()).isEqualTo("SUPP-GLOBAL");
    }
}
