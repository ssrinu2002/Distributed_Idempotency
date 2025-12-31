package com.example.idempotency.service;

import com.example.idempotency.core.IdempotencyService;
import com.example.idempotency.core.IdempotencyUtils;
import com.example.idempotency.domain.OrderRequest;
import com.example.idempotency.domain.OrderResponse;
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
 * Order service with idempotency support
 * Demonstrates handling duplicate order requests
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {
    
    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);
    
    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;
    
    /**
     * Create order with idempotency guarantee
     * 
     * @param idempotencyKey unique key for this order request
     * @param request order request details
     * @return order response
     */
    public OrderResponse createOrder(String idempotencyKey, OrderRequest request) {
        log.info("Creating order for user: {} with idempotency key: {}", 
            request.getUserId(), idempotencyKey);
        
        // Generate request hash for validation
        String requestHash = generateRequestHash(request);
        
        // Execute with idempotency guarantee
        return idempotencyService.executeIdempotent(
            idempotencyKey,
            requestHash,
            () -> executeOrderCreation(request),
            IDEMPOTENCY_TTL
        );
    }
    
    /**
     * Actual order creation logic
     */
    private OrderResponse executeOrderCreation(OrderRequest request) {
        log.info("Executing order creation for user: {}", request.getUserId());
        
        // Simulate processing delay
        try {
            Thread.sleep(400);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        
        // Calculate total amount
        BigDecimal totalAmount = request.getItems().stream()
            .map(item -> item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        
        // Simulate inventory check (95% success rate)
        boolean hasInventory = Math.random() > 0.05;
        
        if (!hasInventory) {
            return OrderResponse.builder()
                .orderId(UUID.randomUUID().toString())
                .userId(request.getUserId())
                .status(OrderResponse.OrderStatus.CANCELLED)
                .totalAmount(totalAmount)
                .createdAt(Instant.now())
                .message("Order cancelled - insufficient inventory")
                .build();
        }
        
        return OrderResponse.builder()
            .orderId(UUID.randomUUID().toString())
            .userId(request.getUserId())
            .status(OrderResponse.OrderStatus.CREATED)
            .totalAmount(totalAmount)
            .createdAt(Instant.now())
            .message("Order created successfully")
            .build();
    }
    
    /**
     * Cancel order with idempotency
     */
    public OrderResponse cancelOrder(String idempotencyKey, String orderId) {
        log.info("Cancelling order: {} with idempotency key: {}", orderId, idempotencyKey);
        
        String requestHash = IdempotencyUtils.generateRequestHash(orderId);
        
        return idempotencyService.executeIdempotent(
            idempotencyKey,
            requestHash,
            () -> executeOrderCancellation(orderId),
            IDEMPOTENCY_TTL
        );
    }
    
    private OrderResponse executeOrderCancellation(String orderId) {
        log.info("Executing order cancellation: {}", orderId);
        
        // Simulate processing delay
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        
        return OrderResponse.builder()
            .orderId(orderId)
            .status(OrderResponse.OrderStatus.CANCELLED)
            .createdAt(Instant.now())
            .message("Order cancelled successfully")
            .build();
    }
    
    private String generateRequestHash(OrderRequest request) {
        try {
            String requestJson = objectMapper.writeValueAsString(request);
            return IdempotencyUtils.generateRequestHash(requestJson);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize order request", e);
            throw new RuntimeException("Request serialization failed", e);
        }
    }
}
