package com.zs.portal;

import com.zs.auth.service.AuthService;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.InvalidRequestException;
import com.zs.customer.model.Customer;
import com.zs.customer.service.CustomerService;
import com.zs.portal.dto.CustomerOrderPortalRequest;
import com.zs.portal.dto.CustomerOrderView;
import com.zs.portal.service.CustomerPortalService;
import com.zs.product.model.Product;
import com.zs.product.dto.ProductResponse;
import com.zs.product.service.ProductService;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.service.SalesOrderService;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

    @Mock
    private SalesOrderService salesOrderService;

    @Mock
    private AuthService authService;

    @InjectMocks
    private CustomerPortalService customerPortalService;

    private Product product;
    private Customer customer;
    private CustomerOrderPortalRequest request;
    private SalesOrderResponse salesOrderResponse;
    private SalesOrder savedOrder;

    private static final String ACCOUNT = "buyer@apexpharma.com";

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
                .customerCode("CUST-29ABCD")
                .orderedQuantity(new BigDecimal("500.00"))
                .totalAmount(new BigDecimal("17500.00"))
                .totalCost(new BigDecimal("6000.00"))
                .grossProfit(new BigDecimal("11500.00"))
                .lines(List.of(SalesOrderResponse.Line.builder()
                        .lineNumber(1)
                        .productCode("CHEM-HCL-37")
                        .orderedQuantity(new BigDecimal("500.00"))
                        .unit(UnitOfMeasure.LITER)
                        .unitPrice(new BigDecimal("35.00"))
                        .lineAmount(new BigDecimal("17500.00"))
                        .unitCost(new BigDecimal("12.00"))
                        .build()))
                .build();

        savedOrder = SalesOrder.builder()
                .orderNumber("SO-1001")
                .customer(customer)
                .orderDate(LocalDate.of(2026, 11, 1))
                .expectedDeliveryDate(LocalDate.of(2026, 11, 8))
                .totalAmount(new BigDecimal("17500.00"))
                .build();
        savedOrder.setId(100L);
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
        when(authService.getLinkedCustomerId(ACCOUNT)).thenReturn(Optional.empty());
        when(customerService.resolvePortalCustomer("Apex Pharma Labs Ltd", "29ABCDE1234F1Z5",
                "procurement@apexpharma.com", "+91-9876543210", "Plot 10, SEZ Bengaluru")).thenReturn(customer);
        when(salesOrderPlacementService.placeCustomerOrder(any(SalesOrderRequest.class))).thenReturn(salesOrderResponse);
        when(salesOrderService.getSalesOrderEntity(100L)).thenReturn(savedOrder);

        CustomerOrderView response = customerPortalService.placePortalOrder(ACCOUNT, messyRequest);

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
        when(authService.getLinkedCustomerId(ACCOUNT)).thenReturn(Optional.of(10L));
        when(customerService.getCustomerEntity(10L)).thenReturn(customer);
        when(customerService.resolvePortalCustomer("Apex Pharma Labs Ltd", "29ABCDE1234F1Z5",
                "procurement@apexpharma.com", "+91-9876543210", "Plot 10, SEZ Bengaluru")).thenReturn(customer);
        when(salesOrderPlacementService.placeCustomerOrder(any(SalesOrderRequest.class))).thenReturn(salesOrderResponse);
        when(salesOrderService.getSalesOrderEntity(100L)).thenReturn(savedOrder);

        CustomerOrderView response = customerPortalService.placePortalOrder(ACCOUNT, request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(100L);
        // Customer-safe view: order data and dates, legacy single-line fields, no cost figures
        assertThat(response.getProductCode()).isEqualTo("CHEM-HCL-37");
        assertThat(response.getTotalAmount()).isEqualByComparingTo("17500.00");
        assertThat(response.getOrderDate()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(response.getExpectedDeliveryDate()).isEqualTo(LocalDate.of(2026, 11, 8));
        assertThat(response.getLines()).singleElement()
                .satisfies(l -> assertThat(l.getLineAmount()).isEqualByComparingTo("17500.00"));
        verify(salesOrderPlacementService).placeCustomerOrder(any(SalesOrderRequest.class));
        // Already linked: the link is not changed
        verify(authService, never()).linkCustomer(any(), any());
    }

    @Test
    @DisplayName("Should link an unlinked account to the resolved customer on its first order")
    void placePortalOrder_unlinkedAccount_isLinkedAfterFirstOrder() {
        when(productService.getProductEntity(1L)).thenReturn(product);
        when(authService.getLinkedCustomerId(ACCOUNT)).thenReturn(Optional.empty());
        when(customerService.resolvePortalCustomer("Apex Pharma Labs Ltd", "29ABCDE1234F1Z5",
                "procurement@apexpharma.com", "+91-9876543210", "Plot 10, SEZ Bengaluru")).thenReturn(customer);
        when(salesOrderPlacementService.placeCustomerOrder(any(SalesOrderRequest.class))).thenReturn(salesOrderResponse);
        when(salesOrderService.getSalesOrderEntity(100L)).thenReturn(savedOrder);

        customerPortalService.placePortalOrder(ACCOUNT, request);

        verify(authService).linkCustomer(ACCOUNT, 10L);
    }

    @Test
    @DisplayName("Should refuse an order from a linked account whose GSTIN does not match its company")
    void placePortalOrder_linkedAccountWithDifferentGstin_throws() {
        Customer otherCompany = Customer.builder()
                .customerCode("CUST-27ZZZZ")
                .gstNumber("27ZZZZZ9999Z1Z9")
                .build();
        otherCompany.setId(20L);
        when(productService.getProductEntity(1L)).thenReturn(product);
        when(authService.getLinkedCustomerId(ACCOUNT)).thenReturn(Optional.of(20L));
        when(customerService.getCustomerEntity(20L)).thenReturn(otherCompany);

        assertThatThrownBy(() -> customerPortalService.placePortalOrder(ACCOUNT, request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("GSTIN");
        verify(customerService, never()).resolvePortalCustomer(any(), any(), any(), any(), any());
        verify(salesOrderPlacementService, never()).placeCustomerOrder(any());
        verify(authService, never()).linkCustomer(any(), any());
    }

    @Test
    @DisplayName("Should return no orders for an account that is not yet linked to a customer")
    void getMyOrders_unlinkedAccount_returnsEmpty() {
        when(authService.getLinkedCustomerId(ACCOUNT)).thenReturn(Optional.empty());

        assertThat(customerPortalService.getMyOrders(ACCOUNT)).isEmpty();
        verify(salesOrderService, never()).getOrdersForCustomer(any());
    }

    @Test
    @DisplayName("Should return the linked customer's own orders")
    void getMyOrders_linkedAccount_returnsCustomersOrders() {
        when(authService.getLinkedCustomerId(ACCOUNT)).thenReturn(Optional.of(10L));
        when(salesOrderService.getOrdersForCustomer(10L)).thenReturn(List.of(savedOrder));

        List<CustomerOrderView> orders = customerPortalService.getMyOrders(ACCOUNT);

        assertThat(orders).extracting(CustomerOrderView::getOrderNumber).containsExactly("SO-1001");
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
