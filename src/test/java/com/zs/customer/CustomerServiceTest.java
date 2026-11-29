package com.zs.customer;

import org.springframework.data.domain.Sort;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.customer.dto.CustomerRequest;
import com.zs.customer.dto.CustomerResponse;
import com.zs.customer.model.Customer;
import com.zs.customer.repository.CustomerRepository;
import com.zs.customer.service.CustomerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @InjectMocks
    private CustomerService customerService;

    private Customer customer;
    private CustomerRequest customerRequest;

    @BeforeEach
    void setUp() {
        customer = Customer.builder()
                .customerCode("CUST-APEX")
                .name("Apex Pharma Ltd")
                .email("orders@apexpharma.com")
                .phone("+1-555-0199")
                .address("100 Industrial Parkway, NJ")
                .isActive(true)
                .build();
        customer.setId(1L);

        customerRequest = CustomerRequest.builder()
                .customerCode("CUST-APEX")
                .name("Apex Pharma Ltd")
                .email("orders@apexpharma.com")
                .phone("+1-555-0199")
                .address("100 Industrial Parkway, NJ")
                .build();
    }

    @Test
    @DisplayName("Should create and return customer when customerCode is unique")
    void createCustomer_success() {
        when(customerRepository.existsByCustomerCode("CUST-APEX")).thenReturn(false);
        when(customerRepository.save(any(Customer.class))).thenReturn(customer);

        CustomerResponse response = customerService.createCustomer(customerRequest);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getCustomerCode()).isEqualTo("CUST-APEX");
        assertThat(response.getName()).isEqualTo("Apex Pharma Ltd");
        verify(customerRepository).save(any(Customer.class));
    }

    @Test
    @DisplayName("Should throw DuplicateResourceException when customer code exists")
    void createCustomer_duplicateCode_throwsException() {
        when(customerRepository.existsByCustomerCode("CUST-APEX")).thenReturn(true);

        assertThatThrownBy(() -> customerService.createCustomer(customerRequest))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("CUST-APEX");
    }

    @Test
    @DisplayName("Should find customer by ID")
    void getCustomerById_success() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));

        CustomerResponse response = customerService.getCustomerById(1L);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getCustomerCode()).isEqualTo("CUST-APEX");
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when customer ID not found")
    void getCustomerById_notFound_throwsException() {
        when(customerRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.getCustomerById(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Should find customer by customer code")
    void getCustomerByCode_success() {
        when(customerRepository.findByCustomerCode("CUST-APEX")).thenReturn(Optional.of(customer));

        CustomerResponse response = customerService.getCustomerByCode("CUST-APEX");

        assertThat(response).isNotNull();
        assertThat(response.getCustomerCode()).isEqualTo("CUST-APEX");
    }

    @Test
    @DisplayName("Should return all registered customers")
    void getAllCustomers_success() {
        when(customerRepository.findAll(any(Sort.class))).thenReturn(List.of(customer));

        List<CustomerResponse> responses = customerService.getAllCustomers();

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getCustomerCode()).isEqualTo("CUST-APEX");
    }

    @Test
    @DisplayName("resolvePortalCustomer should match an existing customer by GSTIN first")
    void resolvePortalCustomer_matchesByGstin() {
        customer.setGstNumber("29ABCDE1234F1Z5");
        when(customerRepository.findByGstNumber("29ABCDE1234F1Z5")).thenReturn(Optional.of(customer));

        Customer resolved = customerService.resolvePortalCustomer(
                "Apex Pharma Ltd", "29ABCDE1234F1Z5", "orders@apexpharma.com", null, null);

        assertThat(resolved).isSameAs(customer);
        verify(customerRepository, never()).findFirstByEmailIgnoreCaseOrderByIdAsc(any());
        // Same name and no new address: nothing to refresh, nothing saved
        verify(customerRepository, never()).save(any());
    }

    @Test
    @DisplayName("resolvePortalCustomer should fall back to email and refresh company details")
    void resolvePortalCustomer_fallsBackToEmail() {
        when(customerRepository.findByGstNumber("29ABCDE1234F1Z5")).thenReturn(Optional.empty());
        when(customerRepository.findFirstByEmailIgnoreCaseOrderByIdAsc("orders@apexpharma.com"))
                .thenReturn(Optional.of(customer));

        Customer resolved = customerService.resolvePortalCustomer(
                "Apex Pharma Labs", "29ABCDE1234F1Z5", "orders@apexpharma.com", " +91-99 ", " Plot 10, SEZ ");

        assertThat(resolved).isSameAs(customer);
        assertThat(customer.getName()).isEqualTo("Apex Pharma Labs");
        assertThat(customer.getGstNumber()).isEqualTo("29ABCDE1234F1Z5");
        assertThat(customer.getAddress()).isEqualTo("Plot 10, SEZ");
        assertThat(customer.getPhone()).isEqualTo("+91-99");
        verify(customerRepository).save(customer);
    }

    @Test
    @DisplayName("resolvePortalCustomer should register a new customer coded from the GSTIN when nothing matches")
    void resolvePortalCustomer_registersNewCustomer() {
        when(customerRepository.findByGstNumber("29ABCDE1234F1Z5")).thenReturn(Optional.empty());
        when(customerRepository.findFirstByEmailIgnoreCaseOrderByIdAsc("buyer@novachem.com")).thenReturn(Optional.empty());
        when(customerRepository.save(any(Customer.class))).thenAnswer(inv -> inv.getArgument(0));

        Customer resolved = customerService.resolvePortalCustomer(
                "Nova Chem", "29ABCDE1234F1Z5", "buyer@novachem.com", "+91-98", null);

        ArgumentCaptor<Customer> captor = ArgumentCaptor.forClass(Customer.class);
        verify(customerRepository).save(captor.capture());
        Customer registered = captor.getValue();
        assertThat(resolved).isSameAs(registered);
        assertThat(registered.getCustomerCode()).startsWith("CUST-29ABCD-");
        assertThat(registered.getName()).isEqualTo("Nova Chem");
        assertThat(registered.getGstNumber()).isEqualTo("29ABCDE1234F1Z5");
        assertThat(registered.getEmail()).isEqualTo("buyer@novachem.com");
        assertThat(registered.getPhone()).isEqualTo("+91-98");
        assertThat(registered.getIsActive()).isTrue();
    }
}
