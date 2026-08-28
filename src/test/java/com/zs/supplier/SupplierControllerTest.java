package com.zs.supplier;

import com.zs.common.response.ApiResponse;
import com.zs.supplier.controller.SupplierController;
import com.zs.supplier.dto.SupplierRequest;
import com.zs.supplier.dto.SupplierResponse;
import com.zs.supplier.service.SupplierService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SupplierControllerTest {

    @Mock
    private SupplierService supplierService;

    @InjectMocks
    private SupplierController supplierController;

    private SupplierResponse supplierResponse;
    private SupplierRequest supplierRequest;

    @BeforeEach
    void setUp() {
        supplierResponse = SupplierResponse.builder()
                .id(1L)
                .supplierCode("SUPP-GLOBAL")
                .name("Global Reagents Inc")
                .isApproved(true)
                .build();

        supplierRequest = SupplierRequest.builder()
                .supplierCode("SUPP-GLOBAL")
                .name("Global Reagents Inc")
                .isApproved(true)
                .build();
    }

    @Test
    @DisplayName("Should return HTTP 201 when registering supplier")
    void createSupplier_returns201() {
        when(supplierService.createSupplier(supplierRequest)).thenReturn(supplierResponse);

        ResponseEntity<ApiResponse<SupplierResponse>> response = supplierController.createSupplier(supplierRequest);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().getData().getSupplierCode()).isEqualTo("SUPP-GLOBAL");
    }

    @Test
    @DisplayName("Should return HTTP 200 when getting supplier by ID")
    void getSupplierById_returns200() {
        when(supplierService.getSupplierById(1L)).thenReturn(supplierResponse);

        ResponseEntity<ApiResponse<SupplierResponse>> response = supplierController.getSupplierById(1L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData().getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Should return HTTP 200 when listing suppliers")
    void getAllSuppliers_returns200() {
        when(supplierService.getAllSuppliers()).thenReturn(List.of(supplierResponse));

        ResponseEntity<ApiResponse<List<SupplierResponse>>> response = supplierController.getAllSuppliers();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData()).hasSize(1);
    }
}
