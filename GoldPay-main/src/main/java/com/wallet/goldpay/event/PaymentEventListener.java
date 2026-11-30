package com.wallet.goldpay.event;

import com.wallet.goldpay.service.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
public class PaymentEventListener {
    private static final Logger logger = LoggerFactory.getLogger(PaymentEventListener.class);
    private final PaymentService paymentService;

    public PaymentEventListener(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Async
    @EventListener
    public void handlePaymentCompletedEvent(PaymentCompletedEvent event) {
        try {
            logger.info("Received payment completed event for requestId: {}", event.getPaymentRequestId());
            paymentService.sendNotificationAsync(event.getPaymentRequestId(), event.getResponse());
        } catch (Exception e) {
            logger.error("Error handling payment completed event", e);
        }
    }
} 