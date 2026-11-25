package com.vigo_be.modules.interaction.service;

import java.time.Instant;
import java.util.List;
import com.vigo_be.modules.interaction.model.Vote;
import com.vigo_be.modules.interaction.repository.VoteRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class VoteExpiryJob {
    private final VoteRepository votes;
    private final VoteLifecycleService lifecycle;

    @Scheduled(fixedDelayString = "${app.vote.expiry-scan-ms:10000}", scheduler = "voteExpiryScheduler")
    public void closeExpiredRounds() {
        List<Vote> expired = votes.findTop50ByStatusAndResolutionStateAndExpiresAtLessThanEqualOrderByExpiresAtAsc(
                Vote.VoteStatus.OPEN, Vote.ResolutionState.PENDING, Instant.now());
        for (Vote vote : expired) {
            try {
                lifecycle.expire(vote.getTripId(), vote.getId());
            } catch (RuntimeException exception) {
                // Retry on a later scan. Never log a token, payload or database connection string.
                log.warn("Could not resolve expired vote {} ({})", vote.getId(), exception.getClass().getSimpleName());
            }
        }
    }

    @Configuration
    static class SchedulingConfiguration {
        @Bean("voteExpiryScheduler")
        ThreadPoolTaskScheduler scheduler() {
            ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
            scheduler.setPoolSize(1);
            scheduler.setThreadNamePrefix("vote-expiry-");
            return scheduler;
        }
    }
}
