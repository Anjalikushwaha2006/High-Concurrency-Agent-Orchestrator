
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class VirtualThreadDemo {

    public static void main(String[] args) {

        System.out.println("==================================");
        System.out.println("  AUTONOMOUS AGENT ORCHESTRATOR");
        System.out.println("  Virtual Threads Demonstration");
        System.out.println("==================================");

        // Create an executor that uses Virtual Threads
        try (ExecutorService executor =
                     Executors.newVirtualThreadPerTaskExecutor()) {

            // Submit 10 agent tasks
            for (int i = 1; i <= 100; i++) {

                int agentId = i;

                executor.submit(() -> {

                    System.out.println(
                        "Agent " + agentId +
                        " started | Virtual Thread: " +
                        Thread.currentThread().isVirtual()
                    );

                    try {
                        // Simulate an I/O operation
                        Thread.sleep(2000);

                        System.out.println(
                            "Agent " + agentId +
                            " completed successfully!"
                        );

                    } catch (InterruptedException e) {

                        Thread.currentThread().interrupt();

                        System.out.println(
                            "Agent " + agentId + " was interrupted."
                        );
                    }
                });
            }
        }

        System.out.println("==================================");
        System.out.println("All agent tasks completed!");
        System.out.println("==================================");
    }
}
