package com.fit.fitnessapp.job.application.service;

import com.fit.fitnessapp.job.DurableJobClaim;
import com.fit.fitnessapp.job.DurableJobExecutor;
import com.fit.fitnessapp.job.DurableJobUseCase;
import com.fit.fitnessapp.job.JobFailure;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Claims one fresh row immediately before each execution. */
@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "app.jobs.worker.enabled", havingValue = "true", matchIfMissing = true)
public class DurableJobWorker {

    private static final Logger log = LoggerFactory.getLogger(DurableJobWorker.class);
    private static final Duration LEASE = Duration.ofMinutes(15);
    private final DurableJobUseCase durableJobUseCase;
    private final List<DurableJobExecutor> executors;
    private final DurableJobLeaseHeartbeat leaseHeartbeat;
    private final String owner;
    @org.springframework.beans.factory.annotation.Value("${app.jobs.worker.allowed-types:}")
    private String allowedTypes = "";
    @org.springframework.beans.factory.annotation.Value("${app.jobs.worker.lease-millis:900000}")
    private long leaseMillis = 900000;

    public DurableJobWorker(DurableJobUseCase durableJobUseCase, List<DurableJobExecutor> executors) {
        this(durableJobUseCase, executors, DurableJobLeaseHeartbeat.noop());
    }

    @Autowired
    public DurableJobWorker(
            DurableJobUseCase durableJobUseCase,
            List<DurableJobExecutor> executors,
            DurableJobLeaseHeartbeat leaseHeartbeat) {
        this.durableJobUseCase = durableJobUseCase;
        this.executors = executors;
        this.leaseHeartbeat = leaseHeartbeat;
        this.owner = "worker-" + UUID.randomUUID();
    }

    @Scheduled(fixedDelayString = "${app.jobs.worker.interval-millis:60000}")
    public void processDurableJobs() {
        var types=java.util.Arrays.stream(allowedTypes.split(",")).map(String::trim).filter(s->!s.isEmpty()).collect(java.util.stream.Collectors.toSet());
        if(types.isEmpty())durableJobUseCase.recoverExpiredJobs();else durableJobUseCase.recoverExpiredJobs(types);
        executors.forEach(DurableJobExecutor::afterRecovery);
        while (true) {
            Optional<DurableJobClaim> claim = types.isEmpty()?durableJobUseCase.claimNext(owner, Duration.ofMillis(leaseMillis))
                    :durableJobUseCase.claimNext(owner, Duration.ofMillis(leaseMillis),types);
            if (claim.isEmpty()) {
                return;
            }
            executeClaim(claim.get());
        }
    }

    private void executeClaim(DurableJobClaim claim) {
        DurableJobExecutor executor = executors.stream()
                .filter(candidate -> candidate.supports(claim.job().jobType()))
                .findFirst()
                .orElse(null);
        if (executor == null) {
            durableJobUseCase.skipJob(claim, JobFailure.NO_EXECUTOR);
            return;
        }

        try (DurableJobLeaseHeartbeat.Registration ignored = leaseHeartbeat.track(claim, Duration.ofMillis(leaseMillis))) {
            try {
                executor.executeClaim(claim);
                boolean terminalChat="CHAT_TURN".equals(claim.job().jobType()) && durableJobUseCase.getJob(claim.jobId())
                        .map(job->job.status()!=com.fit.fitnessapp.job.JobStatus.RUNNING).orElse(true);
                if (!terminalChat && !durableJobUseCase.completeJob(claim)) {
                    log.warn("Durable job completion rejected reasonCode=FENCE_REJECTED");
                }
            } catch (Exception failure) {
                JobFailure safeFailure = JobFailure.from(failure);
                log.warn("Durable job execution failed reasonCode={}", safeFailure.code());
                if (!durableJobUseCase.failJob(claim, safeFailure)) {
                    log.warn("Durable job failure rejected reasonCode=FENCE_REJECTED");
                }
            }
        }
    }
}
