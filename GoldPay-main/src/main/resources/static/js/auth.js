document.addEventListener('DOMContentLoaded', function() {
    // Initialize API client with keys from meta tags
    // const publicKey = document.querySelector('meta[name="public-key"]').content;
    // const privateKey = document.querySelector('meta[name="private-key"]').content;
    // const apiClient = new ApiClient('web-client', publicKey, privateKey);

    // Handle login form submission
    const loginForm = document.getElementById('login-form');
    const errorMessage = document.getElementById('error-message');

    if (loginForm) {
        loginForm.addEventListener('submit', async function(e) {
            e.preventDefault(); // Prevent default form submission

            // Get form values
            const username = document.getElementById('username').value;
            const password = document.getElementById('password').value;

            // Clear previous error messages
            if (errorMessage) {
                errorMessage.textContent = '';
                errorMessage.style.display = 'none';
            }

            try {
                // Disable the submit button to prevent multiple submissions
                const submitButton = loginForm.querySelector('button[type="submit"]');
                if (submitButton) {
                    submitButton.disabled = true;
                    submitButton.textContent = 'Logging in...';
                }
                
                // Make the API call using the global apiClient instance
                const response = await apiClient.post('/api/login', {
                    username: username,
                    password: password
                });

                console.log('Login response:', response);
                
                if (response.success) {
                    // Store user data if needed
                    localStorage.setItem('username', response.user.username);
                    localStorage.setItem('wallet-balance', response.user.balance);
                    localStorage.setItem('wallet-number', 7777777777777777);
                    // Redirect to dashboard
                    window.location.href = 'dashboard.html';
                } else {
                    throw new Error(response.message || 'Login failed');
                }

            } catch (error) {
                // Handle errors
                console.error('Login error:', error);
                if (errorMessage) {
                    errorMessage.textContent = error.message || 'Login failed. Please try again.';
                    errorMessage.style.display = 'block';
                }
            } finally {
                // Re-enable the submit button
                const submitButton = loginForm.querySelector('button[type="submit"]');
                if (submitButton) {
                    submitButton.disabled = false;
                    submitButton.textContent = 'Login';
                }
            }
        });
    }
    
    // Handle logout
    const logoutBtn = document.getElementById('logout-btn');
    if (logoutBtn) {
        logoutBtn.addEventListener('click', function() {
            // Clear localStorage
            localStorage.clear();
            // Redirect to login page
            window.location.href = 'index.html';
        });
    }
});