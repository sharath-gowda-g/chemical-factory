package com.zs.portal;

import com.zs.common.enums.UnitOfMeasure;
import com.zs.customer.model.Customer;
import com.zs.customer.service.CustomerService;
import com.zs.portal.dto.CustomerOrderPortalRequest;
import com.zs.portal.service.CustomerPortalService;
import com.zs.product.model.Product;
import com.zs.product.dto.ProductResponse;
import com.zs.product.service.ProductService;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.fulfillment.service.SalesOrderPlacementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerPortalServiceTest {

    @Mock
    private CustomerService customerService;

    @Mock
    private ProductService productService;

    @Mock
    private SalesOrderPlacementService salesOrderPlacementService;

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
    @DisplayName("Should place order for new customer, delegating auto-registration by GSTIN to the customer module")
    void placePortalOrder_newCustomer_success() {
        CustomerOrderPortalRequest messyRequest = CustomerOrderPortalRequest.builder()
                .companyName("  Apex Pharma Labs Ltd ")
                .gstNumber(" 29abcde1234f1z5 ")
                .email(" Procurement@ApexPharma.com ")
                .phone("+91-9876543210")
                .deliveryAddress("Plot 10, SEZ Bengaluru")
                .productId(1L)
                .quantity(new BigDecimal("500.00"))
                .build();
        when(productService.getProductEntity(1L)).thenReturn(product);
        when(customerService.resolvePortalCustomer("Apex Pharma Labs Ltd", "29ABCDE1234F1Z5",
                "procurement@apexpharma.com", "+91-9876543210", "Plot 10, SEZ Bengaluru")).thenReturn(customer);
        when(salesOrderPlacementService.placeCustomerOrder(any(SalesOrderRequest.class))).thenReturn(salesOrderResponse);

        SalesOrderResponse response = customerPortalService.placePortalOrder(messyRequest);

        assertThat(response).isNotNull();
        assertThat(response.getOrderNumber()).isEqualTo("SO-1001");
        ArgumentCaptor<SalesOrderRequest> captor = ArgumentCaptor.forClass(SalesOrderRequest.class);
        verify(salesOrderPlacementService).placeCustomerOrder(captor.capture());
        assertThat(captor.getValue().getCustomerId()).isEqualTo(10L);
        assertThat(captor.getValue().getProductId()).isEqualTo(1L);
        assertThat(captor.getValue().getOrderedQuantity()).isEqualByComparingTo("500.00");
        assertThat(captor.getValue().getUnitPrice()).isEqualByComparingTo("35.00");
        assertThat(captor.getValue().getNotes()).contains("29ABCDE1234F1Z5");
    }

    @Test
    @DisplayName("Should place order for existing customer identified by GSTIN")
    void placePortalOrder_existingCustomer_success() {
        when(productService.getProductEntity(1L)).thenReturn(product);
        when(customerService.resolvePortalCustomer("Apex Pharma Labs Ltd", "29ABCDE1234F1Z5",
                "procurement@apexpharma.com", "+91-9876543210", "Plot 10, SEZ Bengaluru")).thenReturn(customer);
        when(salesOrderPlacementService.placeCustomerOrder(any(SalesOrderRequest.class))).thenReturn(salesOrderResponse);

        SalesOrderResponse response = customerPortalService.placePortalOrder(request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(100L);
        verify(salesOrderPlacementService).placeCustomerOrder(any(SalesOrderRequest.class));
    }

    @Test
    @DisplayName("Should get active chemical products catalog")
    void getAvailableCatalog_success() {
        ProductResponse catalogItem = ProductResponse.builder()
                .id(1L)
                .code("CHEM-HCL-37")
                .isActive(true)
                .build();
        when(productService.getActiveCatalog()).thenReturn(List.of(catalogItem));

        List<ProductResponse> catalog = customerPortalService.getAvailableCatalog();

        assertThat(catalog).hasSize(1);
        assertThat(catalog.get(0).getCode()).isEqualTo("CHEM-HCL-37");
    }
}
