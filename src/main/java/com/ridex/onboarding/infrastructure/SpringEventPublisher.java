package com.ridex.onboarding.infrastructure;

import com.ridex.onboarding.application.EventPublisher;
import com.ridex.onboarding.domain.DomainEvent;
import org.springframework.context.ApplicationEventPublisher;

/** Publishes domain events in-process. Replace with an outbox + broker for cross-service delivery. */
public class SpringEventPublisher implements EventPublisher {
    private final ApplicationEventPublisher delegate;

    public SpringEventPublisher(ApplicationEventPublisher delegate) {
        this.delegate = delegate;
    }

    @Override
    public void publish(DomainEvent event) {
        delegate.publishEvent(event);
    }
}
