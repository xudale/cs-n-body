package n_body_platform;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import shared.Body;
import shared.P2d;
import shared.V2d;

public final class NBodySimulation {
    private static final double DT = 0.001;
    private final int numberOfWorkers;
    private List<Body> bodies;

    public NBodySimulation(int numberOfWorkers) {
        this.numberOfWorkers = numberOfWorkers;
    }

    /** Copies the input so callers cannot mutate the simulation through it. */
    public synchronized void init(List<Body> initialBodies) {
        bodies = copyBodies(initialBodies);
    }

    public synchronized void initRandom(int numberOfBodies) {
        Random random = new Random(System.currentTimeMillis());
        List<Body> initialBodies = new ArrayList<>();
        for (int i = 0; i < numberOfBodies; i++) {
            double x = -1.0 + 2.0 * random.nextDouble();
            double y = -1.0 + 2.0 * random.nextDouble();
            double vx = -0.1 + 0.2 * random.nextDouble();
            double vy = -0.1 + 0.2 * random.nextDouble();
            double mass = 1 + random.nextDouble() * 9;
            initialBodies.add(new Body(i, new P2d(x, y), new V2d(vx, vy), 0.01, mass));
        }
        init(initialBodies);
    }

    /** Runs M steps and returns only after all workers terminate. */
    public synchronized void execute(int numberOfSteps) throws InterruptedException {
        SimulationBarrier barrier = new SimulationBarrier(numberOfWorkers);
        List<SimulationWorker> workerList = new ArrayList<>();
        for (int i = 0; i < numberOfWorkers; i++) {
            int from = i * bodies.size() / numberOfWorkers;
            int to = (i + 1) * bodies.size() / numberOfWorkers;
            workerList.add(new SimulationWorker(i, bodies, from, to,
                    numberOfSteps, DT, barrier));
        }

        for (SimulationWorker worker : workerList) {
            worker.start();
        }
       
        for (SimulationWorker worker : workerList) {
            worker.join();
        }
    }

    public synchronized int getNumBodies() {
        return bodies.size();
    }

    /** A detached snapshot, available after execute() completes. */
    public synchronized List<Body> getBodiesSnapshot() {
        return List.copyOf(copyBodies(bodies));
    }

    private static List<Body> copyBodies(List<Body> source) {
        List<Body> copy = new ArrayList<>(source.size());
        for (Body body : source) {
            copy.add(new Body(body.getId(),
                    new P2d(body.getPos().getX(), body.getPos().getY()),
                    new V2d(body.getVel()), body.getRadius(), body.getMass()));
        }
        return copy;
    }
}
