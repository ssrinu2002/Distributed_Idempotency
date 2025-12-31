package com.example.idempotency.controller;

import com.example.idempotency.core.IdempotencyException;
import com.example.idempotency.domain.OrderRequest;
import com.example.idempotency.domain.OrderResponse;
import com.example.idempotency.service.OrderService;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * REST controller for order operations with idempotency support
 */
@Slf4j
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {
    
    private final OrderService orderService;
    
    /**
     * Create order with idempotency key in header
     */
    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(
            @RequestHeader("Idempotency-Key") @NotBlank String idempotencyKey,
            @RequestBody OrderRequest request) {
        
        log.info("Received order request with idempotency key: {}", idempotencyKey);
        
        try {
            OrderResponse response = orderService.createOrder(idempotencyKey, request);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
            
        } catch (IdempotencyException e) {
            return handleIdempotencyException(e);
        }
    }
    
    /**
     * Cancel order with idempotency key
     */
    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<OrderResponse> cancelOrder(
            @RequestHeader("Idempotency-Key") @NotBlank String idempotencyKey,
            @PathVariable String orderId) {
        
        log.info("Received cancel order request for: {} with idempotency key: {}", 
            orderId, idempotencyKey);
        
        try {
            OrderResponse response = orderService.cancelOrder(idempotencyKey, orderId);
            return ResponseEntity.ok(response);
            
        } catch (IdempotencyException e) {
            return handleIdempotencyException(e);
        }
    }
    
    private ResponseEntity<OrderResponse> handleIdempotencyException(IdempotencyException e) {
        log.error("Idempotency error: {}", e.getMessage());
        
        return switch (e.getErrorType()) {
            case REQUEST_MISMATCH -> ResponseEntity.status(HttpStatus.CONFLICT)
                .body(OrderResponse.builder()
                    .status(OrderResponse.OrderStatus.CANCELLED)
                    .message(e.getMessage())
                    .build());
                    
            case PROCESSING_IN_PROGRESS -> ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(OrderResponse.builder()
                    .status(OrderResponse.OrderStatus.PROCESSING)
                    .message(e.getMessage())
                    .build());
                    
            default -> ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(OrderResponse.builder()
                    .status(OrderResponse.OrderStatus.CANCELLED)
                    .message(e.getMessage())
                    .build());
        };
    }
    
    @ExceptionHandler(Exception.class)
    public ResponseEntity<OrderResponse> handleException(Exception e) {
        log.error("Unexpected error processing order", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(OrderResponse.builder()
                .status(OrderResponse.OrderStatus.CANCELLED)
                .message("Internal server error: " + e.getMessage())
                .build());
    }
}
