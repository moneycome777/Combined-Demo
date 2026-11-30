package com.wallet.goldpay.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import com.wallet.goldpay.entity.UserInfo;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.wallet.goldpay.model.LoginRequest;
import com.wallet.goldpay.model.LoginResponse;
import org.springframework.http.ResponseEntity;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wallet.goldpay.repository.UserRepository;
import com.wallet.goldpay.logging.SQLQueryLogger;

@RestController
@RequestMapping("/api")
public class LoginController {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SQLQueryLogger sqlLogger;
    private static final Logger logger = LoggerFactory.getLogger(LoginController.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest loginRequest) {
        try {
            logger.info("=== Login Request Received ===");

            if (loginRequest == null) {
                logger.error("LoginRequest is null");
                return ResponseEntity.badRequest().body("Invalid request body");
            }

            logger.info("Username: {}", loginRequest.getUsername());

            // Never log the password (or the raw request body, which contains it).
            sqlLogger.logQuery("SELECT * FROM USER_INFO WHERE USER_NAME = ? AND password = ?");
            sqlLogger.logParameter("username", loginRequest.getUsername());
            sqlLogger.logParameter("password", "******");

            List<UserInfo> users = userRepository.findByUsernameAndPasswordCustom(loginRequest.getUsername(), loginRequest.getPassword());
            logger.info("Users: {}", users.size());
            if (!users.isEmpty()) {
                UserInfo user = users.get(0);
                logger.info("Login successful for user: {}", user.getUsername());
                return ResponseEntity.ok(new LoginResponse(true, "Login successful", user.getUsername(), user.getBalance()));
            } else {
                logger.warn("Login failed for user: {}", loginRequest.getUsername());
                return ResponseEntity.ok(new LoginResponse(false, "Invalid username or password"));
            }
            
        } catch (Exception e) {
            logger.error("Error during login: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body("Login failed: " + e.getMessage());
        }
    }
}