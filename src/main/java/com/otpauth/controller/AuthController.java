package com.otpauth.controller;

import com.otpauth.dto.AuthResponse;
import com.otpauth.dto.LoginRequest;
import com.otpauth.dto.OtpResponse;
import com.otpauth.dto.OtpVerifyRequest;
import com.otpauth.dto.RegisterRequest;
import com.otpauth.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "service", "redis-otp-auth-system"
        ));
    }

    @PostMapping("/register/request-otp")
    public ResponseEntity<OtpResponse> requestRegistrationOtp(@Valid @RequestBody RegisterRequest request) {
        OtpResponse response = authService.requestRegistrationOtp(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/register/verify-otp")
    public ResponseEntity<AuthResponse> verifyRegistrationOtp(@Valid @RequestBody OtpVerifyRequest request) {
        AuthResponse response = authService.verifyRegistrationOtp(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/login/request-otp")
    public ResponseEntity<OtpResponse> requestLoginOtp(@Valid @RequestBody LoginRequest request) {
        OtpResponse response = authService.requestLoginOtp(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/login/verify-otp")
    public ResponseEntity<AuthResponse> verifyLoginOtp(@Valid @RequestBody OtpVerifyRequest request) {
        AuthResponse response = authService.verifyLoginOtp(request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/session/validate")
    public ResponseEntity<AuthResponse> validateSession(
            @RequestHeader("Authorization") String authorization) {
        String token = authorization.startsWith("Bearer ") ? authorization.substring(7) : authorization;
        AuthResponse response = authService.validateSession(token);
        return ResponseEntity.ok(response);
    }
}
