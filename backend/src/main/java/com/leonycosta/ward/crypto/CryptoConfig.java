package com.leonycosta.ward.crypto;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Base64;

// The master key comes from WARD_MASTER_KEY: 32 random bytes in Base64 (generate with: openssl rand -base64 32).
// Without it, or with the wrong size, Ward does not start: better than starting and being unable to read saved targets.
@Configuration
public class CryptoConfig {

    @Bean
    Encryptor encryptor(@Value("${ward.master-key}") String base64Key) {
        return new Encryptor(Base64.getDecoder().decode(base64Key.trim()));
    }
}
