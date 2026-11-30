package com.wallet.goldpay.controller;

import com.wallet.goldpay.entity.UserInfo;
import com.wallet.goldpay.model.LoginResponse;
import com.wallet.goldpay.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Wallet reads that do not need the demo password.
 *
 * The iOS app refreshes the balance after every Alipay+ flow. It used to
 * re-run {@code POST /api/login} for that because no balance endpoint existed,
 * which put a fresh login in the backend log after each payment and looked
 * like the app had signed the payer out.
 */
@RestController
@RequestMapping("/api")
public class WalletController {

    private static final Logger logger = LoggerFactory.getLogger(WalletController.class);

    private final UserRepository userRepository;

    public WalletController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/wallet/balance")
    public ResponseEntity<LoginResponse> balance(@RequestParam("customerId") String customerId) {
        List<UserInfo> users = userRepository.findByUserIdCustom(customerId);
        if (users.isEmpty()) {
            logger.warn("Wallet balance: no user for customerId={}", customerId);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new LoginResponse(false, "No wallet for customer " + customerId));
        }

        UserInfo user = users.get(0);
        logger.info("Wallet balance read: customerId={} user={} balance={}",
                customerId, user.getUsername(), user.getBalance());
        // Same envelope as /api/login so the app decodes one shape.
        return ResponseEntity.ok(
                new LoginResponse(true, "Balance", user.getUsername(), user.getBalance()));
    }
}
