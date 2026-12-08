package n_body_task_based;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import shared.Body;
import shared.P2d;
import shared.V2d;

public final class NBodySimulation {
    private static final double DT = 0.001;
    private final int numberOfWorkers;
    private final List<Body> bodyList = new ArrayList<>();

    public NBodySimulation(int numberOfWorkers) {
        this.numberOfWorkers = numberOfWorkers;
    }

    // Initialization and execution are serialized on this simulation instance.
    public synchronized void initRandom(int numberOfBodies) {
        Random random = new Random(System.currentTimeMillis());
        for (int i = 0; i < numberOfBodies; i++) {
            double x = -1.0 + 2.0 * random.nextDouble();
            double y = -1.0 + 2.0 * random.nextDouble();
            double vx = -0.1 + 0.2 * random.nextDouble();
            double vy = -0.1 + 0.2 * random.nextDouble();
            double mass = 1 + random.nextDouble() * 9;
            bodyList.add(new Body(i, new P2d(x, y), new V2d(vx, vy), 0.01, mass));
        }
    }

    public synchronized void execute(int numberOfSteps)
            throws InterruptedException, ExecutionException {
        List<Callable<Void>> velocityTaskList = new ArrayList<>();
        List<Callable<Void>> positionTaskList = new ArrayList<>();
        for (int i = 0; i < numberOfWorkers; i++) {
            int from = i * bodyList.size() / numberOfWorkers;
            int to = (i + 1) * bodyList.size() / numberOfWorkers;
            velocityTaskList.add(new UpdateVelocitiesTask(bodyList, from, to, DT));
            positionTaskList.add(new UpdatePositionsTask(bodyList, from, to, DT));
        }

        try (ExecutorService executor = Executors.newFixedThreadPool(numberOfWorkers)) {
            try {
                for (int i = 0; i < numberOfSteps; i++) {
                    List<Future<Void>> velocityResults = executor.invokeAll(velocityTaskList);
                    for (Future<Void> result : velocityResults) {
                        result.get();
                    }
                    List<Future<Void>> positionResults = executor.invokeAll(positionTaskList);
                    for (Future<Void> result : positionResults) {
                        result.get();
                    }
                }
            } catch (Exception ex) {
                executor.shutdownNow();
                throw ex;
            }
        }
    }
}
