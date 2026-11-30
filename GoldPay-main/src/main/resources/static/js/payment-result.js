// document.addEventListener('DOMContentLoaded', function() {
//     const result = JSON.parse(sessionStorage.getItem('paymentResult'));
//     if (result) {
//         document.getElementById('resultMessage').textContent = result.message || result.status || '-';
//         document.getElementById('resultAmount').textContent = result.amount || '';
//         if (result.orderAmount) {
//             document.getElementById('resultOrderAmount').textContent = result.orderAmount;
//         }
//         if (result.exchangeRate) {
//             document.getElementById('resultExchangeRate').textContent = result.exchangeRate;
//         }
//         if (result.alipayDiscount) {
//             document.getElementById('resultAlipayDiscount').textContent = result.alipayDiscount;
//         }
//         if (result.totalToPay) {
//             document.getElementById('resultTotalToPay').textContent = result.totalToPay;
//         }
//     }
// }); 

document.addEventListener('DOMContentLoaded', function() {
    const result = JSON.parse(sessionStorage.getItem('paymentResult'));
    console.log("Payment Result:", result);

    if (!result) {
        console.error("No payment result found in sessionStorage");
        return;
    }

    // Helper function to safely set text content
    function setText(id, value) {
        const element = document.getElementById(id);
        if (element) {
            element.textContent = value || '-';
        } else {
            console.warn(`Element with id '${id}' not found`);
        }
    }

    // Set all the result fields
    setText('paymentResult', result.paymentResult);
    setText('orderAmount', result.orderAmount);
    setText('payToAmount', result.payToAmount);
    setText('exchangeRate', result.exchangeRate);
    setText('aPlusDiscount', result.aPlusDiscount);
    
    // Always show the modal
    const paymentModal = document.getElementById('paymentConfirmationModal');
    if (paymentModal) {
        paymentModal.style.display = 'block';
    }
});