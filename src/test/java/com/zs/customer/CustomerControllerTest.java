package com.zs.customer;

import com.zs.common.response.ApiResponse;
import com.zs.customer.controller.CustomerController;
import com.zs.customer.dto.CustomerRequest;
import com.zs.customer.dto.CustomerResponse;
import com.zs.customer.service.CustomerService;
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
class CustomerControllerTest {

    @Mock
    private CustomerService customerService;

    @InjectMocks
    private CustomerController customerController;

    private CustomerResponse customerResponse;
    private CustomerRequest customerRequest;

    @BeforeEach
    void setUp() {
        customerResponse = CustomerResponse.builder()
                .id(1L)
                .customerCode("CUST-APEX")
                .name("Apex Pharma")
                .email("orders@apexpharma.com")
                .isActive(true)
                .build();

        customerRequest = CustomerRequest.builder()
                .customerCode("CUST-APEX")
                .name("Apex Pharma")
                .email("orders@apexpharma.com")
                .build();
    }

    @Test
    @DisplayName("Should return HTTP 201 when creating customer")
    void createCustomer_returns201() {
        when(customerService.createCustomer(customerRequest)).thenReturn(customerResponse);

        ResponseEntity<ApiResponse<CustomerResponse>> response = customerController.createCustomer(customerRequest);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().getData().getCustomerCode()).isEqualTo("CUST-APEX");
    }

    @Test
    @DisplayName("Should return HTTP 200 when fetching customer by ID")
    void getCustomerById_returns200() {
        when(customerService.getCustomerById(1L)).thenReturn(customerResponse);

        ResponseEntity<ApiResponse<CustomerResponse>> response = customerController.getCustomerById(1L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData().getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Should return HTTP 200 when listing customers")
    void getAllCustomers_returns200() {
        when(customerService.getAllCustomers()).thenReturn(List.of(customerResponse));

        ResponseEntity<ApiResponse<List<CustomerResponse>>> response = customerController.getAllCustomers();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData()).hasSize(1);
    }
}
