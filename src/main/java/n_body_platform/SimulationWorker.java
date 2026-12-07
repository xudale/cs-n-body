package n_body_platform;

import java.util.List;
import shared.Body;
import shared.InfiniteForceException;
import shared.V2d;

final class SimulationWorker extends Thread {
    private final List<Body> bodies;
    private final int from;
    private final int to;
    private final long numberOfSteps;
    private final double dt;
    private final SimulationBarrier barrier;

    SimulationWorker(int id, List<Body> bodies, int from, int to,
                     long numberOfSteps, double dt, SimulationBarrier barrier) {
        super("n-body-worker-" + id);
        this.bodies = bodies;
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
                    bodies.get(i).updatePos(dt);
                }
                // Next step must see every body's updated position.
                barrier.await();
            }
        } catch (Throwable failure) {
            barrier.abort(failure);
            if (failure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void updateVelocities() throws InterruptedException {
        for (int i = from; i < to; i++) {
            Body body = bodies.get(i);
            V2d totalForce = new V2d(0, 0);
            for (Body other : bodies) {
                if (!body.equals(other)) {
                    try {
                        totalForce.sum(body.computeGForceBy(other));
                    } catch (InfiniteForceException ex) {
                        // Ignore this force, but log it.
                        System.err.println("Ignoring infinite force between " + body + " and " + other);
                    }
                }
            }
            V2d acceleration = new V2d(totalForce).scalarMul(1.0 / body.getMass());
            body.updateVelocity(acceleration, dt);
        }
    }
}
