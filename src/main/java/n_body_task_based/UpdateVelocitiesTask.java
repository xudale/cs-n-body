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
            try {
                V2d acceleration = body.computeAccelerationBy(body, bodyList);
                body.updateVelocity(acceleration, dt);
            } catch (InfiniteForceException ex) {
                System.err.println("Ignoring infinite force for " + body);
            }
        }
        return null;
    }
}
