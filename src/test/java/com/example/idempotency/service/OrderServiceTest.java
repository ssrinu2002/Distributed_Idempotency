package com.example.idempotency.service;

import com.example.idempotency.core.IdempotencyService;
import com.example.idempotency.domain.OrderRequest;
import com.example.idempotency.domain.OrderResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for OrderService with idempotency
 */
@SpringBootTest
@Testcontainers
class OrderServiceTest {
    
    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
        .withExposedPorts(6379)
        .withReuse(true);
    
    @DynamicPropertySource
    static void registerRedisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", redis::getFirstMappedPort);
    }
    
    @Autowired
    private OrderService orderService;
    
    @Autowired
    private IdempotencyService idempotencyService;
    
    @Test
    void testCreateOrder_FirstRequest_ShouldSucceed() {
        // Arrange
        String idempotencyKey = UUID.randomUUID().toString();
        OrderRequest request = OrderRequest.builder()
            .userId("USER-001")
            .shippingAddress("123 Main St, City, State 12345")
            .items(List.of(
                OrderRequest.OrderItem.builder()
                    .productId("PROD-001")
                    .productName("Widget")
                    .quantity(2)
                    .unitPrice(new BigDecimal("25.00"))
                    .build(),
                OrderRequest.OrderItem.builder()
                    .productId("PROD-002")
                    .productName("Gadget")
                    .quantity(1)
                    .unitPrice(new BigDecimal("50.00"))
                    .build()
            ))
            .build();
        
        // Act
        OrderResponse response = orderService.createOrder(idempotencyKey, request);
        
        // Assert
        assertThat(response).isNotNull();
        assertThat(response.getOrderId()).isNotNull();
        assertThat(response.getUserId()).isEqualTo("USER-001");
        assertThat(response.getTotalAmount()).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(response.getCreatedAt()).isNotNull();
    }
    
    @Test
    void testCreateOrder_DuplicateRequest_ShouldReturnSameResult() {
        // Arrange
        String idempotencyKey = UUID.randomUUID().toString();
        OrderRequest request = OrderRequest.builder()
            .userId("USER-002")
            .shippingAddress("456 Oak Ave, City, State 67890")
            .items(List.of(
                OrderRequest.OrderItem.builder()
                    .productId("PROD-003")
                    .productName("Book")
                    .quantity(3)
                    .unitPrice(new BigDecimal("15.00"))
                    .build()
            ))
            .build();
        
        // Act
        OrderResponse firstResponse = orderService.createOrder(idempotencyKey, request);
        OrderResponse secondResponse = orderService.createOrder(idempotencyKey, request);
        
        // Assert
        assertThat(firstResponse.getOrderId()).isEqualTo(secondResponse.getOrderId());
        assertThat(firstResponse.getStatus()).isEqualTo(secondResponse.getStatus());
        assertThat(firstResponse.getTotalAmount()).isEqualByComparingTo(secondResponse.getTotalAmount());
    }
    
    @Test
    void testCancelOrder_WithIdempotency_ShouldSucceed() {
        // Arrange
        String idempotencyKey = UUID.randomUUID().toString();
        String orderId = "ORDER-" + UUID.randomUUID();
        
        // Act
        OrderResponse response = orderService.cancelOrder(idempotencyKey, orderId);
        
        // Assert
        assertThat(response).isNotNull();
        assertThat(response.getOrderId()).isEqualTo(orderId);
        assertThat(response.getStatus()).isEqualTo(OrderResponse.OrderStatus.CANCELLED);
        assertThat(response.getMessage()).contains("cancelled successfully");
    }
    
    @Test
    void testCancelOrder_DuplicateRequest_ShouldReturnSameResult() {
        // Arrange
        String idempotencyKey = UUID.randomUUID().toString();
        String orderId = "ORDER-" + UUID.randomUUID();
        
        // Act
        OrderResponse firstResponse = orderService.cancelOrder(idempotencyKey, orderId);
        OrderResponse secondResponse = orderService.cancelOrder(idempotencyKey, orderId);
        
        // Assert
        assertThat(firstResponse.getOrderId()).isEqualTo(secondResponse.getOrderId());
        assertThat(firstResponse.getStatus()).isEqualTo(secondResponse.getStatus());
    }
}
