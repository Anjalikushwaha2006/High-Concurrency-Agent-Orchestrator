
package com.zaalima.orchestrator.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

@Service
public class AgentTaskService {

    private final ExecutorService agentExecutor;

    public AgentTaskService(ExecutorService agentExecutor) {
        this.agentExecutor = agentExecutor;
    }

    public List<String> executeAgents(int count) {

        List<CompletableFuture<String>> tasks = new ArrayList<>();

        for (int i = 1; i <= count; i++) {

            final int agentId = i;

            CompletableFuture<String> task =
                    CompletableFuture.supplyAsync(() -> {

                        String threadName =
                                Thread.currentThread().toString();

                        System.out.println(
                                "Agent " + agentId +
                                " started on " + threadName
                        );

                        try {
                            Thread.sleep(2000);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new RuntimeException(e);
                        }

                        return "Agent " + agentId +
                                " completed successfully | Virtual Thread: " +
                                Thread.currentThread().isVirtual();

                    }, agentExecutor);

            tasks.add(task);
        }

        return tasks.stream()
                .map(CompletableFuture::join)
                .toList();
    }
}
