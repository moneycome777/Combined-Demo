package com.wallet.goldpay.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import com.wallet.goldpay.entity.TransactionInfo;

public interface TransactionRepository extends JpaRepository<TransactionInfo, Long> {
    TransactionInfo findByPaymentRequestId(String paymentRequestId);
} 