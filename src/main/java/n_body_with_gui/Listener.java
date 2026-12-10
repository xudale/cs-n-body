package n_body_with_gui;

interface Listener {
    // Synchronous acknowledgment: return only after presenting this snapshot.
    void display(SimulationSnapshot snapshot) throws Exception;
    // Queues a UI update without waiting for the EDT.
    void stateChanged();
}
