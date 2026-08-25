package com.zs.common.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.Map;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ErrorResponse {

    private boolean success;
    private String message;
    private int status;
    private String error;
    private String path;
    private Map<String, String> validationErrors;
    //name     → "Name is required"
    //price    → "Price must be greater than zero"
    //quantity → "Quantity is required"
    @Builder.Default
    private LocalDateTime timestamp = LocalDateTime.now();
}
