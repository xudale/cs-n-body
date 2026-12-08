package n_body_task_based;

import java.util.List;
import java.util.concurrent.Callable;
import shared.Body;
import shared.InfiniteForceException;
import shared.V2d;

final class UpdateVelocitiesTask implements Callable<Void> {
    private final List<Body> bodyList;
    private final int from;
    private final int to;
    private final double dt;

    UpdateVelocitiesTask(List<Body> bodyList, int from, int to, double dt) {
        this.bodyList = bodyList;
        this.from = from;
        this.to = to;
        this.dt = dt;
    }

    @Override
    public Void call() throws InterruptedException {
        for (int i = from; i < to; i++) {
            Body body = bodyList.get(i);
            V2d totalForce = new V2d(0, 0);
            for (Body other : bodyList) {
                if (!body.equals(other)) {
                    try {
                        totalForce.sum(body.computeGForceBy(other));
                    } catch (InfiniteForceException ex) {
                        System.err.println("Infinite force between " + body + " and " + other);
                    }
                }
            }
            V2d acceleration = new V2d(totalForce).scalarMul(1.0 / body.getMass());
            body.updateVelocity(acceleration, dt);
        }
        return null;
    }
}
