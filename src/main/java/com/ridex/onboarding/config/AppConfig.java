package com.ridex.onboarding.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ridex.onboarding.application.BackgroundCheckPort;
import com.ridex.onboarding.application.DocumentExpiryService;
import com.ridex.onboarding.application.DriverRepository;
import com.ridex.onboarding.application.EventPublisher;
import com.ridex.onboarding.application.FunnelMetricsService;
import com.ridex.onboarding.application.NotificationPort;
import com.ridex.onboarding.application.OnboardingService;
import com.ridex.onboarding.application.StatusNotifier;
import com.ridex.onboarding.application.ai.AiAssistantPort;
import com.ridex.onboarding.application.ai.DriverCopilotService;
import com.ridex.onboarding.application.ai.FixedWindowRateLimiter;
import com.ridex.onboarding.application.ai.ReviewAssistantService;
import com.ridex.onboarding.application.ai.RiskAssessor;
import com.ridex.onboarding.application.auth.AccountRepository;
import com.ridex.onboarding.application.auth.AuthService;
import com.ridex.onboarding.domain.DefaultDocumentRequirementPolicy;
import com.ridex.onboarding.domain.DocumentRequirementPolicy;
import com.ridex.onboarding.domain.DocumentValidator;
import com.ridex.onboarding.domain.ExpiryDocumentValidator;
import com.ridex.onboarding.domain.FileRefDocumentValidator;
import com.ridex.onboarding.infrastructure.CircuitBreaker;
import com.ridex.onboarding.infrastructure.ClaudeAiAdapter;
import com.ridex.onboarding.infrastructure.DocumentStorageService;
import com.ridex.onboarding.infrastructure.ExpiryScanScheduler;
import com.ridex.onboarding.infrastructure.InMemoryDriverRepository;
import com.ridex.onboarding.infrastructure.JdbcAccountRepository;
import com.ridex.onboarding.infrastructure.LoggingNotificationAdapter;
import com.ridex.onboarding.infrastructure.MockBackgroundCheckAdapter;
import com.ridex.onboarding.infrastructure.NoopAiAdapter;
import com.ridex.onboarding.infrastructure.OpenAiCompatibleAiAdapter;
import com.ridex.onboarding.infrastructure.SpringEventPublisher;
import com.ridex.onboarding.infrastructure.StatusNotificationListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.List;

/** The only place where ports are bound to adapters. */
@Configuration
@EnableScheduling
public class AppConfig {

    @Bean
    Clock clock() {
        return Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    /** Default storage. The "postgres" profile swaps in the JDBC adapter (see PostgresConfig). */
    @Bean
    @Profile("!postgres")
    DriverRepository inMemoryDriverRepository() {
        return new InMemoryDriverRepository();
    }

    @Bean
    BackgroundCheckPort backgroundCheckPort() {
        return new MockBackgroundCheckAdapter();
    }

    @Bean
    NotificationPort notificationPort() {
        return new LoggingNotificationAdapter();
    }

    @Bean
    EventPublisher eventPublisher(ApplicationEventPublisher publisher) {
        return new SpringEventPublisher(publisher);
    }

    @Bean
    DocumentRequirementPolicy documentRequirementPolicy() {
        return new DefaultDocumentRequirementPolicy();
    }

    // One bean per validator: Spring collects them into the List injected below.
    @Bean
    DocumentValidator fileRefDocumentValidator() {
        return new FileRefDocumentValidator();
    }

    @Bean
    DocumentValidator expiryDocumentValidator() {
        return new ExpiryDocumentValidator();
    }

    @Bean
    OnboardingService onboardingService(DriverRepository repository, BackgroundCheckPort backgroundCheck,
                                        EventPublisher events, DocumentRequirementPolicy policy,
                                        List<DocumentValidator> validators, Clock clock) {
        return new OnboardingService(repository, backgroundCheck, events, policy, validators, clock);
    }

    @Bean
    StatusNotifier statusNotifier(DriverRepository repository, NotificationPort notifications) {
        return new StatusNotifier(repository, notifications);
    }

    @Bean
    StatusNotificationListener statusNotificationListener(StatusNotifier notifier) {
        return new StatusNotificationListener(notifier);
    }

    @Bean
    @Profile("!postgres")
    AccountRepository h2AccountRepository(
            @Value("${onboarding.auth.db-url:jdbc:h2:file:./data/auth;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE}") String dbUrl) {
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(dbUrl);
        ds.setUsername("sa");
        ds.setPassword("");
        ds.setDriverClassName("org.h2.Driver");
        JdbcAccountRepository repo = new JdbcAccountRepository(new JdbcTemplate(ds));
        repo.initSchema();
        return repo;
    }

    @Bean
    AuthService authService(AccountRepository accounts, DriverRepository drivers, Clock clock) {
        return new AuthService(accounts, drivers, clock);
    }

    // ------------------------------------------------------------------ AI assistance

    /** provider=none (default) keeps everything rule-based; requesty/claude adds model-written text with fallback. */
    @Bean
    AiAssistantPort aiAssistantPort(ObjectMapper mapper, Clock clock,
                                    @Value("${onboarding.ai.provider:none}") String provider,
                                    @Value("${onboarding.ai.base-url:https://router.requesty.ai/v1}") String baseUrl,
                                    @Value("${onboarding.ai.api-key:}") String apiKey,
                                    @Value("${onboarding.ai.model:openai/gpt-4o-mini}") String model) {
        if ("requesty".equalsIgnoreCase(provider) || "openai".equalsIgnoreCase(provider)) {
            if (apiKey.isBlank()) {
                throw new IllegalStateException("onboarding.ai.provider=" + provider + " requires onboarding.ai.api-key");
            }
            return new OpenAiCompatibleAiAdapter(mapper, baseUrl, apiKey, model, Duration.ofSeconds(8),
                    new CircuitBreaker(3, Duration.ofMinutes(1), clock));
        }
        if ("claude".equalsIgnoreCase(provider)) {
            if (apiKey.isBlank()) {
                throw new IllegalStateException("onboarding.ai.provider=claude requires ANTHROPIC_API_KEY to be set");
            }
            return new ClaudeAiAdapter(mapper, apiKey, model, Duration.ofSeconds(8),
                    new CircuitBreaker(3, Duration.ofMinutes(1), clock));
        }
        return new NoopAiAdapter();
    }

    @Bean
    RiskAssessor riskAssessor() {
        return new RiskAssessor();
    }

    @Bean
    ReviewAssistantService reviewAssistantService(DriverRepository repository, RiskAssessor assessor,
                                                  AiAssistantPort ai, Clock clock) {
        return new ReviewAssistantService(repository, assessor, ai, clock);
    }

    @Bean
    DriverCopilotService driverCopilotService(OnboardingService onboarding, AiAssistantPort ai, Clock clock) {
        return new DriverCopilotService(onboarding, ai, new FixedWindowRateLimiter(10, Duration.ofMinutes(1), clock));
    }

    // ------------------------------------------------------------------ operations

    @Bean
    DocumentStorageService documentStorageService(
            @Value("${onboarding.storage.dir:./data/uploads}") String uploadDir) {
        return new DocumentStorageService(Path.of(uploadDir));
    }

    @Bean
    DocumentExpiryService documentExpiryService(DriverRepository repository, NotificationPort notifications,
                                                EventPublisher events, Clock clock) {
        return new DocumentExpiryService(repository, notifications, events, clock);
    }

    @Bean
    FunnelMetricsService funnelMetricsService(DriverRepository repository, Clock clock) {
        return new FunnelMetricsService(repository, clock);
    }

    @Bean
    @ConditionalOnProperty(name = "onboarding.expiry-scan.enabled", havingValue = "true", matchIfMissing = true)
    ExpiryScanScheduler expiryScanScheduler(DocumentExpiryService service) {
        return new ExpiryScanScheduler(service);
    }
}
