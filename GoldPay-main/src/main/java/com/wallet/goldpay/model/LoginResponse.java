package com.wallet.goldpay.model;

import java.math.BigDecimal;

public class LoginResponse {
    private boolean success;
    private String message;
    private UserData user;

    public LoginResponse(boolean success, String message) {
        this.success = success;
        this.message = message;
    }

    public LoginResponse(boolean success, String message, String username, BigDecimal balance) {
        this.success = success;
        this.message = message;
        this.user = new UserData(username, balance);
    }

    // Getters and setters
    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public UserData getUser() {
        return user;
    }

    public void setUser(UserData user) {
        this.user = user;
    }

    // Nested UserData class
    public static class UserData {
        private String username;
        private BigDecimal balance;

        public UserData(String username, BigDecimal balance) {
            this.username = username;
            this.balance = balance;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public BigDecimal getBalance() {
            return balance;
        }

        public void setBalance(BigDecimal balance) {
            this.balance = balance;
        }
    }
} 