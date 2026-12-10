package n_body_with_gui;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class SimulationController {
    enum State {
        READY, RUNNING, SUSPENDING, PAUSED, STEPPING, STOPPING,
        STOPPED, COMPLETED
    }

    record Settings(int numberOfBodies, int numberOfSteps, int numberOfWorkers) { }

    interface Listener {
        // Synchronous acknowledgment: return only after presenting this snapshot.
        void display(SimulationSnapshot snapshot) throws Exception;
        // Queues a UI update without waiting for the EDT.
        void stateChanged();
    }

    private static final long FRAME_DELAY_MS = 1000 / 60; // 60 fps
    private final Listener listener;
    private final ExecutorService coordinator = Executors.newSingleThreadExecutor();
    private State state = State.READY;

    SimulationController(Listener listener) {
        this.listener = listener;
    }

    synchronized State getState() {
        return state;
    }

    void start(Settings settings) {
        requestRun(settings, false);
        listener.stateChanged();
    }

    void step(Settings settings) {
        requestRun(settings, true);
        listener.stateChanged();
    }

    private synchronized void requestRun(Settings settings, boolean singleStep) {
        if (state == State.PAUSED) {
            state = singleStep ? State.STEPPING : State.RUNNING;
            this.notify();
        } else if (state == State.READY || state == State.STOPPED
                || state == State.COMPLETED) {
            state = singleStep ? State.STEPPING : State.RUNNING;
            // Submitting is nonblocking; initialization occurs on the coordinator.
            coordinator.submit(() -> runSimulation(settings));
        } else {
            return;
        }
    }

    void suspend() {
        synchronized (this) {
            if (state != State.RUNNING) {
                return;
            }
            state = State.SUSPENDING;
            this.notify();
        }
        listener.stateChanged();
    }

    void stop() {
        synchronized (this) {
            if (state != State.RUNNING && state != State.SUSPENDING
                    && state != State.PAUSED && state != State.STEPPING) {
                return;
            }
            state = State.STOPPING;
            this.notify();
        }
        listener.stateChanged();
    }

    private void runSimulation(Settings settings) {
        boolean completed = false;
        try (NBodySimulation simulation = new NBodySimulation(settings.numberOfBodies(), settings.numberOfWorkers())) {
            listener.display(simulation.snapshot());
            for (int i = 0; i < settings.numberOfSteps(); i++) {
                // All waiting and pause transitions happen between complete steps.
                synchronized (this) {
                    if (i > 0 && state == State.RUNNING) {
                        this.wait(FRAME_DELAY_MS);
                    }
                    // i > 0 means the previously requested single step has finished.
                    if (state == State.SUSPENDING || (i > 0 && state == State.STEPPING)) {
                        state = State.PAUSED;
                    }
                    listener.stateChanged();
                    while (state == State.PAUSED) {
                        // Wait for a resume or step request. 
                        this.wait();
                    }
                    if (state == State.STOPPING) {
                        break;
                    }
                }

                simulation.step();
                // A step snapshot is always presented before another step can begin.
                listener.display(simulation.snapshot());
                completed = i + 1 == settings.numberOfSteps();
            }
        } catch (Exception ex) {
            // Checked exceptions are required by the Java APIs; recovery is out of scope.
            throw new IllegalStateException(ex);
        } finally {
            // Pool cleanup is complete before another run may be started.
            synchronized (this) {
                state = completed && state != State.STOPPING
                        ? State.COMPLETED : State.STOPPED;
            }
            listener.stateChanged();
        }
    }
}
