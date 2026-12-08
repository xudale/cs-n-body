package n_body_with_gui;

import javax.swing.SwingUtilities;

public final class SimulationMain {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new SimulationView().setVisible(true));
    }
}
