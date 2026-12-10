package com.claims.backend.events;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Creates {@code claims.events} if it doesn't exist. Keyed by claim id, so a claim's events share a partition. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty(name = "claims.events.enabled", matchIfMissing = true)
public class ClaimEventsTopicConfig {

    @Bean
    NewTopic claimEventsTopic(@Value("${claims.events.topic}") String topic,
                              @Value("${claims.events.partitions:3}") int partitions) {
        return TopicBuilder.name(topic).partitions(partitions).replicas(1).build();
    }
}
