
package com.zaalima.orchestrator.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Service
public class AgentTaskService {

    private static final Logger logger =
            LoggerFactory.getLogger(AgentTaskService.class);

    private static final int LOG_LIMIT = 10;
    private static final int TASK_DELAY_MS = 2000;
    private static final int MAX_AGENT_COUNT = 10000;
    private static final int TIMEOUT_SECONDS = 30;

    private final ExecutorService agentExecutor;

    public AgentTaskService(ExecutorService agentExecutor) {
        this.agentExecutor = agentExecutor;
    }

    public List<String> executeAgents(int count) {

        if (count <= 0 || count > MAX_AGENT_COUNT) {
            throw new IllegalArgumentException(
                    "Agent count must be between 1 and " + MAX_AGENT_COUNT
            );
        }

        List<Callable<String>> tasks = new ArrayList<>();

        for (int i = 1; i <= count; i++) {

            final int agentId = i;

            tasks.add(() -> {

                if (agentId <= LOG_LIMIT) {
                    logger.info(
                            "Agent {} started on {}",
                            agentId,
                            Thread.currentThread()
                    );
                }

                try {
                    Thread.sleep(TASK_DELAY_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw e;
                }

                return "Agent " + agentId +
                        " completed successfully | Virtual Thread: " +
                        Thread.currentThread().isVirtual();
            });
        }

        try {
            List<Future<String>> futures =
                    agentExecutor.invokeAll(
                            tasks,
                            TIMEOUT_SECONDS,
                            TimeUnit.SECONDS
                    );

            List<String> results = new ArrayList<>();

            for (Future<String> future : futures) {
                if (future.isCancelled()) {
                    throw new TimeoutException(
                            "Agent execution exceeded the time limit"
                    );
                }

                results.add(future.get());
            }

            logger.info("Successfully executed {} agents", count);

            return results;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "Agent execution was interrupted", e
            );
        } catch (ExecutionException | CancellationException | TimeoutException e) {
            throw new IllegalStateException(
                    "Agent execution failed or timed out", e
            );
        }
    }
}
