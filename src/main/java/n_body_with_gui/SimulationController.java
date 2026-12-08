package n_body_with_gui;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A short-lived control monitor; calculations and rendering happen outside its lock. */
final class SimulationController implements AutoCloseable {
    enum State {
        READY, RUNNING, SUSPENDING, PAUSED, STEPPING, STOPPING,
        STOPPED, COMPLETED, FAILED, CLOSED
    }

    record Settings(int bodies, int steps, int workers) {
        Settings {
            if (bodies <= 0 || steps <= 0 || workers <= 0) {
                throw new IllegalArgumentException("Bodies, steps and workers must be positive");
            }
        }
    }

    interface Listener {
        // Synchronous acknowledgment: return only after presenting this snapshot.
        void display(SimulationSnapshot snapshot) throws Exception;
        void stateChanged();
        void failed(Throwable failure);
    }

    private static final long FRAME_DELAY_MS = 40;
    private final Object control = new Object();
    private final Listener listener;
    private final ExecutorService coordinator = Executors.newSingleThreadExecutor();
    private State state = State.READY;

    SimulationController(Listener listener) {
        this.listener = listener;
    }

    State getState() {
        synchronized (control) {
            return state;
        }
    }

    void start(Settings settings) {
        requestRun(settings, false);
    }

    void step(Settings settings) {
        requestRun(settings, true);
    }

    private void requestRun(Settings settings, boolean singleStep) {
        synchronized (control) {
            if (state == State.PAUSED) {
                state = singleStep ? State.STEPPING : State.RUNNING;
                control.notifyAll();
            } else if (state == State.READY || state == State.STOPPED
                    || state == State.COMPLETED || state == State.FAILED) {
                state = singleStep ? State.STEPPING : State.RUNNING;
                // Submitting is nonblocking; initialization occurs on the coordinator.
                coordinator.submit(() -> runSimulation(settings));
            } else {
                return;
            }
        }
        listener.stateChanged();
    }

    void suspend() {
        synchronized (control) {
            if (state != State.RUNNING) {
                return;
            }
            state = State.SUSPENDING;
            control.notifyAll();
        }
        listener.stateChanged();
    }

    void stop() {
        synchronized (control) {
            if (state != State.RUNNING && state != State.SUSPENDING
                    && state != State.PAUSED && state != State.STEPPING) {
                return;
            }
            state = State.STOPPING;
            control.notifyAll();
        }
        listener.stateChanged();
    }

    private void runSimulation(Settings settings) {
        Throwable failure = null;
        boolean completed = false;
        try (NBodySimulation simulation = new NBodySimulation(settings.bodies(), settings.workers())) {
            if (getState() != State.CLOSED) {
                listener.display(simulation.snapshot());
            }
            for (int i = 0; i < settings.steps() && awaitPermission(); i++) {
                simulation.step();
                // A step snapshot is always presented before another step can begin.
                if (getState() != State.CLOSED) {
                    listener.display(simulation.snapshot());
                }
                completed = i + 1 == settings.steps();
                synchronized (control) {
                    if (!completed && (state == State.SUSPENDING || state == State.STEPPING)) {
                        state = State.PAUSED;
                    }
                }
                listener.stateChanged();
                if (!completed) {
                    paceFrames();
                }
            }
        } catch (Exception ex) {
            failure = ex;
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        } finally {
            // Pool cleanup is complete before another run may be started.
            synchronized (control) {
                if (state != State.CLOSED) {
                    state = failure != null ? State.FAILED
                            : state == State.STOPPING ? State.STOPPED
                            : completed ? State.COMPLETED : State.STOPPED;
                }
            }
            listener.stateChanged();
        }
        if (failure != null && getState() != State.CLOSED) {
            listener.failed(failure);
        }
    }

    private boolean awaitPermission() throws InterruptedException {
        synchronized (control) {
            if (state == State.SUSPENDING) {
                state = State.PAUSED;
            }
        }
        listener.stateChanged();
        synchronized (control) {
            while (state == State.PAUSED) {
                control.wait();
            }
            return state == State.RUNNING || state == State.STEPPING;
        }
    }

    private void paceFrames() throws InterruptedException {
        synchronized (control) {
            if (state == State.RUNNING) {
                control.wait(FRAME_DELAY_MS);
            }
        }
    }

    @Override
    public void close() {
        synchronized (control) {
            state = State.CLOSED;
            control.notifyAll();
            coordinator.shutdown();
        }
        // Do not join or wait here: close is called by the EDT.
    }
}
