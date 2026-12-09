package n_body_with_gui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JPanel;

final class SimulationPanel extends JPanel {
    private SimulationSnapshot snapshot;
    private double zoom = 1;

    SimulationPanel() {
        setPreferredSize(new Dimension(700, 620));
        setBackground(new Color(18, 26, 40));
    }

    void setSnapshot(SimulationSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    void setZoom(double zoom) {
        this.zoom = zoom;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            double scale = Math.min(getWidth(), getHeight()) * 0.45 * zoom;
            int centerX = getWidth() / 2;
            int centerY = getHeight() / 2;
            if (snapshot == null) {
                return;
            } else {
                g.setColor(new Color(10, 205, 245));
                for (SimulationSnapshot.BodySnapshot body : snapshot.bodyList()) {
                    double x = centerX + body.x() * scale;
                    double y = centerY - body.y() * scale;
                    double radius = body.radius() * scale;
                    if (x + radius < 0 || y + radius < 0
                            || x - radius > getWidth() || y - radius > getHeight()) {
                        continue;
                    }
                    int diameter = (int) Math.ceil(radius * 2);
                    g.fillOval((int) (x - radius), (int) (y - radius), diameter, diameter);
                }    
            }
        } finally {
            g.dispose();
        }
    }
}
