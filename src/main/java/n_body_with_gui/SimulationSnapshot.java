package n_body_with_gui;

import java.util.List;

/** Detached drawing data: the EDT never accesses mutable simulation bodies. */
public record SimulationSnapshot(List<BodySnapshot> bodyList, int step) {
    public SimulationSnapshot {
        bodyList = List.copyOf(bodyList);
    }

    public record BodySnapshot(double x, double y, double radius) { }
}
