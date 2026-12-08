package n_body_with_gui;

import java.util.List;

/** Detached drawing data: the EDT never accesses mutable simulation bodies. */
public record SimulationSnapshot(List<BodySnapshot> bodies, int step, double virtualTime) {
    public SimulationSnapshot {
        bodies = List.copyOf(bodies);
    }

    public record BodySnapshot(double x, double y, double radius) { }
}
