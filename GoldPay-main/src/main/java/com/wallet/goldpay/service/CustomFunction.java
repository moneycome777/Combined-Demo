package com.wallet.goldpay.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;

public class CustomFunction {
    private static final Map<String, Integer> CURRENCY_DECIMALS = new HashMap<>();
    
    static {
        // Initialize currency decimal places
        CURRENCY_DECIMALS.put("JPY", 0);  // Japanese Yen has no decimal places
        CURRENCY_DECIMALS.put("RMB", 2);  // Chinese Yuan has 2 decimal places
        CURRENCY_DECIMALS.put("MYR", 2);  // Malaysian Ringgit has 2 decimal places
        CURRENCY_DECIMALS.put("USD", 2);  // US Dollar has 2 decimal places
        CURRENCY_DECIMALS.put("EUR", 2);  // Euro has 2 decimal places
        CURRENCY_DECIMALS.put("GBP", 2);  // British Pound has 2 decimal places
        CURRENCY_DECIMALS.put("SGD", 2);  // Singapore Dollar has 2 decimal places
        CURRENCY_DECIMALS.put("AUD", 2);  // Australian Dollar has 2 decimal places
        CURRENCY_DECIMALS.put("CAD", 2);  // Canadian Dollar has 2 decimal places
        CURRENCY_DECIMALS.put("CHF", 2);  // Swiss Franc has 2 decimal places
        CURRENCY_DECIMALS.put("HKD", 2);  // Hong Kong Dollar has 2 decimal places
        CURRENCY_DECIMALS.put("NZD", 2);  // New Zealand Dollar has 2 decimal places
        CURRENCY_DECIMALS.put("SEK", 2);  // Swedish Krona has 2 decimal places
        CURRENCY_DECIMALS.put("KRW", 0);  // South Korean Won has no decimal places
        CURRENCY_DECIMALS.put("INR", 2);  // Indian Rupee has 2 decimal places
        CURRENCY_DECIMALS.put("VND", 0);  // Vietnamese Dong has no decimal places
        CURRENCY_DECIMALS.put("KWD", 3);  // Kuwaiti Dinar has 3 decimal places
    }

    /**
     * Formats a currency amount based on the currency code.
     * 
     * @param currency The currency code (e.g., "JPY", "RMB", "MYR")
     * @param amount The amount as a string (e.g., "1000")
     * @return The formatted currency string (e.g., "JPY1000" or "RM10.00")
     */
    public static BigDecimal formatCurrency(String currency, String amount) {
        if (currency == null || amount == null) {
            return new BigDecimal(0);
        }

        // Get the number of decimal places for the currency
        int decimalPlaces = CURRENCY_DECIMALS.getOrDefault(currency.toUpperCase(), 2);
        
        try {
            // Parse the amount string to BigDecimal
            BigDecimal bigDecimalAmount = new BigDecimal(amount);
            
            // If the currency has no decimal places, divide by 100
            if (decimalPlaces == 0) {
                return bigDecimalAmount;
            } else {
                // For currencies with decimal places, divide by 100 and format
                BigDecimal formattedAmount = bigDecimalAmount.divide(new BigDecimal("100"), decimalPlaces, RoundingMode.HALF_UP);
                
                return formattedAmount;
            }
        } catch (NumberFormatException e) {
            return new BigDecimal(0);
        }
    }
}
