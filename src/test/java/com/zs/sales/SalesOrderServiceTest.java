package com.zs.sales;

import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.customer.model.Customer;
import com.zs.customer.repository.CustomerRepository;
import com.zs.product.model.Product;
import com.zs.product.repository.ProductRepository;
import com.zs.sales.dto.SalesOrderRequest;
import com.zs.sales.dto.SalesOrderResponse;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.repository.SalesOrderRepository;
import com.zs.sales.service.SalesOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SalesOrderServiceTest {

    @Mock
    private SalesOrderRepository salesOrderRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private SalesOrderService salesOrderService;

    private Customer customer;
    private Product product;
    private SalesOrder salesOrder;
    private SalesOrderRequest salesOrderRequest;

    @BeforeEach
    void setUp() {
        customer = Customer.builder()
                .customerCode("CUST-APEX")
                .name("Apex Pharma")
                .address("100 Industrial Way")
                .build();
        customer.setId(1L);

        product = Product.builder()
                .code("CHEM-HCL-37")
                .name("Hydrochloric Acid 37%")
                .unitOfMeasure(UnitOfMeasure.LITER)
                .build();
        product.setId(2L);

        salesOrder = SalesOrder.builder()
                .orderNumber("SO-1001")
                .customer(customer)
                .product(product)
                .orderedQuantity(new BigDecimal("500.00"))
                .unit(UnitOfMeasure.LITER)
                .unitPrice(new BigDecimal("25.00"))
                .totalAmount(new BigDecimal("12500.00"))
                .status(SalesOrderStatus.CONFIRMED)
                .orderDate(LocalDate.now())
                .expectedDeliveryDate(LocalDate.now().plusDays(7))
                .build();
        salesOrder.setId(10L);

        salesOrderRequest = SalesOrderRequest.builder()
                .orderNumber("SO-1001")
                .customerId(1L)
                .productId(2L)
                .orderedQuantity(new BigDecimal("500.00"))
                .unitPrice(new BigDecimal("25.00"))
                .build();
    }

    @Test
    @DisplayName("Should create sales order and calculate total amount automatically")
    void createSalesOrder_success() {
        when(salesOrderRepository.existsByOrderNumber("SO-1001")).thenReturn(false);
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(productRepository.findById(2L)).thenReturn(Optional.of(product));
        when(salesOrderRepository.save(any(SalesOrder.class))).thenReturn(salesOrder);

        SalesOrderResponse response = salesOrderService.createSalesOrder(salesOrderRequest);

        assertThat(response).isNotNull();
        assertThat(response.getOrderNumber()).isEqualTo("SO-1001");
        assertThat(response.getCustomerCode()).isEqualTo("CUST-APEX");
        assertThat(response.getProductCode()).isEqualTo("CHEM-HCL-37");
        assertThat(response.getOrderedQuantity()).isEqualTo(new BigDecimal("500.00"));
        assertThat(response.getTotalAmount()).isEqualTo(new BigDecimal("12500.00"));
        assertThat(response.getStatus()).isEqualTo(SalesOrderStatus.CONFIRMED);
        verify(salesOrderRepository).save(any(SalesOrder.class));
    }

    @Test
    @DisplayName("Should throw DuplicateResourceException when orderNumber already exists")
    void createSalesOrder_duplicateOrderNumber_throwsException() {
        when(salesOrderRepository.existsByOrderNumber("SO-1001")).thenReturn(true);

        assertThatThrownBy(() -> salesOrderService.createSalesOrder(salesOrderRequest))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("SO-1001");
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when customer is not found")
    void createSalesOrder_customerNotFound_throwsException() {
        when(salesOrderRepository.existsByOrderNumber("SO-1001")).thenReturn(false);
        when(customerRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> salesOrderService.createSalesOrder(salesOrderRequest))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Customer");
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when product is not found")
    void createSalesOrder_productNotFound_throwsException() {
        when(salesOrderRepository.existsByOrderNumber("SO-1001")).thenReturn(false);
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(productRepository.findById(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> salesOrderService.createSalesOrder(salesOrderRequest))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Product");
    }

    @Test
    @DisplayName("Should find sales order by ID")
    void getSalesOrderById_success() {
        when(salesOrderRepository.findById(10L)).thenReturn(Optional.of(salesOrder));

        SalesOrderResponse response = salesOrderService.getSalesOrderById(10L);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(10L);
        assertThat(response.getOrderNumber()).isEqualTo("SO-1001");
    }

    @Test
    @DisplayName("Should find sales order by order number")
    void getSalesOrderByOrderNumber_success() {
        when(salesOrderRepository.findByOrderNumber("SO-1001")).thenReturn(Optional.of(salesOrder));

        SalesOrderResponse response = salesOrderService.getSalesOrderByOrderNumber("SO-1001");

        assertThat(response).isNotNull();
        assertThat(response.getOrderNumber()).isEqualTo("SO-1001");
    }

    @Test
    @DisplayName("Should list all sales orders")
    void getAllSalesOrders_success() {
        when(salesOrderRepository.findAll()).thenReturn(List.of(salesOrder));

        List<SalesOrderResponse> responses = salesOrderService.getAllSalesOrders();

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getOrderNumber()).isEqualTo("SO-1001");
    }
}
