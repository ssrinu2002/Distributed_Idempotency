package com.example.idempotency.core;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for IdempotencyUtils
 */
class IdempotencyUtilsTest {
    
    @Test
    void testGenerateRequestHash_SameInput_ShouldProduceSameHash() {
        // Arrange
        String input = "test-request-body";
        
        // Act
        String hash1 = IdempotencyUtils.generateRequestHash(input);
        String hash2 = IdempotencyUtils.generateRequestHash(input);
        
        // Assert
        assertThat(hash1).isEqualTo(hash2);
    }
    
    @Test
    void testGenerateRequestHash_DifferentInput_ShouldProduceDifferentHash() {
        // Arrange
        String input1 = "test-request-body-1";
        String input2 = "test-request-body-2";
        
        // Act
        String hash1 = IdempotencyUtils.generateRequestHash(input1);
        String hash2 = IdempotencyUtils.generateRequestHash(input2);
        
        // Assert
        assertThat(hash1).isNotEqualTo(hash2);
    }
    
    @Test
    void testGenerateRequestHash_ShouldProduceValidHexString() {
        // Arrange
        String input = "test-request-body";
        
        // Act
        String hash = IdempotencyUtils.generateRequestHash(input);
        
        // Assert
        assertThat(hash).matches("^[a-f0-9]{64}$"); // SHA-256 produces 64 hex characters
    }
    
    @Test
    void testIsValidIdempotencyKey_ValidKey_ShouldReturnTrue() {
        // Arrange
        String validKey = "550e8400-e29b-41d4-a716-446655440000";
        
        // Act
        boolean result = IdempotencyUtils.isValidIdempotencyKey(validKey);
        
        // Assert
        assertThat(result).isTrue();
    }
    
    @Test
    void testIsValidIdempotencyKey_NullKey_ShouldReturnFalse() {
        // Act
        boolean result = IdempotencyUtils.isValidIdempotencyKey(null);
        
        // Assert
        assertThat(result).isFalse();
    }
    
    @Test
    void testIsValidIdempotencyKey_EmptyKey_ShouldReturnFalse() {
        // Act
        boolean result = IdempotencyUtils.isValidIdempotencyKey("");
        
        // Assert
        assertThat(result).isFalse();
    }
    
    @Test
    void testIsValidIdempotencyKey_WhitespaceKey_ShouldReturnFalse() {
        // Act
        boolean result = IdempotencyUtils.isValidIdempotencyKey("   ");
        
        // Assert
        assertThat(result).isFalse();
    }
    
    @Test
    void testIsValidIdempotencyKey_TooLongKey_ShouldReturnFalse() {
        // Arrange
        String longKey = "a".repeat(256);
        
        // Act
        boolean result = IdempotencyUtils.isValidIdempotencyKey(longKey);
        
        // Assert
        assertThat(result).isFalse();
    }
}
