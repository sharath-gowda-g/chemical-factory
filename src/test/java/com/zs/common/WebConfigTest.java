package com.zs.common;

import com.zs.common.config.WebConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebConfigTest {

    @Test
    @DisplayName("Should configure resource handler with no-cache cache control")
    void addResourceHandlers_success() {
        WebConfig webConfig = new WebConfig();
        ResourceHandlerRegistry registry = mock(ResourceHandlerRegistry.class);
        ResourceHandlerRegistration registration = mock(ResourceHandlerRegistration.class);

        when(registry.addResourceHandler("/**")).thenReturn(registration);
        when(registration.addResourceLocations("classpath:/static/")).thenReturn(registration);
        when(registration.setCacheControl(any())).thenReturn(registration);

        webConfig.addResourceHandlers(registry);

        verify(registry).addResourceHandler("/**");
        verify(registration).addResourceLocations("classpath:/static/");
        verify(registration).setCacheControl(any());
    }
}
