let html5QrcodeScanner;
let isScanning = false;

// Initialize QR code scanner
function initQRScanner() {
    if (isScanning) {
        return; // Don't initialize if already scanning
    }

    const resultDiv = document.getElementById('qrResult');
    resultDiv.innerHTML = '<div class="alert alert-info">Scanning for QR codes...</div>';

    html5QrcodeScanner = new Html5QrcodeScanner(
        "reader",
        { 
            fps: 10, 
            qrbox: 250,
            showTorchButtonIfSupported: true,
            showZoomSliderIfSupported: true
        },
        /* verbose= */ false
    );
    
    isScanning = true;
    // html5QrcodeScanner.render(onScanSuccess, onScanFailure);
    html5QrcodeScanner.render((decodedText) => {
        console.log(`Scan result: ${decodedText}`);
        stopScanner();


        const requestBody = {
            codeValue: decodedText,
            customerId: "12344321"
        };
        // Send to backend
        fetch('/api/payments/process-qr', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
            },
            body: JSON.stringify(requestBody)
        })
        .then(response => response.json())
        .then(data => {
            console.log('Success:', data);
            // Save payment info to sessionStorage
            sessionStorage.setItem('paymentConfirmation', JSON.stringify(data));
            // Redirect to confirmation page
            window.location.href = '/payment-confirmation.html';
        })
        .catch(error => {
            console.error('Error:', error);
            // Handle error
        });
        }, onScanFailure);
}

// Handle successful QR code scan
function onScanSuccess(decodedText, decodedResult) {
    console.log(`Scan result: ${decodedText}`, decodedResult);
    
    // Stop the scanner
    stopScanner();
    
    // Display the result
    const resultDiv = document.getElementById('qrResult');
    resultDiv.innerHTML = `
        <div class="alert alert-success">
            <h4>QR Code Scanned Successfully!</h4>
            <p>Content: ${decodedText}</p>
            <button class="btn btn-primary mt-2" onclick="startNewScan()">Scan Another Code</button>
        </div>
    `;
    
    // You can add additional processing here, like making an API call with the scanned data
}

// Handle scan failure
function onScanFailure(error) {
    // Only log actual errors, not the normal "no QR code" messages
    if (error && !error.message.includes("No QR code found")) {
        console.warn(`QR scan failed: ${error}`);
    }
}

// Stop the scanner
function stopScanner() {
    if (html5QrcodeScanner) {
        html5QrcodeScanner.clear();
        isScanning = false;
    }
}

// Start a new scan
function startNewScan() {
    const resultDiv = document.getElementById('qrResult');
    resultDiv.innerHTML = '';
    initQRScanner();
}

// Generate QR code using Alipay+ API
async function generateQRCode() {
    try {
        console.log('Starting generateQRCode function');
        const requestBody = {
            region: "MY",
            customerId: "12344321",
            codeQuantity: "5",
            env: {
                deviceTokenId: "12344321"
            }
        };
        console.log('Request body:', requestBody);

        const response = await fetch('/api/payment/generate', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json'
            },
            body: JSON.stringify(requestBody)
        });
        console.log('Response status:', response.status);
        console.log('Response headers:', response.headers);
        const responseText = await response.text();
        console.log('Response text:', responseText);
        
        const qrCodeData = JSON.parse(responseText);
        console.log('QR Code:', qrCodeData);

        if(qrCodeData.result.resultCode === 'SUCCESS') {
            const qrDiv = document.getElementById('generatedQR');
            let currentIndex = 0;
            const paymentCodes = qrCodeData.paymentCodeInfoList;

            console.log('Payment Codes:', paymentCodes);
            console.log('QR Code Data:', qrCodeData);

            // Store paymentRequestId for status checking
            const paymentRequestId = paymentCodes[0].paymentCode;
            
            // Generate QR code and barcode
            // generateQRCodeImage(paymentCodes[0].paymentCode);
            // generateBarcode(paymentCodes[0].paymentCode);
            
            // Start polling for payment status
            startPaymentStatusPolling(paymentRequestId);

            function displayCodes(index) {
                const codeInfo = paymentCodes[index];

                // Create unique IDs for this iteration
                const barcodeId = `barcode-${index}`;
                const qrcodeId = `qrcode-${index}`;
                const modalId = `modal-${index}`;

                qrDiv.innerHTML = `
                    <div class="alert alert-success position-relative">
                        <img src="/images/paymentCode screen logo.png" alt="Logo" style="position: absolute; top: 100px; right: 100px; width: 200px; height: 200px; object-fit: contain;">
                        <h4 class="text-center">Payment Code</h4>
                        <div class="d-flex flex-column align-items-center justify-content-center" style="min-height: 300px;">
                            <div class="barcode-container" style="width: 189px; height: 57px; display: flex; justify-content: center; align-items: center; cursor: pointer; margin: 0 auto;" onclick="showEnlarged('${barcodeId}', '${modalId}', 'barcode', '${codeInfo.paymentCode}')">
                                <svg id="${barcodeId}"></svg>
                            </div>
                            <div class="qrcode-container" style="width: 189px; height: 189px; display: flex; justify-content: center; align-items: center; background-color: white; padding: 20px; margin: 20px auto 0; cursor: pointer;" onclick="showEnlarged('${qrcodeId}', '${modalId}', 'qrcode', '${codeInfo.paymentCode}')">
                                <div id="${qrcodeId}" style="display: flex; justify-content: center; align-items: center;"></div>
                            </div>
                        </div>
                    </div>
                    <div id="${modalId}" class="modal" style="display: none; position: fixed; top: 0; left: 0; width: 100%; height: 100%; background-color: white; z-index: 1000; cursor: pointer;" onclick="this.style.display='none'">
                        <div style="position: absolute; top: 50%; left: 50%; transform: translate(-50%, -50%); text-align: center;">
                            <div id="${modalId}-content" style="display: flex; justify-content: center; align-items: center;"></div>
                        </div>
                    </div>
                `;

                // Wait for the DOM to update
                setTimeout(() => {
                    // Generate barcode
                    try {
                        const barcodeElement = document.getElementById(barcodeId);
                        if (barcodeElement) {
                            JsBarcode(barcodeElement, codeInfo.paymentCode, {
                                format: "CODE128",
                                lineColor: "#000",
                                width: 1.5,
                                height: 57,
                                displayValue: true,
                                margin: 5
                            });
                        } else {
                            console.error('Barcode element not found');
                        }
                    } catch (error) {
                        console.error('Barcode generation error:', error);
                    }

                    // Generate QR code
                    try {
                        const qrContainer = document.getElementById(qrcodeId);
                        qrContainer.style.position = 'relative';
                        
                        new QRCode(qrContainer, {
                            text: codeInfo.paymentCode,
                            width: 133,
                            height: 133,
                            colorDark: "#000000",
                            colorLight: "#ffffff",
                            correctLevel: QRCode.CorrectLevel.H
                        });

                        // Add overlay image container
                        const overlayContainer = document.createElement('div');
                        overlayContainer.style.position = 'absolute';
                        overlayContainer.style.top = '50%';
                        overlayContainer.style.left = '50%';
                        overlayContainer.style.transform = 'translate(-50%, -50%)';
                        overlayContainer.style.width = '27px';
                        overlayContainer.style.height = '27px';
                        overlayContainer.style.backgroundColor = 'white';
                        overlayContainer.style.display = 'flex';
                        overlayContainer.style.justifyContent = 'center';
                        overlayContainer.style.alignItems = 'center';
                        overlayContainer.style.zIndex = '2';
                        overlayContainer.style.borderRadius = '4px';
                        overlayContainer.style.padding = '2px';

                        const overlayImage = document.createElement('img');
                        overlayImage.src = '/images/qr code center logo.jpg';
                        overlayImage.style.maxWidth = '100%';
                        overlayImage.style.maxHeight = '100%';
                        overlayImage.style.objectFit = 'contain';

                        overlayContainer.appendChild(overlayImage);
                        qrContainer.appendChild(overlayContainer);
                    } catch (error) {
                        console.error('QR code generation error:', error);
                    }
                }, 0);

                // Schedule next code display
                if (index < paymentCodes.length - 1) {
                    setTimeout(() => {
                        displayCodes(index + 1);
                    }, 30000); // 30 seconds
                }
            }

            // Start displaying codes
            displayCodes(currentIndex);
        }
    } catch (error) {
        console.error('Error getting QR code:', error);
        const qrDiv = document.getElementById('generatedQR');
        qrDiv.innerHTML = `
            <div class="alert alert-danger">
                Failed to generate QR code. Please try again.
            </div>
        `;
    }
}

function startPaymentStatusPolling(paymentRequestId) {
    const pollInterval = 5000; // Poll every 5 seconds
    const maxAttempts = 60; // Stop after 5 minutes (60 attempts)
    let attempts = 0;
    
    const pollStatus = () => {
        if (attempts >= maxAttempts) {
            showPaymentResult('TIMEOUT', 'Payment status check timed out. Please check your transaction history.');
            return;
        }
        
        fetch(`/api/payment/status/${paymentRequestId}`)
            .then(response => response.json())
            .then(data => {
                console.log('Payment status:', data);
                
                if (data.result.resultCode === 'SUCCESS') {
                    showPaymentResult('SUCCESS', 'Payment completed successfully!');
                } else if (data.result.resultCode === 'FAILED') {
                    showPaymentResult('FAILED', data.result.resultMessage || 'Payment failed');
                } else if (data.result.resultCode === 'ERROR') {
                    showPaymentResult('ERROR', data.result.resultMessage || 'An error occurred');
                } else {
                    // Still pending, continue polling
                    attempts++;
                    setTimeout(pollStatus, pollInterval);
                }
            })
            .catch(error => {
                console.error('Error checking payment status:', error);
                showPaymentResult('ERROR', 'Failed to check payment status');
            });
    };
    
    pollStatus();
}

function showPaymentResult(status, message) {
    // Hide the generated QR container
    const qrDiv = document.getElementById('generatedQR');
    if (qrDiv) {
        qrDiv.style.display = 'none';
    }
    
    // Create and show result container
    const resultContainer = document.createElement('div');
    resultContainer.id = 'paymentResult';
    resultContainer.className = 'payment-result';
    
    const statusIcon = document.createElement('div');
    statusIcon.className = `status-icon ${status.toLowerCase()}`;
    
    const statusMessage = document.createElement('div');
    statusMessage.className = 'status-message';
    statusMessage.textContent = message;
    
    resultContainer.appendChild(statusIcon);
    resultContainer.appendChild(statusMessage);
    
    // Add styles
    const style = document.createElement('style');
    style.textContent = `
        .payment-result {
            text-align: center;
            padding: 20px;
            margin-top: 20px;
        }
        .status-icon {
            font-size: 48px;
            margin-bottom: 20px;
        }
        .status-icon.success {
            color: #4CAF50;
        }
        .status-icon.failed {
            color: #f44336;
        }
        .status-icon.error {
            color: #ff9800;
        }
        .status-icon.timeout {
            color: #9e9e9e;
        }
        .status-message {
            font-size: 18px;
            color: #333;
        }
    `;
    
    document.head.appendChild(style);
    
    // Add the result container to the page
    const container = document.getElementById('paymentContainer') || document.body;
    container.appendChild(resultContainer);
}

// Add click-to-enlarge functionality
function showEnlarged(elementId, modalId, type, paymentCode) {
    const modal = document.getElementById(modalId);
    const modalContent = document.getElementById(`${modalId}-content`);
    
    if (modal && modalContent) {
        if (type === 'barcode') {
            modalContent.innerHTML = `<svg id="${elementId}-enlarged" style="width: 500px; height: 150px;"></svg>`;
            JsBarcode(`#${elementId}-enlarged`, paymentCode, {
                format: "CODE128",
                lineColor: "#000",
                width: 3,
                height: 150,
                displayValue: true,
                margin: 10
            });
        } else if (type === 'qrcode') {
            modalContent.innerHTML = ''; // Clear previous content
            const enlargedContainer = document.createElement('div');
            enlargedContainer.id = `${elementId}-enlarged`;
            enlargedContainer.style.width = '400px';
            enlargedContainer.style.height = '400px';
            enlargedContainer.style.position = 'relative';
            enlargedContainer.style.margin = '0 auto'; // Center the container
            
            modalContent.style.display = 'flex';
            modalContent.style.justifyContent = 'center';
            modalContent.style.alignItems = 'center';
            modalContent.style.width = '100%';
            modalContent.style.height = '100%';
            
            modalContent.appendChild(enlargedContainer);

            new QRCode(enlargedContainer, {
                text: paymentCode,
                width: 400,
                height: 400,
                colorDark: "#000000",
                colorLight: "#ffffff",
                correctLevel: QRCode.CorrectLevel.H
            });

            // Add overlay image to enlarged QR code
            const overlayContainer = document.createElement('div');
            overlayContainer.style.position = 'absolute';
            overlayContainer.style.top = '50%';
            overlayContainer.style.left = '50%';
            overlayContainer.style.transform = 'translate(-50%, -50%)';
            overlayContainer.style.width = '80px';
            overlayContainer.style.height = '80px';
            overlayContainer.style.backgroundColor = 'white';
            overlayContainer.style.display = 'flex';
            overlayContainer.style.justifyContent = 'center';
            overlayContainer.style.alignItems = 'center';
            overlayContainer.style.zIndex = '2';
            overlayContainer.style.borderRadius = '8px';
            overlayContainer.style.padding = '4px';

            const overlayImage = document.createElement('img');
            overlayImage.src = '/images/qr code center logo.jpg';
            overlayImage.style.maxWidth = '100%';
            overlayImage.style.maxHeight = '100%';
            overlayImage.style.objectFit = 'contain';

            overlayContainer.appendChild(overlayImage);
            enlargedContainer.appendChild(overlayContainer);
        }
        modal.style.display = 'block';
    }
}

// Initialize when the page loads
document.addEventListener('DOMContentLoaded', function() {
    // Initialize QR scanner
    initQRScanner();
    
    // Add event listener for generate button
    document.getElementById('generateQRBtn').addEventListener('click', generateQRCode);
    
    // Handle tab changes
    const tabs = document.querySelectorAll('button[data-bs-toggle="tab"]');
    tabs.forEach(tab => {
        tab.addEventListener('shown.bs.tab', function (event) {
            if (event.target.id === 'scan-tab') {
                // Reinitialize scanner when switching to scan tab
                startNewScan();
            } else if (event.target.id === 'generate-tab') {
                // Stop scanner when switching to generate tab
                stopScanner();
            }
        });
    });
}); 