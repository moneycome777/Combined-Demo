package com.wallet.goldpay.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.wallet.goldpay.entity.RefundInfo;
import java.math.BigDecimal;
import java.util.List;

public interface RefundRepository extends JpaRepository<RefundInfo, Long> {
    List<RefundInfo> findByOriginalTransactionId(String originalTransactionId);
    
    @Query("SELECT COALESCE(SUM(CAST(r.refundAmount AS java.math.BigDecimal)), 0) FROM RefundInfo r WHERE r.originalTransactionId = :originalTransactionId AND r.refundStatus = 'SUCCESS'")
    BigDecimal getTotalRefundedAmount(@Param("originalTransactionId") String originalTransactionId);
    
    RefundInfo findByRefundRequestId(String refundRequestId);
} 