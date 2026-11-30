// API Client with automatic request signing
class ApiClient {
    constructor(clientId, publicKey, privateKey) {
        this.clientId = clientId;
        this.publicKey = publicKey;
        this.privateKey = this.formatPrivateKey(privateKey);
        this.baseUrl = ''; // Base URL is empty since we're using relative paths
    }

    // Format private key for jsrsasign
    formatPrivateKey(privateKey) {
        try {
            // Remove any existing headers/footers and whitespace
            let formattedKey = privateKey
                .replace('-----BEGIN PRIVATE KEY-----', '')
                .replace('-----END PRIVATE KEY-----', '')
                .replace(/\s/g, '');

            // Add proper headers and footers
            formattedKey = `-----BEGIN PRIVATE KEY-----\n${formattedKey}\n-----END PRIVATE KEY-----`;
            
            console.log('Formatted private key:', formattedKey);
            return formattedKey;
        } catch (error) {
            console.error('Error formatting private key:', error);
            throw new Error('Invalid private key format');
        }
    }

    // Convert hex to Base64
    hexToBase64(hexString) {
        return btoa(hexString.match(/\w{2}/g).map(function(a) {
            return String.fromCharCode(parseInt(a, 16));
        }).join(""));
    }

    // Sign the request data using RSA
    async signRequest(method, uri, body) {
        try {
            console.log("Signing request with:", { method, uri, body });
            console.log("Client ID:", this.clientId);
            console.log("Public Key:", this.publicKey);
            console.log("Private Key:", this.privateKey);

            const requestTime = new Date().toISOString()
                .replace('Z', '+08:00'); // Convert to UTC+8

            // Format the content to be signed
            const bodyString = body ? (typeof body === 'object' ? JSON.stringify(body) : body) : '';
            const contentToSign = `${method} ${uri}\n${this.clientId}.${requestTime}.${bodyString}`;
            
            console.log('Content to sign:', contentToSign);
            
            // Create a new instance of RSAKey
            const rsa = new KJUR.crypto.Signature({
                "alg": "SHA256withRSA"
            });

            // Initialize with private key
            rsa.init(this.privateKey);
            
            // Update with the content to sign
            rsa.updateString(contentToSign);
            
            // Sign and encode as Base64
            const signature = rsa.sign();
            console.log("Raw signature:", signature);
            
            // Convert hex signature to Base64
            const signatureBase64 = this.hexToBase64(signature);
            const encodedSignature = encodeURIComponent(signatureBase64);
            console.log("Encoded Signature in Base64:", encodedSignature);
            
            return {
                signature: encodedSignature,
                requestTime,
            };
        } catch (error) {
            console.error("Error in signRequest:", error);
            throw error;
        }
    }

    // Make an API request with automatic signing
    async request(method, endpoint, data = null) {
        console.log("Requesting:", { method, endpoint, data });
        try {
            // Use the endpoint as is, don't modify it
            const uri = endpoint;
            const { signature, requestTime } = await this.signRequest(method, uri, data);

            const headers = {
                'Accept': 'application/json',
                'Content-Type': 'application/json',
                'X-Signature': signature,
                'X-Client-Id': this.clientId,
                'X-Request-Time': requestTime
            };

            const requestOptions = {
                method,
                headers,
                credentials: 'include'
            };

            // Only add body for POST, PUT, PATCH methods
            if (data && ['POST', 'PUT', 'PATCH'].includes(method.toUpperCase())) {
                requestOptions.body = JSON.stringify(data);
            }

            console.log('Making request to:', uri);
            console.log('Request options:', requestOptions);

            const response = await fetch(uri, requestOptions);
            const responseData = await response.json();

            if (!response.ok) {
                throw new Error(responseData.message || `Request failed with status ${response.status}`);
            }

            return responseData;
        } catch (error) {
            console.error('API request error:', error);
            throw error;
        }
    }

    // Convenience methods for different HTTP methods
    async get(endpoint) {
        return this.request('GET', endpoint);
    }

    async post(endpoint, data) {
        return this.request('POST', endpoint, data);
    }

    async put(endpoint, data) {
        return this.request('PUT', endpoint, data);
    }

    async delete(endpoint) {
        return this.request('DELETE', endpoint);
    }
}

// Example usage:
// const apiClient = new ApiClient('SANDBOX_5YEU5A2ZUG8Z09059', publicKey, privateKey);
// 
// // Making API calls
// try {
//     const loginResponse = await apiClient.post('/login', { username: 'john', password: 'secret' });
//     console.log('Login successful:', loginResponse);
// } catch (error) {
//     console.error('Login failed:', error);
// } 