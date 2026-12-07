package com.thoughtcomber.config;

import com.thoughtcomber.core.ConversationService;
import com.thoughtcomber.core.CrisisDetector;
import com.thoughtcomber.core.EmotionDetector;
import com.thoughtcomber.core.InMemorySessionStore;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the plain-Java core classes into Spring. The core itself has no Spring dependency. */
@Configuration
public class AppConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    EmotionDetector emotionDetector() {
        return new EmotionDetector();
    }

    @Bean
    CrisisDetector crisisDetector() {
        return new CrisisDetector();
    }

    @Bean
    InMemorySessionStore sessionStore(
            Clock clock,
            @Value("${thoughtcomber.session-ttl-minutes:60}") long ttlMinutes,
            @Value("${thoughtcomber.max-sessions:1000}") int maxSessions) {
        return new InMemorySessionStore(clock, Duration.ofMinutes(ttlMinutes), maxSessions);
    }

    @Bean
    ConversationService conversationService(
            EmotionDetector emotions, CrisisDetector crisis, InMemorySessionStore store) {
        return new ConversationService(emotions, crisis, store);
    }
}
