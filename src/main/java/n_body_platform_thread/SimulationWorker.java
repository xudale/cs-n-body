package n_body_platform_thread;

import java.util.List;
import shared.Body;
import shared.InfiniteForceException;
import shared.V2d;

class SimulationWorker extends Thread {
    private final List<Body> bodyList;
    private final int from;
    private final int to;
    private final long numberOfSteps;
    private final double dt;
    private final SimulationBarrier barrier;

    SimulationWorker(int id, List<Body> bodyList, int from, int to,
                     long numberOfSteps, double dt, SimulationBarrier barrier) {
        super("n-body-worker-" + id);
        this.bodyList = bodyList;
        this.from = from;
        this.to = to;
        this.numberOfSteps = numberOfSteps;
        this.dt = dt;
        this.barrier = barrier;
    }

    @Override
    public void run() {
        try {
            for (long step = 0; step < numberOfSteps; step++) {
                updateVelocities();
                // No position may change until every force calculation is finished.
                barrier.await();
                for (int i = from; i < to; i++) {
                    bodyList.get(i).updatePos(dt);
                }
                // Next step must see every body's updated position.
                barrier.await();
            }
        } catch (Exception ex) {
            System.err.println("Worker " + Thread.currentThread().getName() + " failed: " + ex);
        }
    }

    private void updateVelocities() throws InterruptedException {
        for (int i = from; i < to; i++) {
            Body body = bodyList.get(i);
            V2d totalForce = new V2d(0, 0);
            for (Body other : bodyList) {
                if (!body.equals(other)) {
                    try {
                        totalForce.sum(body.computeGForceBy(other));
                    } catch (InfiniteForceException ex) {
                        System.err.println("Ignoring infinite force between " + body + " and " + other);
                    }
                }
            }
            V2d acceleration = new V2d(totalForce).scalarMul(1.0 / body.getMass());
            body.updateVelocity(acceleration, dt);
        }
    }
}
