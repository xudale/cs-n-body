package n_body_task_based;

import java.util.List;
import java.util.concurrent.Callable;
import shared.Body;

final class UpdatePositionsTask implements Callable<Void> {
    private final List<Body> bodyList;
    private final int from;
    private final int to;
    private final double dt;

    UpdatePositionsTask(List<Body> bodyList, int from, int to, double dt) {
        this.bodyList = bodyList;
        this.from = from;
        this.to = to;
        this.dt = dt;
    }

    @Override
    public Void call() throws InterruptedException {
        for (int i = from; i < to; i++) {
            bodyList.get(i).updatePos(dt);
        }
        return null;
    }
}
