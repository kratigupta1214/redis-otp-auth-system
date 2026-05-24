package com.otpauth.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.otpauth.dto.AuthResponse;
import com.otpauth.dto.LoginRequest;
import com.otpauth.dto.OtpResponse;
import com.otpauth.dto.OtpVerifyRequest;
import com.otpauth.dto.RegisterRequest;
import com.otpauth.entity.User;
import com.otpauth.exception.ResourceNotFoundException;
import com.otpauth.exception.UserAlreadyExistsException;
import com.otpauth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private static final String REGISTER_PURPOSE = "register";
    private static final String LOGIN_PURPOSE = "login";
    private static final String PENDING_REGISTER_PREFIX = "pending:register:";
    private static final String SESSION_PREFIX = "session:";

    private final UserRepository userRepository;
    private final OtpService otpService;
    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;

    public OtpResponse requestRegistrationOtp(RegisterRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new UserAlreadyExistsException("User with email already exists: " + request.getEmail());
        }
        if (userRepository.existsByPhone(request.getPhone())) {
            throw new UserAlreadyExistsException("User with phone already exists: " + request.getPhone());
        }

        storePendingRegistration(request);
        otpService.generateAndStoreOtp(REGISTER_PURPOSE, request.getEmail());

        return buildOtpResponse("Registration OTP sent successfully", request.getEmail());
    }

    @Transactional
    public AuthResponse verifyRegistrationOtp(OtpVerifyRequest request) {
        otpService.verifyOtp(REGISTER_PURPOSE, request.getEmail(), request.getOtp());

        RegisterRequest pendingRegistration = getPendingRegistration(request.getEmail());
        if (pendingRegistration == null) {
            throw new ResourceNotFoundException("Registration session expired. Please register again.");
        }

        User user = User.builder()
                .name(pendingRegistration.getName())
                .email(pendingRegistration.getEmail())
                .phone(pendingRegistration.getPhone())
                .verified(true)
                .build();

        User savedUser = userRepository.save(user);
        redisTemplate.delete(PENDING_REGISTER_PREFIX + request.getEmail().toLowerCase());

        String token = createSession(savedUser.getId());
        log.info("User registered successfully: {}", savedUser.getEmail());

        return buildAuthResponse("Registration successful", savedUser, token);
    }

    public OtpResponse requestLoginOtp(LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + request.getEmail()));

        if (!user.isVerified()) {
            throw new ResourceNotFoundException("User account is not verified: " + request.getEmail());
        }

        otpService.generateAndStoreOtp(LOGIN_PURPOSE, request.getEmail());
        return buildOtpResponse("Login OTP sent successfully", request.getEmail());
    }

    public AuthResponse verifyLoginOtp(OtpVerifyRequest request) {
        otpService.verifyOtp(LOGIN_PURPOSE, request.getEmail(), request.getOtp());

        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + request.getEmail()));

        String token = createSession(user.getId());
        log.info("User logged in successfully: {}", user.getEmail());

        return buildAuthResponse("Login successful", user, token);
    }

    public AuthResponse validateSession(String token) {
        String userId = redisTemplate.opsForValue().get(SESSION_PREFIX + token);
        if (userId == null) {
            throw new ResourceNotFoundException("Invalid or expired session token");
        }

        User user = userRepository.findById(Long.parseLong(userId))
                .orElseThrow(() -> new ResourceNotFoundException("User not found for session"));

        return buildAuthResponse("Session is valid", user, token);
    }

    private void storePendingRegistration(RegisterRequest request) {
        try {
            String key = PENDING_REGISTER_PREFIX + request.getEmail().toLowerCase();
            String json = objectMapper.writeValueAsString(request);
            Duration ttl = Duration.ofMinutes(otpService.getTtlMinutes());
            redisTemplate.opsForValue().set(key, json, ttl);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to store pending registration", e);
        }
    }

    private RegisterRequest getPendingRegistration(String email) {
        String key = PENDING_REGISTER_PREFIX + email.toLowerCase();
        String json = redisTemplate.opsForValue().get(key);
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, RegisterRequest.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to read pending registration", e);
        }
    }

    private String createSession(Long userId) {
        String token = UUID.randomUUID().toString();
        redisTemplate.opsForValue().set(SESSION_PREFIX + token, userId.toString(), 24, TimeUnit.HOURS);
        return token;
    }

    private OtpResponse buildOtpResponse(String message, String email) {
        return OtpResponse.builder()
                .message(message)
                .email(email)
                .ttlMinutes(otpService.getTtlMinutes())
                .expiresAt(otpService.getExpiryTime())
                .build();
    }

    private AuthResponse buildAuthResponse(String message, User user, String token) {
        return AuthResponse.builder()
                .message(message)
                .token(token)
                .userId(user.getId())
                .name(user.getName())
                .email(user.getEmail())
                .phone(user.getPhone())
                .timestamp(LocalDateTime.now())
                .build();
    }
}
