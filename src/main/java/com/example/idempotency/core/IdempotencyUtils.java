package com.example.idempotency.core;

import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Utility class for idempotency operations
 */
@Slf4j
public class IdempotencyUtils {
    
    private static final char[] HEX_ARRAY = "0123456789abcdef".toCharArray();
    
    /**
     * Generate SHA-256 hash of the request body
     * 
     * @param requestBody the request body as string
     * @return hex string of the hash
     */
    public static String generateRequestHash(String requestBody) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(requestBody.getBytes(StandardCharsets.UTF_8));
            return bytesToHex(hash);
        } catch (NoSuchAlgorithmException e) {
            log.error("Failed to generate hash", e);
            throw new RuntimeException("Hash generation failed", e);
        }
    }
    
    /**
     * Convert byte array to hex string
     */
    private static String bytesToHex(byte[] bytes) {
        char[] hexChars = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            hexChars[i * 2] = HEX_ARRAY[v >>> 4];
            hexChars[i * 2 + 1] = HEX_ARRAY[v & 0x0F];
        }
        return new String(hexChars);
    }
    
    /**
     * Validate idempotency key format
     */
    public static boolean isValidIdempotencyKey(String key) {
        return key != null && !key.trim().isEmpty() && key.length() <= 255;
    }
}
