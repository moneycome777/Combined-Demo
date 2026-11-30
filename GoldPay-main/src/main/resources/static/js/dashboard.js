document.addEventListener('DOMContentLoaded', function() {
    // Display username
    const usernameDisplay = document.getElementById('username-display');
    if (usernameDisplay) {
        const username = localStorage.getItem('username');
        usernameDisplay.textContent = `Welcome, ${username}`;
    }
    
    // Load wallet information
    loadWalletInfo();
    
    // Load transaction history
    // loadTransactions();
    
    // Handle QR code button
    // const qrBtn = document.getElementById('qr-btn');
    // const qrModal = document.getElementById('qr-modal');
    // const closeBtn = document.querySelector('.close');
    
    // if (qrBtn && qrModal) {
    //     qrBtn.addEventListener('click', function() {
    //         // Set QR code image source
    //         const qrImage = document.getElementById('qr-image');
    //         qrImage.src = api.getQRCodeUrl();
            
    //         // Show modal
    //         qrModal.style.display = 'block';
    //     });
    // }
    
    // if (closeBtn && qrModal) {
    //     closeBtn.addEventListener('click', function() {
    //         qrModal.style.display = 'none';
    //     });
        
    //     // Close modal when clicking outside
    //     window.addEventListener('click', function(event) {
    //         if (event.target === qrModal) {
    //             qrModal.style.display = 'none';
    //         }
    //     });
    // }
});

// Function to load wallet information
async function loadWalletInfo() {
    const balanceElement = document.getElementById('wallet-balance');
    const numberElement = document.getElementById('wallet-number');
    
    try {
        const balance = localStorage.getItem('wallet-balance');
        const number = localStorage.getItem('wallet-number');

        console.log("Local Storage Wallet Balance: ", balance);
        console.log("Local Storage Wallet Number: ", number);
        
        // Update wallet information
        if (balanceElement && balance) {
            balanceElement.textContent = `$${parseFloat(balance).toFixed(2)}`;
        }
        
        if (numberElement && number) {
            numberElement.textContent = number;
        }

        console.log("Updated Dashboard Elements:", {
            balance: balanceElement?.textContent,
            number: numberElement?.textContent
        });
    } catch (error) {
        console.error('Error loading wallet info:', error);
        if (balanceElement) balanceElement.textContent = 'Error loading balance';
        if (numberElement) numberElement.textContent = 'Error loading wallet number';
    }
}

// Function to load transaction history
async function loadTransactions() {
    const transactionsList = document.getElementById('transactions-list');
    
    try {
        const transactions = await api.getTransactions();
        
        // Clear loading message
        transactionsList.innerHTML = '';
        
        if (transactions.length === 0) {
            transactionsList.innerHTML = '<p class="loading">No transactions found</p>';
            return;
        }
        
        // Display transactions
        transactions.forEach(transaction => {
            const transactionItem = document.createElement('div');
            transactionItem.className = 'transaction-item';
            
            // Determine if amount is positive or negative
            const isPositive = ['DEPOSIT', 'TRANSFER_IN'].includes(transaction.type);
            const amountClass = isPositive ? 'positive' : 'negative';
            const amountPrefix = isPositive ? '+' : '-';
            
            // Format date
            const date = new Date(transaction.createdAt);
            const formattedDate = date.toLocaleDateString() + ' ' + date.toLocaleTimeString();
            
            transactionItem.innerHTML = `
                <div>
                    <div class="transaction-type">${formatTransactionType(transaction.type)}</div>
                    <div class="transaction-date">${formattedDate}</div>
                </div>
                <div class="transaction-amount ${amountClass}">
                    ${amountPrefix}$${parseFloat(transaction.amount).toFixed(2)}
                </div>
            `;
            
            transactionsList.appendChild(transactionItem);
        });
    } catch (error) {
        console.error('Error loading transactions:', error);
        transactionsList.innerHTML = '<p class="loading">Error loading transactions</p>';
    }
}

// Helper function to format transaction type
function formatTransactionType(type) {
    switch (type) {
        case 'DEPOSIT':
            return 'Deposit';
        case 'WITHDRAWAL':
            return 'Withdrawal';
        case 'TRANSFER_IN':
            return 'Transfer Received';
        case 'TRANSFER_OUT':
            return 'Transfer Sent';
        case 'PAYMENT':
            return 'Payment';
        default:
            return type;
    }
}