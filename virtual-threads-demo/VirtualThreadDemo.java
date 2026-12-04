
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

public class VirtualThreadDemo {

    private static final Logger logger = Logger.getLogger(VirtualThreadDemo.class.getName());

    public static void main(String[] args) {

        logger.info("==================================");
        logger.info("  AUTONOMOUS AGENT ORCHESTRATOR");
        logger.info("  Virtual Threads Demonstration");
        logger.info("==================================");

        // Create an executor that uses Virtual Threads
        try (ExecutorService executor =
                     Executors.newVirtualThreadPerTaskExecutor()) {

            // Submit 100 agent tasks
            for (int i = 1; i <= 100; i++) {

                int agentId = i;

                executor.submit(() -> {

                    logger.info(
                        "Agent " + agentId +
                        " started | Virtual Thread: " +
                        Thread.currentThread().isVirtual()
                    );

                    try {
                        // Simulate an I/O operation
                        Thread.sleep(2000);

                        logger.info(
                            "Agent " + agentId +
                            " completed successfully!"
                        );

                    } catch (InterruptedException e) {

                        Thread.currentThread().interrupt();

                        logger.info(
                            "Agent " + agentId + " was interrupted."
                        );
                    }
                });
            }
        }

        logger.info("==================================");
        logger.info("All agent tasks completed!");
        logger.info("==================================");
    }
}
