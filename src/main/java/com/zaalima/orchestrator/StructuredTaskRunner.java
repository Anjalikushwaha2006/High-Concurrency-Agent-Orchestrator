package com.zaalima.orchestrator;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Subtask;

import org.springframework.stereotype.Service;

@Service
public class StructuredTaskRunner {

    /** Runs all tasks in parallel. Any failure or timeout cancels the rest. */
    public <T> List<T> runAll(List<Callable<T>> tasks, Duration timeout) throws Exception {
        try (var scope = new StructuredTaskScope.ShutdownOnFailure()) {
            List<Subtask<T>> subtasks = tasks.stream().map(scope::fork).toList();
            scope.joinUntil(Instant.now().plus(timeout));
            scope.throwIfFailed();
            return subtasks.stream().map(Subtask::get).toList();
        }
    }

    /** Returns the first successful result, cancels the others. */
    public <T> T runFirst(List<Callable<T>> tasks, Duration timeout) throws Exception {
        try (var scope = new StructuredTaskScope.ShutdownOnSuccess<T>()) {
            tasks.forEach(scope::fork);
            scope.joinUntil(Instant.now().plus(timeout));
            return scope.result();
        }
    }
}