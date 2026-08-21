package com.zs.common.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Standard API response wrapper for consistent REST response envelopes.
 *
 * @param <T> The response payload data type.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApiResponse<T> {

    private boolean success;
    private String message;
    private T data;
    @Builder.Default
    private LocalDateTime timestamp = LocalDateTime.now();

    /**
     * Creates a successful response with custom message and data.
     *
     * @param data    Response body payload.
     * @param message Informational message.
     * @return Formatted ApiResponse instance.
     */
    public static <T> ApiResponse<T> ok(T data, String message) {
        return ApiResponse.<T>builder()
                .success(true)
                .message(message)
                .data(data)
                .timestamp(LocalDateTime.now())
                .build();
    }

    /**
     * Creates a standard successful response with default message.
     *
     * @param data Response body payload.
     * @return Formatted ApiResponse instance.
     */
    public static <T> ApiResponse<T> ok(T data) {
        return ok(data, "Operation successful");
    }

    /**
     * Creates an HTTP 201 Created response envelope.
     *
     * @param data    Newly created resource data.
     * @param message Creation confirmation message.
     * @return Formatted ApiResponse instance.
     */
    public static <T> ApiResponse<T> created(T data, String message) {
        return ApiResponse.<T>builder()
                .success(true)
                .message(message)
                .data(data)
                .timestamp(LocalDateTime.now())
                .build();
    }

    /**
     * Alias method for success response with message and data.
     *
     * @param message Response description.
     * @param data    Payload data.
     * @return Formatted ApiResponse instance.
     */
    public static <T> ApiResponse<T> success(String message, T data) {
        return ApiResponse.<T>builder()
                .success(true)
                .message(message)
                .data(data)
                .timestamp(LocalDateTime.now())
                .build();
    }

    /**
     * Alias method for success response with default message.
     *
     * @param data Payload data.
     * @return Formatted ApiResponse instance.
     */
    public static <T> ApiResponse<T> success(T data) {
        return success("Operation successful", data);
    }
}
