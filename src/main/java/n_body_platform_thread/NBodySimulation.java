package n_body_platform_thread;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import shared.Body;
import shared.P2d;
import shared.V2d;

public final class NBodySimulation {
    private static final double DT = 0.001;
    private final int numberOfWorkers;
    private List<Body> bodyList;

    public NBodySimulation(int numberOfWorkers) {
        this.numberOfWorkers = numberOfWorkers;
        this.bodyList = new ArrayList<>();
    }

    public void initRandom(int numberOfBodies) {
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

    public void execute(int numberOfSteps) throws InterruptedException {
        SimulationBarrier barrier = new SimulationBarrier(numberOfWorkers);
        List<SimulationWorker> workerList = new ArrayList<>();
        for (int i = 0; i < numberOfWorkers; i++) {
            int from = i * bodyList.size() / numberOfWorkers;
            int to = (i + 1) * bodyList.size() / numberOfWorkers;
            workerList.add(new SimulationWorker(i, bodyList, from, to,
                    numberOfSteps, DT, barrier));
        }

        for (SimulationWorker worker : workerList) {
            worker.start();
        }
       
        for (SimulationWorker worker : workerList) {
            worker.join();
        }
    }
}
