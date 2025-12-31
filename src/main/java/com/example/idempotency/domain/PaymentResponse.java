package com.example.idempotency.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Payment response model
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentResponse implements Serializable {
    private static final long serialVersionUID = 1L;
    
    private String transactionId;
    private String orderId;
    private PaymentStatus status;
    private BigDecimal amount;
    private String currency;
    private Instant processedAt;
    private String message;
    
    public enum PaymentStatus {
        SUCCESS,
        FAILED,
        PENDING
    }
}
