package com.socialmedia.auth.controller;

import com.socialmedia.auth.dto.OtpRequest;
import com.socialmedia.auth.dto.OtpVerifyRequest;
import com.socialmedia.auth.entity.OtpVerification.Purpose;
import com.socialmedia.auth.service.OtpService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/")
@Tag(name = "OTP Verification", description = "OTP generation, verification and resend endpoints")
public class OtpController {
    
    private static final int MAX_OTP_EMAILS_PER_ADDRESS_PER_HOUR = 5;

    private final OtpService otpService;
    private final com.socialmedia.auth.security.IpRateLimiter rateLimiter;

    public OtpController(OtpService otpService, com.socialmedia.auth.security.IpRateLimiter rateLimiter) {
        this.otpService = otpService;
        this.rateLimiter = rateLimiter;
    }

    /** Stops OTP-email flooding: a cap per address and a cap per client IP. Returns a 429 body when over the limit, else null. */
    private ResponseEntity<?> otpThrottle(String email, jakarta.servlet.http.HttpServletRequest http) {
        String ip = http.getHeader("X-Forwarded-For");
        ip = (ip == null || ip.isBlank()) ? http.getRemoteAddr() : ip.split(",")[0].trim();
        String addr = email == null ? "" : email.trim().toLowerCase();
        if (!rateLimiter.allow("otp-email:" + addr, MAX_OTP_EMAILS_PER_ADDRESS_PER_HOUR) || !rateLimiter.allow("otp-ip:" + ip)) {
            Map<String, Object> error = new HashMap<>();
            error.put("success", false);
            error.put("message", "Too many code requests. Please try again later.");
            return ResponseEntity.status(429).body(error);
        }
        return null;
    }
    
    @Operation(summary = "Send OTP to email", description = "Generate and send a 4-digit OTP to the provided email address")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "OTP sent successfully"),
        @ApiResponse(responseCode = "400", description = "Invalid email address")
    })
    @PostMapping("/send-otp")
    public ResponseEntity<?> sendOtp(@Valid @RequestBody OtpRequest request, jakarta.servlet.http.HttpServletRequest http) {
        ResponseEntity<?> throttled = otpThrottle(request.getEmail(), http);
        if (throttled != null) return throttled;
        try {
            System.out.println("[OTP] Received send-otp request for email: " + request.getEmail());
            otpService.sendOtp(request.getEmail(), Purpose.EMAIL_VERIFICATION);
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("message", "OTP sent successfully to your email");
            System.out.println("[OTP] Successfully processed OTP request for: " + request.getEmail());
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            System.err.println("[OTP] Error sending OTP: " + e.getMessage());
            e.printStackTrace();
            Map<String, Object> error = new HashMap<>();
            error.put("success", false);
            error.put("message", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }
    
    @Operation(summary = "Verify OTP code", description = "Verify the 4-digit OTP code sent to the email")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "OTP verified successfully"),
        @ApiResponse(responseCode = "400", description = "Invalid or expired OTP")
    })
    @PostMapping("/verify-otp")
    public ResponseEntity<?> verifyOtp(@Valid @RequestBody OtpVerifyRequest request) {
        try {
            boolean isValid = otpService.verifyOtp(request.getEmail(), request.getOtp(), Purpose.EMAIL_VERIFICATION);
            
            Map<String, Object> response = new HashMap<>();
            if (isValid) {
                response.put("success", true);
                response.put("message", "OTP verified successfully");
                return ResponseEntity.ok(response);
            } else {
                response.put("success", false);
                response.put("message", "Invalid or expired OTP");
                return ResponseEntity.badRequest().body(response);
            }
        } catch (Exception e) {
            Map<String, Object> error = new HashMap<>();
            error.put("success", false);
            error.put("message", e.getMessage());
            return ResponseEntity.badRequest().body(error);
        }
    }
    
    @Operation(summary = "Resend OTP to email", description = "Resend OTP code to the email (max 5 attempts)")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "OTP resent successfully"),
        @ApiResponse(responseCode = "400", description = "Max resend attempts exceeded or no OTP request found")
    })
    @PostMapping("/resend-otp")
    public ResponseEntity<?> resendOtp(@Valid @RequestBody OtpRequest request, jakarta.servlet.http.HttpServletRequest http) {
        ResponseEntity<?> throttled = otpThrottle(request.getEmail(), http);
        if (throttled != null) return throttled;
        try {
            otpService.resendOtp(request.getEmail(), Purpose.EMAIL_VERIFICATION);
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("message", "OTP resent successfully to your email");
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            Map<String, Object> error = new HashMap<>();
            error.put("success", false);
            error.put("message", e.getMessage());
            int statusCode = e.getMessage().contains("Maximum resend attempts") ? 429 : 400;
            return ResponseEntity.status(statusCode).body(error);
        }
    }
}
