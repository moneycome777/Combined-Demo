package com.wallet.goldpay.entity;

import javax.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "USER_INFO")
public class UserInfo {
    @Id
    @Column(name = "USER_ID")
    private String id;

    @Column(unique = true, nullable = false, name = "USER_NAME")
    private String username;

    @Column(nullable = false, name = "PASSWORD")
    private String password;

    @Column(nullable = false, name = "BALANCE")
    private BigDecimal balance;

    @Column(nullable = false, name = "VALID_ACCOUNT")
    private String validAccount;

    // Default constructor
    public UserInfo() {
        this.balance = BigDecimal.ZERO;
    }

    // Constructor with fields
    public UserInfo(String username, String password) {
        this.username = username;
        this.password = password;
        this.balance = BigDecimal.ZERO;
    }

    // Getters and setters
    public String getId() {
        return id;
    }
    
    public void setId(String id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public void setBalance(BigDecimal balance) {
        this.balance = balance;
    }

    public String getValidAccount() {
        return validAccount;
    }

    public void setValidAccount(String validAccount) {
        this.validAccount = validAccount;
    }
}