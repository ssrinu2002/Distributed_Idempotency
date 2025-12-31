package com.example.idempotency.controller;

import com.example.idempotency.core.IdempotencyException;
import com.example.idempotency.domain.PaymentRequest;
import com.example.idempotency.domain.PaymentResponse;
import com.example.idempotency.service.PaymentService;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

/**
 * REST controller for payment operations with idempotency support
 */
@Slf4j
@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {
    
    private final PaymentService paymentService;
    
    /**
     * Process payment with idempotency key in header
     */
    @PostMapping
    public ResponseEntity<PaymentResponse> processPayment(
            @RequestHeader("Idempotency-Key") @NotBlank String idempotencyKey,
            @RequestBody PaymentRequest request) {
        
        log.info("Received payment request with idempotency key: {}", idempotencyKey);
        
        try {
            PaymentResponse response = paymentService.processPayment(idempotencyKey, request);
            return ResponseEntity.ok(response);
            
        } catch (IdempotencyException e) {
            return handleIdempotencyException(e);
        }
    }
    
    /**
     * Process refund with idempotency key
     */
    @PostMapping("/{transactionId}/refund")
    public ResponseEntity<PaymentResponse> processRefund(
            @RequestHeader("Idempotency-Key") @NotBlank String idempotencyKey,
            @PathVariable String transactionId,
            @RequestParam BigDecimal amount) {
        
        log.info("Received refund request for transaction: {} with idempotency key: {}", 
            transactionId, idempotencyKey);
        
        try {
            PaymentResponse response = paymentService.processRefund(idempotencyKey, transactionId, amount);
            return ResponseEntity.ok(response);
            
        } catch (IdempotencyException e) {
            return handleIdempotencyException(e);
        }
    }
    
    private ResponseEntity<PaymentResponse> handleIdempotencyException(IdempotencyException e) {
        log.error("Idempotency error: {}", e.getMessage());
        
        return switch (e.getErrorType()) {
            case REQUEST_MISMATCH -> ResponseEntity.status(HttpStatus.CONFLICT)
                .body(PaymentResponse.builder()
                    .status(PaymentResponse.PaymentStatus.FAILED)
                    .message(e.getMessage())
                    .build());
                    
            case PROCESSING_IN_PROGRESS -> ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(PaymentResponse.builder()
                    .status(PaymentResponse.PaymentStatus.PENDING)
                    .message(e.getMessage())
                    .build());
                    
            default -> ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(PaymentResponse.builder()
                    .status(PaymentResponse.PaymentStatus.FAILED)
                    .message(e.getMessage())
                    .build());
        };
    }
    
    @ExceptionHandler(Exception.class)
    public ResponseEntity<PaymentResponse> handleException(Exception e) {
        log.error("Unexpected error processing payment", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(PaymentResponse.builder()
                .status(PaymentResponse.PaymentStatus.FAILED)
                .message("Internal server error: " + e.getMessage())
                .build());
    }
}
