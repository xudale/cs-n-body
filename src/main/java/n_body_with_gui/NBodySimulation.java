package n_body_with_gui;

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

/** One-step task-based engine, owned exclusively by the background coordinator. */
final class NBodySimulation implements AutoCloseable {
    private static final double DT = 0.001;
    private final List<Body> bodyList = new ArrayList<>();
    private final List<Callable<Void>> velocityTasks = new ArrayList<>();
    private final List<Callable<Void>> positionTasks = new ArrayList<>();
    private final ExecutorService executor;
    private int step;
    private double virtualTime;

    NBodySimulation(int numberOfBodies, int numberOfWorkers) {
        Random random = new Random(System.currentTimeMillis());
        for (int i = 0; i < numberOfBodies; i++) {
            double x = -1.0 + 2.0 * random.nextDouble();
            double y = -1.0 + 2.0 * random.nextDouble();
            double vx = -0.1 + 0.2 * random.nextDouble();
            double vy = -0.1 + 0.2 * random.nextDouble();
            double mass = 1 + random.nextDouble() * 9;
            bodyList.add(new Body(i, new P2d(x, y), new V2d(vx, vy), 0.01, mass));
        }
        int actualNumberOfworkers = Math.min(numberOfWorkers, numberOfBodies);
        for (int i = 0; i < actualNumberOfworkers; i++) {
            int from = i * numberOfBodies / actualNumberOfworkers;
            int to = (i + 1) * numberOfBodies / actualNumberOfworkers;
            velocityTasks.add(() -> {
                for (int j = from; j < to; j++) {
                    Body body = bodyList.get(j);
                    V2d acceleration = body.computeAccelerationBy(bodyList);
                    body.updateVelocity(acceleration, DT);
                }
                return null;
            });
            positionTasks.add(() -> {
                for (int j = from; j < to; j++) {
                    bodyList.get(j).updatePos(DT);
                }
                return null;
            });
        }
        executor = Executors.newFixedThreadPool(actualNumberOfworkers);
    }

    void step() throws InterruptedException, ExecutionException {
        executePhase(velocityTasks);
        executePhase(positionTasks);
        step++;
        virtualTime += DT;
    }

    private void executePhase(List<Callable<Void>> tasks)
            throws InterruptedException, ExecutionException {
        List<Future<Void>> results = executor.invokeAll(tasks);
        for (Future<Void> result : results) {
            result.get();
        }
    }

    SimulationSnapshot snapshot() {
        List<SimulationSnapshot.BodySnapshot> snapBodyList = new ArrayList<>(bodyList.size());
        for (Body body : bodyList) {
            snapBodyList.add(new SimulationSnapshot.BodySnapshot(
                    body.getPos().getX(), body.getPos().getY(), body.getRadius()));
        }
        return new SimulationSnapshot(snapBodyList, step, virtualTime);
    }

    @Override
    public void close() {
        executor.close();
    }
}
