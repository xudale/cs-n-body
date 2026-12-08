package n_body_platform_thread;

class SimulationBarrier {
    private final int numberOfParticipants;
    private int numberOfArrivedWorkers;
    private int roundIdOfWorkers;

    SimulationBarrier(int numberOfParticipants) {
        this.numberOfParticipants = numberOfParticipants;
    }

    synchronized void await() throws InterruptedException {
        int currentRoundId = roundIdOfWorkers;
        numberOfArrivedWorkers++;
        if (numberOfArrivedWorkers == numberOfParticipants) {
            numberOfArrivedWorkers = 0;
            roundIdOfWorkers++;
            notifyAll();
        } else {
            while (currentRoundId == roundIdOfWorkers) {
                wait();
            }
        }
    }
}
