package com.ridex.onboarding.application;

import com.ridex.onboarding.domain.DomainEvent;

public interface EventPublisher {
    void publish(DomainEvent event);
}
