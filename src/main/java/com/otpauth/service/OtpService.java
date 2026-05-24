package com.otpauth.service;

import com.otpauth.config.RedisConfig.OtpProperties;
import com.otpauth.exception.InvalidOtpException;
import com.otpauth.exception.OtpAttemptsExceededException;
import com.otpauth.exception.OtpExpiredException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class OtpService {

    private static final String OTP_KEY_PREFIX = "otp:";
    private static final String ATTEMPTS_KEY_PREFIX = "otp:attempts:";

    private final RedisTemplate<String, String> redisTemplate;
    private final OtpProperties otpProperties;
    private final SecureRandom secureRandom = new SecureRandom();

    public String generateAndStoreOtp(String purpose, String identifier) {
        String otp = generateOtp();
        String otpKey = buildOtpKey(purpose, identifier);
        String attemptsKey = buildAttemptsKey(purpose, identifier);

        Duration ttl = Duration.ofMinutes(otpProperties.ttlMinutes());
        redisTemplate.opsForValue().set(otpKey, otp, ttl);
        redisTemplate.opsForValue().set(attemptsKey, "0", ttl);

        log.info("OTP generated for {}:{} (TTL: {} minutes)", purpose, identifier, otpProperties.ttlMinutes());
        log.debug("DEV ONLY - OTP for {}:{} is {}", purpose, identifier, otp);

        return otp;
    }

    public void verifyOtp(String purpose, String identifier, String submittedOtp) {
        String otpKey = buildOtpKey(purpose, identifier);
        String attemptsKey = buildAttemptsKey(purpose, identifier);

        String storedOtp = redisTemplate.opsForValue().get(otpKey);
        if (storedOtp == null) {
            throw new OtpExpiredException("OTP has expired or was not requested. Please request a new OTP.");
        }

        int attempts = getAttemptCount(attemptsKey);
        if (attempts >= otpProperties.maxAttempts()) {
            deleteOtpKeys(purpose, identifier);
            throw new OtpAttemptsExceededException("Maximum OTP verification attempts exceeded. Please request a new OTP.");
        }

        if (!storedOtp.equals(submittedOtp)) {
            redisTemplate.opsForValue().increment(attemptsKey);
            int remaining = otpProperties.maxAttempts() - attempts - 1;
            throw new InvalidOtpException("Invalid OTP. Attempts remaining: " + remaining);
        }

        deleteOtpKeys(purpose, identifier);
        log.info("OTP verified successfully for {}:{}", purpose, identifier);
    }

    public int getTtlMinutes() {
        return otpProperties.ttlMinutes();
    }

    public LocalDateTime getExpiryTime() {
        return LocalDateTime.now().plusMinutes(otpProperties.ttlMinutes());
    }

    private String generateOtp() {
        int bound = (int) Math.pow(10, otpProperties.length());
        int otp = secureRandom.nextInt(bound);
        return String.format("%0" + otpProperties.length() + "d", otp);
    }

    private int getAttemptCount(String attemptsKey) {
        String value = redisTemplate.opsForValue().get(attemptsKey);
        return value == null ? 0 : Integer.parseInt(value);
    }

    private void deleteOtpKeys(String purpose, String identifier) {
        redisTemplate.delete(buildOtpKey(purpose, identifier));
        redisTemplate.delete(buildAttemptsKey(purpose, identifier));
    }

    private String buildOtpKey(String purpose, String identifier) {
        return OTP_KEY_PREFIX + purpose + ":" + identifier.toLowerCase();
    }

    private String buildAttemptsKey(String purpose, String identifier) {
        return ATTEMPTS_KEY_PREFIX + purpose + ":" + identifier.toLowerCase();
    }
}
