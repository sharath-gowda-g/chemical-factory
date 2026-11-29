package com.zs.system;

import com.zs.system.service.SystemResetService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SystemResetServiceTest {

    @Mock
    private EntityManager entityManager;

    @Mock
    private com.zs.product.service.ProductService productService;

    @InjectMocks
    private SystemResetService systemResetService;

    @Test
    @DisplayName("Should execute native truncate query to reset all factory data")
    void resetAllData_success() {
        Query query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.executeUpdate()).thenReturn(1);

        systemResetService.resetAllData();

        verify(entityManager, times(4)).createNativeQuery(anyString());
        verify(query, times(4)).executeUpdate();
        verify(productService).seedDefaultProductsIfEmpty();
    }
}
