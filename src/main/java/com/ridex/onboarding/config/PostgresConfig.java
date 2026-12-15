package com.ridex.onboarding.config;

import com.ridex.onboarding.application.DriverRepository;
import com.ridex.onboarding.application.auth.AccountRepository;
import com.ridex.onboarding.infrastructure.AesGcmFieldEncryptor;
import com.ridex.onboarding.infrastructure.FieldEncryptor;
import com.ridex.onboarding.infrastructure.JdbcAccountRepository;
import com.ridex.onboarding.infrastructure.JdbcDriverRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Active only with --spring.profiles.active=postgres. Flyway creates the schema on startup. */
@Configuration
@Profile("postgres")
public class PostgresConfig {

    @Bean
    FieldEncryptor fieldEncryptor(@Value("${onboarding.pii-key:}") String base64Key) {
        return AesGcmFieldEncryptor.fromBase64(base64Key);   // fails fast if the key is missing or malformed
    }

    @Bean
    DriverRepository jdbcDriverRepository(JdbcTemplate jdbcTemplate, PlatformTransactionManager txManager,
                                          FieldEncryptor encryptor) {
        return new JdbcDriverRepository(jdbcTemplate, txManager, encryptor);
    }

    @Bean
    AccountRepository jdbcAccountRepository(JdbcTemplate jdbcTemplate) {
        return new JdbcAccountRepository(jdbcTemplate);
    }
}
