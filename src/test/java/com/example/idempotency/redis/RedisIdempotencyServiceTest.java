package com.example.idempotency.redis;

import com.example.idempotency.core.IdempotencyException;
import com.example.idempotency.core.IdempotencyKey;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/**
 * Integration tests for RedisIdempotencyService using Testcontainers
 */
@SpringBootTest
@Testcontainers
class RedisIdempotencyServiceTest {
    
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
    private RedisIdempotencyService idempotencyService;
    
    @Autowired
    private RedisTemplate<String, Object> redisTemplate;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    @BeforeEach
    void setUp() {
        // Clean up Redis before each test
        redisTemplate.getConnectionFactory().getConnection().flushAll();
    }
    
    @AfterEach
    void tearDown() {
        // Clean up after each test
        redisTemplate.getConnectionFactory().getConnection().flushAll();
    }
    
    @Test
    void testExecuteIdempotent_FirstRequest_ShouldExecuteOperation() {
        // Arrange
        String idempotencyKey = "test-key-1";
        String requestHash = "hash-123";
        AtomicInteger executionCount = new AtomicInteger(0);
        
        // Act
        String result = idempotencyService.executeIdempotent(
            idempotencyKey,
            requestHash,
            () -> {
                executionCount.incrementAndGet();
                return "Success";
            },
            Duration.ofMinutes(5)
        );
        
        // Assert
        assertThat(result).isEqualTo("Success");
        assertThat(executionCount.get()).isEqualTo(1);
        
        Optional<IdempotencyKey> savedKey = idempotencyService.getIdempotencyKey(idempotencyKey);
        assertThat(savedKey).isPresent();
        assertThat(savedKey.get().getStatus()).isEqualTo(IdempotencyKey.IdempotencyStatus.COMPLETED);
    }
    
    @Test
    void testExecuteIdempotent_DuplicateRequest_ShouldReturnCachedResult() {
        // Arrange
        String idempotencyKey = "test-key-2";
        String requestHash = "hash-456";
        AtomicInteger executionCount = new AtomicInteger(0);
        
        // Execute first request
        String firstResult = idempotencyService.executeIdempotent(
            idempotencyKey,
            requestHash,
            () -> {
                executionCount.incrementAndGet();
                return "First Execution";
            },
            Duration.ofMinutes(5)
        );
        
        // Act - Execute duplicate request
        String secondResult = idempotencyService.executeIdempotent(
            idempotencyKey,
            requestHash,
            () -> {
                executionCount.incrementAndGet();
                return "Second Execution";
            },
            Duration.ofMinutes(5)
        );
        
        // Assert
        assertThat(firstResult).isEqualTo("First Execution");
        assertThat(secondResult).isEqualTo("First Execution"); // Returns cached result
        assertThat(executionCount.get()).isEqualTo(1); // Operation executed only once
    }
    
    @Test
    void testExecuteIdempotent_DifferentRequestHash_ShouldThrowException() {
        // Arrange
        String idempotencyKey = "test-key-3";
        String firstHash = "hash-111";
        String secondHash = "hash-222";
        
        // Execute first request
        idempotencyService.executeIdempotent(
            idempotencyKey,
            firstHash,
            () -> "First",
            Duration.ofMinutes(5)
        );
        
        // Act & Assert - Execute with different hash
        assertThatThrownBy(() ->
            idempotencyService.executeIdempotent(
                idempotencyKey,
                secondHash,
                () -> "Second",
                Duration.ofMinutes(5)
            )
        )
        .isInstanceOf(IdempotencyException.class)
        .hasMessageContaining("Request hash mismatch");
    }
    
    @Test
    void testExecuteIdempotent_ConcurrentRequests_ShouldExecuteOnlyOnce() throws InterruptedException {
        // Arrange
        String idempotencyKey = "test-key-4";
        String requestHash = "hash-concurrent";
        AtomicInteger executionCount = new AtomicInteger(0);
        int threadCount = 10;
        
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch endLatch = new CountDownLatch(threadCount);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        
        List<Future<String>> futures = new ArrayList<>();
        
        // Act - Execute concurrent requests
        for (int i = 0; i < threadCount; i++) {
            Future<String> future = executor.submit(() -> {
                try {
                    startLatch.await(); // Wait for all threads to be ready
                    return idempotencyService.executeIdempotent(
                        idempotencyKey,
                        requestHash,
                        () -> {
                            try {
                                executionCount.incrementAndGet();
                                Thread.sleep(100); // Simulate work
                                return "Concurrent Result";
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                throw new RuntimeException(e);
                            }
                        },
                        Duration.ofMinutes(5)
                    );
                } catch (Exception e) {
                    if (e instanceof IdempotencyException &&
                        ((IdempotencyException) e).getErrorType() == 
                        IdempotencyException.IdempotencyErrorType.PROCESSING_IN_PROGRESS) {
                        return "PROCESSING";
                    }
                    throw new RuntimeException(e);
                } finally {
                    endLatch.countDown();
                }
            });
            futures.add(future);
        }
        
        startLatch.countDown(); // Start all threads
        endLatch.await(10, TimeUnit.SECONDS);
        executor.shutdown();
        
        // Assert
        int successCount = 0;
        int processingCount = 0;
        
        for (Future<String> future : futures) {
            try {
                String result = future.get();
                if ("Concurrent Result".equals(result)) {
                    successCount++;
                } else if ("PROCESSING".equals(result)) {
                    processingCount++;
                }
            } catch (Exception e) {
                // Expected for some threads
            }
        }
        
        assertThat(executionCount.get()).isEqualTo(1); // Operation executed only once
        assertThat(successCount).isGreaterThan(0); // At least one success
    }
    
    @Test
    void testExecuteIdempotent_OperationFailure_ShouldSaveFailedStatus() {
        // Arrange
        String idempotencyKey = "test-key-5";
        String requestHash = "hash-failure";
        
        // Act & Assert
        assertThatThrownBy(() ->
            idempotencyService.executeIdempotent(
                idempotencyKey,
                requestHash,
                () -> {
                    throw new RuntimeException("Operation failed");
                },
                Duration.ofMinutes(5)
            )
        )
        .isInstanceOf(RuntimeException.class)
        .hasMessage("Operation failed");
        
        // Verify failed status is saved
        Optional<IdempotencyKey> savedKey = idempotencyService.getIdempotencyKey(idempotencyKey);
        assertThat(savedKey).isPresent();
        assertThat(savedKey.get().getStatus()).isEqualTo(IdempotencyKey.IdempotencyStatus.FAILED);
        assertThat(savedKey.get().getErrorMessage()).contains("Operation failed");
    }
    
    @Test
    void testAcquireAndReleaseLock() {
        // Arrange
        String lockKey = "test-lock";
        
        // Act
        boolean acquired = idempotencyService.acquireLock(lockKey, Duration.ofSeconds(5));
        
        // Assert
        assertThat(acquired).isTrue();
        
        // Try to acquire again (should fail)
        boolean acquiredAgain = idempotencyService.acquireLock(lockKey, Duration.ofMillis(100));
        assertThat(acquiredAgain).isFalse();
        
        // Release and try again
        idempotencyService.releaseLock(lockKey);
        boolean acquiredAfterRelease = idempotencyService.acquireLock(lockKey, Duration.ofSeconds(5));
        assertThat(acquiredAfterRelease).isTrue();
        
        // Cleanup
        idempotencyService.releaseLock(lockKey);
    }
    
    @Test
    void testRemoveIdempotencyKey() {
        // Arrange
        String idempotencyKey = "test-key-6";
        String requestHash = "hash-remove";
        
        idempotencyService.executeIdempotent(
            idempotencyKey,
            requestHash,
            () -> "Result",
            Duration.ofMinutes(5)
        );
        
        // Act
        idempotencyService.removeIdempotencyKey(idempotencyKey);
        
        // Assert
        Optional<IdempotencyKey> key = idempotencyService.getIdempotencyKey(idempotencyKey);
        assertThat(key).isEmpty();
    }
    
    @Test
    void testIdempotencyKey_ExpireAfterTTL() {
        // Arrange
        String idempotencyKey = "test-key-7";
        String requestHash = "hash-expire";
        
        // Act
        idempotencyService.executeIdempotent(
            idempotencyKey,
            requestHash,
            () -> "Result",
            Duration.ofSeconds(2) // Short TTL for testing
        );
        
        // Assert - Key should exist initially
        Optional<IdempotencyKey> key = idempotencyService.getIdempotencyKey(idempotencyKey);
        assertThat(key).isPresent();
        
        // Wait for expiration
        await()
            .atMost(Duration.ofSeconds(5))
            .untilAsserted(() -> {
                Optional<IdempotencyKey> expiredKey = 
                    idempotencyService.getIdempotencyKey(idempotencyKey);
                assertThat(expiredKey).isEmpty();
            });
    }
}
