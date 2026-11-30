// Payment confirmation UI handling
document.addEventListener('DOMContentLoaded', function() {
    // Load payment info from sessionStorage
    const paymentData = JSON.parse(sessionStorage.getItem('paymentConfirmation'));
    if (paymentData) {
        document.getElementById('merchantName').textContent = paymentData.merchantName || '-';
        document.getElementById('orderAmount').textContent = paymentData.orderAmount || '-';
        document.getElementById('exchangeRate').textContent = paymentData.exchangeRate || '-';
        document.getElementById('alipayDiscount').textContent = paymentData.alipayDiscount || '-';
        document.getElementById('totalToPay').textContent = paymentData.totalToPay || '-';
        document.getElementById('confirmPaymentBtn').dataset.paymentRequestId = paymentData.paymentRequestId;
    }
    // Always show the modal
    const paymentModal = document.getElementById('paymentConfirmationModal');
    if (paymentModal) {
        paymentModal.style.display = 'block';
    }
    // Add event listener for confirm button
    const confirmPaymentBtn = document.getElementById('confirmPaymentBtn');
    if (confirmPaymentBtn) {
        confirmPaymentBtn.addEventListener('click', handlePaymentConfirmation);
    }
});

async function handlePaymentConfirmation(event) {
    event.preventDefault();
    const paymentRequestId = event.target.dataset.paymentRequestId;
    if (!paymentRequestId) {
        console.error('No payment request ID found');
        return;
    }
    try {
        const response = await fetch('/api/payments/scanQRPayment', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ paymentRequestId })
        });
        const result = await response.json();

        console.log("Scan QR Payment Response: {}", result);
        console.log("Scan QR Payment Response: {}", result.aPlusDiscount);
        console.log("Scan QR Payment Response: {}", result.exchangeRate);
        console.log("Scan QR Payment Response: {}", result.orderAmount);
        console.log("Scan QR Payment Response: {}", result.payToAmount);
        console.log("Scan QR Payment Response: {}", result.paymentResult);

        if (result.paymentResult === 'Payment successful') {
            // Store the complete result in sessionStorage
            sessionStorage.setItem('paymentResult', JSON.stringify({
                paymentResult: result.paymentResult,
                payToAmount: result.payToAmount,
                orderAmount: result.orderAmount,
                exchangeRate: result.exchangeRate,
                aPlusDiscount: result.aPlusDiscount
            }));
            window.location.href = '/payment-result.html';
        } else {
            showMessage('Payment failed: ' + result.message, 'error');
        }
    } catch (error) {
        showMessage('Payment failed: ' + error, 'error');
    }
}

function showMessage(message, type) {
    const messageElement = document.getElementById('message');
    if (messageElement) {
        messageElement.textContent = message;
        messageElement.className = 'message ' + type;
        messageElement.style.display = 'block';
        
        // Hide message after 5 seconds
        setTimeout(() => {
            messageElement.style.display = 'none';
        }, 5000);
    }
} 