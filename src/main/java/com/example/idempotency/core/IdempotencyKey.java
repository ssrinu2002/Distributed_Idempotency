package com.example.idempotency.core;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Instant;

/**
 * Represents an idempotency key with metadata
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IdempotencyKey implements Serializable {
    private static final long serialVersionUID = 1L;
    
    private String key;
    private String requestHash;
    private String responseData;
    private IdempotencyStatus status;
    private Instant createdAt;
    private Instant expiresAt;
    private String errorMessage;
    
    public enum IdempotencyStatus {
        PROCESSING,
        COMPLETED,
        FAILED
    }
}
