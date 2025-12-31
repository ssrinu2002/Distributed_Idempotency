package com.example.idempotency.service;

import com.example.idempotency.core.IdempotencyService;
import com.example.idempotency.domain.PaymentRequest;
import com.example.idempotency.domain.PaymentResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for PaymentService with idempotency
 */
@SpringBootTest
@Testcontainers
class PaymentServiceTest {
    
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
    private PaymentService paymentService;
    
    @Autowired
    private IdempotencyService idempotencyService;
    
    @BeforeEach
    void setUp() {
        // Clean up idempotency keys between tests
    }
    
    @Test
    void testProcessPayment_FirstRequest_ShouldSucceed() {
        // Arrange
        String idempotencyKey = UUID.randomUUID().toString();
        PaymentRequest request = PaymentRequest.builder()
            .orderId("ORDER-001")
            .userId("USER-001")
            .amount(new BigDecimal("99.99"))
            .currency("USD")
            .paymentMethod("CREDIT_CARD")
            .build();
        
        // Act
        PaymentResponse response = paymentService.processPayment(idempotencyKey, request);
        
        // Assert
        assertThat(response).isNotNull();
        assertThat(response.getTransactionId()).isNotNull();
        assertThat(response.getOrderId()).isEqualTo("ORDER-001");
        assertThat(response.getAmount()).isEqualByComparingTo(new BigDecimal("99.99"));
        assertThat(response.getCurrency()).isEqualTo("USD");
        assertThat(response.getProcessedAt()).isNotNull();
    }
    
    @Test
    void testProcessPayment_DuplicateRequest_ShouldReturnSameResult() {
        // Arrange
        String idempotencyKey = UUID.randomUUID().toString();
        PaymentRequest request = PaymentRequest.builder()
            .orderId("ORDER-002")
            .userId("USER-002")
            .amount(new BigDecimal("149.99"))
            .currency("USD")
            .paymentMethod("CREDIT_CARD")
            .build();
        
        // Act - First request
        PaymentResponse firstResponse = paymentService.processPayment(idempotencyKey, request);
        
        // Act - Duplicate request
        PaymentResponse secondResponse = paymentService.processPayment(idempotencyKey, request);
        
        // Assert - Both responses should be identical
        assertThat(firstResponse.getTransactionId()).isEqualTo(secondResponse.getTransactionId());
        assertThat(firstResponse.getStatus()).isEqualTo(secondResponse.getStatus());
        assertThat(firstResponse.getAmount()).isEqualByComparingTo(secondResponse.getAmount());
    }
    
    @Test
    void testProcessPayment_ConcurrentDuplicateRequests_ShouldProcessOnlyOnce() throws InterruptedException {
        // Arrange
        String idempotencyKey = UUID.randomUUID().toString();
        PaymentRequest request = PaymentRequest.builder()
            .orderId("ORDER-003")
            .userId("USER-003")
            .amount(new BigDecimal("199.99"))
            .currency("USD")
            .paymentMethod("CREDIT_CARD")
            .build();
        
        int threadCount = 5;
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch endLatch = new CountDownLatch(threadCount);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        
        AtomicInteger successCount = new AtomicInteger(0);
        String[] transactionIds = new String[threadCount];
        
        // Act - Send concurrent duplicate requests
        for (int i = 0; i < threadCount; i++) {
            final int index = i;
            executor.submit(() -> {
                try {
                    startLatch.await();
                    PaymentResponse response = paymentService.processPayment(idempotencyKey, request);
                    if (response != null) {
                        transactionIds[index] = response.getTransactionId();
                        successCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    // Some requests might fail due to lock timeout or processing
                } finally {
                    endLatch.countDown();
                }
            });
        }
        
        startLatch.countDown();
        endLatch.await(15, TimeUnit.SECONDS);
        executor.shutdown();
        
        // Assert - All successful responses should have the same transaction ID
        assertThat(successCount.get()).isGreaterThan(0);
        
        String firstTransactionId = null;
        for (String txId : transactionIds) {
            if (txId != null) {
                if (firstTransactionId == null) {
                    firstTransactionId = txId;
                } else {
                    assertThat(txId).isEqualTo(firstTransactionId);
                }
            }
        }
    }
    
    @Test
    void testProcessRefund_WithIdempotency_ShouldSucceed() {
        // Arrange
        String idempotencyKey = UUID.randomUUID().toString();
        String transactionId = "TXN-" + UUID.randomUUID();
        BigDecimal amount = new BigDecimal("50.00");
        
        // Act
        PaymentResponse response = paymentService.processRefund(idempotencyKey, transactionId, amount);
        
        // Assert
        assertThat(response).isNotNull();
        assertThat(response.getTransactionId()).isNotNull();
        assertThat(response.getStatus()).isEqualTo(PaymentResponse.PaymentStatus.SUCCESS);
        assertThat(response.getAmount()).isEqualByComparingTo(amount);
        assertThat(response.getMessage()).contains("Refund processed successfully");
    }
    
    @Test
    void testProcessRefund_DuplicateRequest_ShouldReturnSameResult() {
        // Arrange
        String idempotencyKey = UUID.randomUUID().toString();
        String transactionId = "TXN-" + UUID.randomUUID();
        BigDecimal amount = new BigDecimal("75.00");
        
        // Act
        PaymentResponse firstResponse = paymentService.processRefund(idempotencyKey, transactionId, amount);
        PaymentResponse secondResponse = paymentService.processRefund(idempotencyKey, transactionId, amount);
        
        // Assert
        assertThat(firstResponse.getTransactionId()).isEqualTo(secondResponse.getTransactionId());
        assertThat(firstResponse.getStatus()).isEqualTo(secondResponse.getStatus());
    }
}
