package n_body_platform;

/** Reusable monitor barrier. A failed participant wakes and stops its peers. */
final class SimulationBarrier {
    private final int numberOfParticipants;
    private int arrived;
    private long generation;
    private Throwable failure;

    SimulationBarrier(int numberOfParticipants) {
        this.numberOfParticipants = numberOfParticipants;
    }

    synchronized void await() throws InterruptedException {
        long currentGeneration = generation;
        arrived++;
        if (arrived == numberOfParticipants) {
            arrived = 0;
            generation++;
            notifyAll();
            return;
        }
        try {
            while (currentGeneration == generation) {
                wait();
            }
        } catch (InterruptedException ex) {
            abort(ex);
            throw ex;
        }
    }

    synchronized void abort(Throwable cause) {
        if (failure == null) {
            failure = cause;
        }
        notifyAll();
    }

    synchronized Throwable getFailure() {
        return failure;
    }
}
