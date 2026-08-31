package com.zs.portal;

import com.zs.common.enums.UnitOfMeasure;
import com.zs.customer.model.Customer;
import com.zs.customer.repository.CustomerRepository;
import com.zs.portal.dto.CustomerOrderPortalRequest;
import com.zs.portal.service.CustomerPortalService;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.service.SalesOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerPortalServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private SalesOrderService salesOrderService;

    @InjectMocks
    private CustomerPortalService customerPortalService;

    private Product product;
    private Customer customer;
    private CustomerOrderPortalRequest request;
    private SalesOrderResponse salesOrderResponse;

    @BeforeEach
    void setUp() {
        product = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .benchmarkSellingPrice(new BigDecimal("35.00"))
                .isActive(true)
                .build();
        product.setId(1L);

        customer = Customer.builder()
                .customerCode("CUST-29ABCD")
                .name("Apex Pharma Labs Ltd")
                .gstNumber("29ABCDE1234F1Z5")
                .email("procurement@apexpharma.com")
                .address("Plot 10, SEZ Bengaluru")
                .isActive(true)
                .build();
        customer.setId(10L);

        request = CustomerOrderPortalRequest.builder()
                .companyName("Apex Pharma Labs Ltd")
                .gstNumber("29ABCDE1234F1Z5")
                .email("procurement@apexpharma.com")
                .phone("+91-9876543210")
                .deliveryAddress("Plot 10, SEZ Bengaluru")
                .productId(1L)
                .quantity(new BigDecimal("500.00"))
                .build();

        salesOrderResponse = SalesOrderResponse.builder()
                .id(100L)
                .orderNumber("SO-1001")
                .orderedQuantity(new BigDecimal("500.00"))
                .totalAmount(new BigDecimal("17500.00"))
                .build();
    }

    @Test
    @DisplayName("Should place order for new customer and auto-register account with GSTIN")
    void placePortalOrder_newCustomer_success() {
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(customerRepository.findByGstNumber("29ABCDE1234F1Z5")).thenReturn(Optional.empty());
        when(customerRepository.findAll()).thenReturn(List.of());
        when(customerRepository.save(any(Customer.class))).thenReturn(customer);
        when(salesOrderService.createSalesOrder(any(SalesOrderRequest.class))).thenReturn(salesOrderResponse);

        SalesOrderResponse response = customerPortalService.placePortalOrder(request);

        assertThat(response).isNotNull();
        assertThat(response.getOrderNumber()).isEqualTo("SO-1001");
        verify(customerRepository, atLeastOnce()).save(any(Customer.class));
        verify(salesOrderService).createSalesOrder(any(SalesOrderRequest.class));
    }

    @Test
    @DisplayName("Should place order for existing customer identified by GSTIN")
    void placePortalOrder_existingCustomer_success() {
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(customerRepository.findByGstNumber("29ABCDE1234F1Z5")).thenReturn(Optional.of(customer));
        when(customerRepository.save(any(Customer.class))).thenReturn(customer);
        when(salesOrderService.createSalesOrder(any(SalesOrderRequest.class))).thenReturn(salesOrderResponse);

        SalesOrderResponse response = customerPortalService.placePortalOrder(request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(100L);
        verify(salesOrderService).createSalesOrder(any(SalesOrderRequest.class));
    }

    @Test
    @DisplayName("Should get active chemical products catalog")
    void getAvailableCatalog_success() {
        when(productRepository.findByIsActiveTrue()).thenReturn(List.of(product));

        List<Product> catalog = customerPortalService.getAvailableCatalog();

        assertThat(catalog).hasSize(1);
        assertThat(catalog.get(0).getCode()).isEqualTo("CHEM-HCL-37");
    }
}
