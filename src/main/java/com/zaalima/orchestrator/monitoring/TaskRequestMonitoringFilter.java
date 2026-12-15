package com.zaalima.orchestrator.monitoring;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Measures every call to /api/tasks/** (count, status, duration, concurrency) without touching the
 * controller or the routing code. If no ExecutionMonitor exists (for example in a web-layer test slice)
 * the filter does nothing.
 */
@Component
public class TaskRequestMonitoringFilter extends OncePerRequestFilter {

    private final ObjectProvider<ExecutionMonitor> monitorProvider;

    public TaskRequestMonitoringFilter(ObjectProvider<ExecutionMonitor> monitorProvider) {
        this.monitorProvider = monitorProvider;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path == null || !path.startsWith("/api/tasks/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        ExecutionMonitor monitor = monitorProvider.getIfAvailable();
        if (monitor == null) {
            chain.doFilter(request, response);
            return;
        }

        long start = System.nanoTime();
        monitor.requestStarted();
        int status = 500; // stays 500 if the chain throws
        try {
            chain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            monitor.requestFinished(status, System.nanoTime() - start);
        }
    }
}
