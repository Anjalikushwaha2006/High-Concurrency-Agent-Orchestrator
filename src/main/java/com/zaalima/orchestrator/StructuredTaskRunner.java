package com.zaalima.orchestrator;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;

import org.springframework.stereotype.Service;

@Service
public class StructuredTaskRunner {

    /** Runs all tasks in parallel. Any failure or timeout cancels the rest. */
    public <T> List<T> runAll(List<Callable<T>> tasks, Duration timeout) throws Exception {
        try (var scope = StructuredTaskScope.open(
                Joiner.<T>awaitAllSuccessfulOrThrow(),
                cfg -> cfg.withTimeout(timeout))) {

            List<Subtask<T>> subtasks = tasks.stream().map(scope::fork).toList();
            scope.join();
            return subtasks.stream().map(Subtask::get).toList();
        }
    }

    /** Returns the first successful result, cancels the others. */
    public <T> T runFirst(List<Callable<T>> tasks, Duration timeout) throws Exception {
        try (var scope = StructuredTaskScope.open(
                Joiner.<T>anySuccessfulResultOrThrow(),
                cfg -> cfg.withTimeout(timeout))) {

            tasks.forEach(scope::fork);
            return scope.join();
        }
    }
}