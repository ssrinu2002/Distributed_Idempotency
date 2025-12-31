package com.example.idempotency.service;

import com.example.idempotency.core.IdempotencyService;
import com.example.idempotency.core.IdempotencyUtils;
import com.example.idempotency.domain.PaymentRequest;
import com.example.idempotency.domain.PaymentResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Payment service with idempotency support
 * Demonstrates handling duplicate payment requests
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {
    
    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);
    
    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;
    
    /**
     * Process payment with idempotency guarantee
     * 
     * @param idempotencyKey unique key for this payment request
     * @param request payment request details
     * @return payment response
     */
    public PaymentResponse processPayment(String idempotencyKey, PaymentRequest request) {
        log.info("Processing payment for order: {} with idempotency key: {}", 
            request.getOrderId(), idempotencyKey);
        
        // Generate request hash for validation
        String requestHash = generateRequestHash(request);
        
        // Execute with idempotency guarantee
        return idempotencyService.executeIdempotent(
            idempotencyKey,
            requestHash,
            () -> executePaymentTransaction(request),
            IDEMPOTENCY_TTL
        );
    }
    
    /**
     * Actual payment processing logic
     * This simulates a payment gateway call
     */
    private PaymentResponse executePaymentTransaction(PaymentRequest request) {
        log.info("Executing payment transaction for order: {}", request.getOrderId());
        
        // Simulate processing delay
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        
        // Simulate payment processing (90% success rate)
        boolean isSuccess = Math.random() > 0.1;
        
        if (!isSuccess) {
            return PaymentResponse.builder()
                .transactionId(UUID.randomUUID().toString())
                .orderId(request.getOrderId())
                .status(PaymentResponse.PaymentStatus.FAILED)
                .amount(request.getAmount())
                .currency(request.getCurrency())
                .processedAt(Instant.now())
                .message("Payment processing failed - insufficient funds")
                .build();
        }
        
        return PaymentResponse.builder()
            .transactionId(UUID.randomUUID().toString())
            .orderId(request.getOrderId())
            .status(PaymentResponse.PaymentStatus.SUCCESS)
            .amount(request.getAmount())
            .currency(request.getCurrency())
            .processedAt(Instant.now())
            .message("Payment processed successfully")
            .build();
    }
    
    /**
     * Process refund with idempotency
     */
    public PaymentResponse processRefund(String idempotencyKey, String transactionId, BigDecimal amount) {
        log.info("Processing refund for transaction: {} with idempotency key: {}", 
            transactionId, idempotencyKey);
        
        String requestHash = IdempotencyUtils.generateRequestHash(transactionId + amount.toString());
        
        return idempotencyService.executeIdempotent(
            idempotencyKey,
            requestHash,
            () -> executeRefundTransaction(transactionId, amount),
            IDEMPOTENCY_TTL
        );
    }
    
    private PaymentResponse executeRefundTransaction(String transactionId, BigDecimal amount) {
        log.info("Executing refund transaction: {}", transactionId);
        
        // Simulate processing delay
        try {
            Thread.sleep(300);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        
        return PaymentResponse.builder()
            .transactionId(UUID.randomUUID().toString())
            .orderId(transactionId)
            .status(PaymentResponse.PaymentStatus.SUCCESS)
            .amount(amount)
            .currency("USD")
            .processedAt(Instant.now())
            .message("Refund processed successfully")
            .build();
    }
    
    private String generateRequestHash(PaymentRequest request) {
        try {
            String requestJson = objectMapper.writeValueAsString(request);
            return IdempotencyUtils.generateRequestHash(requestJson);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize payment request", e);
            throw new RuntimeException("Request serialization failed", e);
        }
    }
}
