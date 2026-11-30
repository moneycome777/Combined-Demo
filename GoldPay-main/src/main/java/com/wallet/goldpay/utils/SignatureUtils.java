package com.wallet.goldpay.utils;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
@Component
public class SignatureUtils {
    private static final String SIGNATURE_ALGORITHM = "SHA256withRSA";
    @Value("${alipay.client.id}")
    private String clientId;

    @Value("${alipay.private.key}")
    private String privateKey = "-----BEGIN PRIVATE KEY-----\nMIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQCmH1BzT5/Tw3jN\n6REVWAhEwz1rPd1SsrMJO0WLVdmIikVBaCwR+Y1QBl6vP/0G2p26HE/gTYtqEqbk\n/uF29E/41vWlX5/1VQ6LOaD1a1vS+Fopf60pF3lQ7fEV4elBJl97q/GwvsxVgnpO\nvu4qD393HVoVXw6+zinkYEAWADVR9tst+y7Kugc4GTCe9XHHO3nngvOcxTzlMqD/\njobm/UA7CnPm8ivQUz/lQtTWIMFdvGrR7RJm+ewETR0dxzrQWb0YSvBHKykPy5qr\no3u5ht7t5ZRuisQ1+RgFeIjoykqxLjZ4bS1OFVlhIICcjGdyZ0dOzC9pr0gp8tbQ\nLg7tWtn7AgMBAAECggEACIT4mkFOIA0ZR+4Y+zA9lFEy+Cn/DLuvZNzOTzwC4Pa+\nYIFYKT/UGHOLLY+piU1y41WKXyV67eCxAHN12qTi6Q8VH/sMeAd5rHgzIgL0fZhQ\n/2nV1pKmnRjm0Ul5reaq5OvHhFn0nroHTbyK+Es9LT2rHgd2+SAXk+e/waEXGvHp\nd1Xfd6jmxS3jDO9flYj1oZn8o7qQBB2AXHCS8CE8v5oDCo21XSg3na6BJaeO4Q2X\nwNnZzYBi1OTcBOIK1fl1T7G1oQV/PePMjpG5sPq021EA3YFMa/KkVCfOCbPNgwqK\nT5ARA0roc5x0d6A5iE9ze8jycJI1xQwO/5Bj8ybAcQKBgQD5tIXXGe+PfHxJ2sC4\nT/FA6Z/ZY3au48NzG1JBhjAAtXLHyV1n43VNMcXT82hOLcDgMQjrLcR1KGR78Bgv\nSyVxWOR+ZMUKLQYh50BoHwNxC1F9sEr8nc3fXWQAtdSvsaxEtiz4M3CUhANc8zdE\nGI4dDQJ7M3lk6WrwQRXucZBdeQKBgQCqT2NOSAg1APOjmZiKejgU/3CHFt0ViF0+\nWShwSH2pe8j65/phJVbX+VMzS+5Ci7qVypXNjBCmXcxgwpZP13Fv1u83tnDDm3mm\nl5QvWeSOQTCGD8/4jTIhq1hiABdoW74qkncBIVo4Xukv15cC3NuxvdUcrK2Y+Ag9\na0QJXQq6EwKBgQCYTYBY64vPg8k3LsLfaHso8ZY6/My17VwYCDEKoDMFK6b/rpVX\nOUghtlsIZO1YydVbqOzcrQSnxORNJ+tIZVhII0Tyxrnb9AxKf4csOsZZm+Kve+iw\n3ftk4syNFlrMct0057zUAmQHYeG/PuWVljiQBZBe3s2LPEeqlLgwwHmiWQKBgEnW\nI0qkBhLct8Rc6fpXZIsN975Jlk4okaxfQR30/64EAa1t92o4ov79lCmwKLrnE1yv\nuOSlbe6CygHFOx+gWwjO2WWBDkBv3nzwSImC4okeECh/IH400OAyBh5uxbcz1y1j\n1H5D9HZuB5D7Wfgewoy7rXJCFv0zw3bFU3jvwp/LAoGAbpt0yrDM4RpjDI6FXI3N\nqjNpM591xaAOlDoJ62N4830GjfA5OaAE0AEGki0cAvq4lL7PlMYrkto68oL/5fEy\n4fMNlXyo8a3NpJLcDg0jvC8d168IUO471PLdP2pLBqSTDlJdgbCjs21chE1rglEW\nB0bIjlnpV3ZmQinDnxIcwrA=\n-----END PRIVATE KEY-----";



    @Value("${alipay.api.url}")
    private String apiUrl = "https://open-sea-global.alipayplus.com";

    private static final Logger logger = LoggerFactory.getLogger(SignatureUtils.class);


    /**
     * Builds the value that goes into the {@code Signature} header. The Base64
     * result is URL-encoded on purpose: Alipay+ URL-decodes the header before
     * verifying, so raw Base64 fails with "OpenapiV2签名字段异常" as soon as it
     * contains {@code +}, {@code /} or {@code =}. This applies to both the
     * requests we send to A+ and the signed responses we return to it.
     */
    public String generateSignature(String method, String path, String requestTime, String body) throws Exception {
        try {
            // Never log the key, the string-to-sign or the signature itself:
            // the first two contain the credential that signs every request.
            logger.debug("Generating signature for {} {} at {}", method, path, requestTime);

            // Prepare string to sign
            String stringToSign = method + " " + path + "\n" + 
                clientId + "." + requestTime + "." + body;

            // Load private key
            String privateKeyPEM = privateKey
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
            
            byte[] privateKeyBytes = Base64.getDecoder().decode(privateKeyPEM);
            PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(privateKeyBytes);
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            PrivateKey key = keyFactory.generatePrivate(keySpec);

            // Sign the string
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(key);
            signature.update(stringToSign.getBytes(StandardCharsets.UTF_8));
            byte[] signedBytes = signature.sign();
            String signedString = Base64.getEncoder().encodeToString(signedBytes);
            String encodedString = URLEncoder.encode(signedString, "UTF-8");

            // Return base64 encoded signature
            logger.debug("Signature generated ({} chars)", encodedString.length());
            return encodedString;
        } catch (Exception e) {
            logger.error("Error generating signature: " + e.getMessage(), e);
            throw e;
        }
    }

    /**
     * Verifies the signature of data using the public key
     * @param data The original data
     * @param signatureBase64 The Base64 encoded signature
     * @param publicKeyBase64 The Base64 encoded public key
     * @return true if signature is valid, false otherwise
     */
    public boolean verify(String data, String signatureBase64, String publicKeyBase64) throws Exception {
        byte[] publicKeyBytes = Base64.getDecoder().decode(publicKeyBase64);
        X509EncodedKeySpec keySpec = new X509EncodedKeySpec(publicKeyBytes);
        KeyFactory keyFactory = KeyFactory.getInstance("RSA");
        PublicKey publicKey = keyFactory.generatePublic(keySpec);

        byte[] signatureBytes = Base64.getDecoder().decode(signatureBase64);

        Signature signature = Signature.getInstance(SIGNATURE_ALGORITHM);
        signature.initVerify(publicKey);
        signature.update(data.getBytes());

        return signature.verify(signatureBytes);
    }

}
