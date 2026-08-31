package com.zs.system;

import com.zs.common.response.ApiResponse;
import com.zs.system.controller.SystemResetController;
import com.zs.system.service.SystemResetService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SystemResetControllerTest {

    @Mock
    private SystemResetService systemResetService;

    @InjectMocks
    private SystemResetController systemResetController;

    @Test
    @DisplayName("Should return HTTP 200 with success status when resetting system data")
    void resetAllData_returns200() {
        doNothing().when(systemResetService).resetAllData();

        ResponseEntity<ApiResponse<Map<String, String>>> response = systemResetController.resetAllData();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isTrue();
        assertThat(response.getBody().getData().get("status")).isEqualTo("CLEARED");
        verify(systemResetService).resetAllData();
    }
}
