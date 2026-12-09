package n_body_with_gui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;

/** Swing components and drawing state are accessed only on the EDT. */
final class SimulationView extends JFrame implements SimulationController.Listener {
    private final SimulationPanel canvas = new SimulationPanel();
    private final JSpinner bodySpinner = new JSpinner(new SpinnerNumberModel(500, 1, 10000, 100));
    private final JSpinner stepSpinner = new JSpinner(new SpinnerNumberModel(10000, 1, 100000, 100));
    private final JSpinner workerSpinner = new JSpinner(new SpinnerNumberModel(
            Runtime.getRuntime().availableProcessors() + 1, 1, 1024, 1));
    private final JButton startButton = new JButton("Start");
    private final JButton suspendButton = new JButton("Suspend");
    private final JButton stepButton = new JButton("Step");
    private final JButton stopButton = new JButton("Stop");
    private final JLabel statusLabel = new JLabel("Ready");
    private final JLabel progressLabel = new JLabel("Step: 0 | Virtual time: 0.000");
    private final SimulationController controller = new SimulationController(this);

    SimulationView() {
        super("N-Body Simulation — Task-based");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setLayout(new BorderLayout(0, 8));

        JPanel configurationPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        configurationPanel.add(new JLabel("Bodies"));
        configurationPanel.add(bodySpinner);
        configurationPanel.add(new JLabel("Steps"));
        configurationPanel.add(stepSpinner);
        configurationPanel.add(new JLabel("Workers"));
        configurationPanel.add(workerSpinner);

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        buttonPanel.add(startButton);
        buttonPanel.add(suspendButton);
        buttonPanel.add(stepButton);
        buttonPanel.add(stopButton);
        buttonPanel.add(new JLabel("Zoom"));
        JSlider slider = new JSlider(10, 300, 100);
        slider.setPreferredSize(new java.awt.Dimension(130, 24));
        slider.addChangeListener(event -> canvas.setZoom(slider.getValue() / 100.0));
        buttonPanel.add(slider);

        JPanel topPanel = new JPanel(new BorderLayout());
        topPanel.add(configurationPanel, BorderLayout.NORTH);
        topPanel.add(buttonPanel, BorderLayout.SOUTH);
        add(topPanel, BorderLayout.NORTH);
        add(canvas, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.setBorder(BorderFactory.createEmptyBorder(0, 12, 10, 12));
        footer.add(statusLabel, BorderLayout.WEST);
        footer.add(progressLabel, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);

        startButton.addActionListener(event -> requestRun(false));
        stepButton.addActionListener(event -> requestRun(true));
        suspendButton.addActionListener(event -> {
            controller.suspend();
            updateControls();
        });
        stopButton.addActionListener(event -> {
            controller.stop();
            updateControls();
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                controller.close();
                dispose();
            }
        });
        updateControls();
        pack();
        setResizable(false);
        setLocationRelativeTo(null);
    }

    private void requestRun(boolean singleStep) {
        try {
            bodySpinner.commitEdit();
            stepSpinner.commitEdit();
            workerSpinner.commitEdit();
            var settings = new SimulationController.Settings(
                    (Integer) bodySpinner.getValue(), (Integer) stepSpinner.getValue(),
                    (Integer) workerSpinner.getValue());
            if (singleStep) {
                controller.step(settings);
            } else {
                controller.start(settings);
            }
            updateControls();
        } catch (java.text.ParseException | IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, "Enter positive whole numbers for the settings.",
                    "Invalid settings", JOptionPane.ERROR_MESSAGE);
        }
    }

    @Override
    public void display(SimulationSnapshot snapshot) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            canvas.setSnapshot(snapshot);
            progressLabel.setText(String.format("Step: %,d | Virtual time: %.3f",
                    snapshot.step(), snapshot.virtualTime()));
            // Draw this step before the coordinator starts the next one.
            canvas.paintImmediately(0, 0, canvas.getWidth(), canvas.getHeight());
        });
    }

    @Override
    public void stateChanged() {
        SwingUtilities.invokeLater(() -> updateControls());
    }

    private void updateControls() {
        SimulationController.State state = controller.getState();
        boolean idle = state == SimulationController.State.READY
                || state == SimulationController.State.STOPPED
                || state == SimulationController.State.COMPLETED;
        boolean paused = state == SimulationController.State.PAUSED;
        bodySpinner.setEnabled(idle);
        stepSpinner.setEnabled(idle);
        workerSpinner.setEnabled(idle);
        startButton.setText(paused ? "Resume" : "Start");
        startButton.setEnabled(idle || paused);
        stepButton.setEnabled(idle || paused);
        suspendButton.setEnabled(state == SimulationController.State.RUNNING);
        stopButton.setEnabled(state == SimulationController.State.RUNNING
                || state == SimulationController.State.SUSPENDING
                || state == SimulationController.State.STEPPING || paused);
        statusLabel.setText(switch (state) {
            case READY -> "Ready";
            case RUNNING -> "Running";
            case SUSPENDING -> "Suspending…";
            case PAUSED -> "Suspended";
            case STEPPING -> "Executing one step…";
            case STOPPING -> "Stopping…";
            case STOPPED -> "Stopped";
            case COMPLETED -> "Completed";
            case CLOSED -> "Closed";
        });
    }

}
