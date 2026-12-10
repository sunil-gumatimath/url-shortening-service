package com.example.urlshortener.service;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/**
 * Generates random alphanumeric short codes.
 */
@Component
public class ShortCodeGenerator {

    private static final char[] ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".toCharArray();
    // 248 = 62 * 4, largest multiple of 62 that fits in a byte: rejecting >= 248 keeps the distribution uniform.
    private static final int ACCEPT_LIMIT = 248;
    private final SecureRandom random = new SecureRandom();

    public String generate(int length) {
        char[] code = new char[length];
        byte[] bytes = new byte[length];
        int filled = 0;
        while (filled < length) {
            random.nextBytes(bytes);
            for (byte b : bytes) {
                int v = b & 0xFF;
                if (v < ACCEPT_LIMIT && filled < length) {
                    code[filled++] = ALPHABET[v % ALPHABET.length];
                }
            }
        }
        return new String(code);
    }
}
