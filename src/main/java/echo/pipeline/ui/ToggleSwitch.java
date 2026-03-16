package echo.pipeline.ui;

import javax.swing.*;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * A custom toggle switch component styled like iOS/Material Design.
 * Features a pill-shaped track with a sliding circular thumb and
 * smooth animation between states.
 */
public class ToggleSwitch extends JComponent {

    private static final int TRACK_WIDTH = 40;
    private static final int TRACK_HEIGHT = 20;
    private static final int THUMB_DIAMETER = 16;
    private static final int THUMB_PADDING = 2;

    private static final Color COLOR_ON = new Color(0x4CAF50);
    private static final Color COLOR_OFF = new Color(0xCCCCCC);
    private static final Color THUMB_COLOR = Color.WHITE;
    private static final Color THUMB_SHADOW = new Color(0, 0, 0, 40);

    private static final int ANIMATION_STEPS = 10;
    private static final int ANIMATION_DURATION_MS = 150;

    private boolean selected;
    private float thumbPosition; // 0.0 = off (left), 1.0 = on (right)
    private Timer animationTimer;
    private final List<ChangeListener> changeListeners = new ArrayList<>();

    public ToggleSwitch() {
        this(false);
    }

    public ToggleSwitch(boolean initialState) {
        this.selected = initialState;
        this.thumbPosition = initialState ? 1.0f : 0.0f;

        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (isEnabled()) {
                    toggle();
                }
            }
        });
    }

    /**
     * Toggles the switch state with animation.
     */
    private void toggle() {
        selected = !selected;
        animateThumb();
        fireStateChanged();
    }

    /**
     * Animates the thumb sliding from one position to the other.
     */
    private void animateThumb() {
        if (animationTimer != null && animationTimer.isRunning()) {
            animationTimer.stop();
        }

        final float startPos = thumbPosition;
        final float endPos = selected ? 1.0f : 0.0f;
        final float stepSize = (endPos - startPos) / ANIMATION_STEPS;
        final int delay = ANIMATION_DURATION_MS / ANIMATION_STEPS;

        final int[] step = {0};
        animationTimer = new Timer(delay, e -> {
            step[0]++;
            if (step[0] >= ANIMATION_STEPS) {
                thumbPosition = endPos;
                ((Timer) e.getSource()).stop();
            } else {
                thumbPosition = startPos + stepSize * step[0];
            }
            repaint();
        });
        animationTimer.setCoalesce(true);
        animationTimer.start();
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        if (this.selected != selected) {
            this.selected = selected;
            this.thumbPosition = selected ? 1.0f : 0.0f;
            repaint();
            fireStateChanged();
        }
    }

    public void addChangeListener(ChangeListener listener) {
        changeListeners.add(listener);
    }

    public void removeChangeListener(ChangeListener listener) {
        changeListeners.remove(listener);
    }

    private void fireStateChanged() {
        ChangeEvent event = new ChangeEvent(this);
        for (ChangeListener listener : changeListeners) {
            listener.stateChanged(event);
        }
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(TRACK_WIDTH, TRACK_HEIGHT);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(TRACK_WIDTH, TRACK_HEIGHT);
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(TRACK_WIDTH, TRACK_HEIGHT);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        // Interpolate track color based on thumb position
        Color trackColor = interpolateColor(COLOR_OFF, COLOR_ON, thumbPosition);

        // Draw track (pill shape)
        g2.setColor(trackColor);
        g2.fill(new RoundRectangle2D.Float(0, 0, TRACK_WIDTH, TRACK_HEIGHT,
                TRACK_HEIGHT, TRACK_HEIGHT));

        // Calculate thumb center X based on position
        float minX = THUMB_PADDING + THUMB_DIAMETER / 2.0f;
        float maxX = TRACK_WIDTH - THUMB_PADDING - THUMB_DIAMETER / 2.0f;
        float thumbCenterX = minX + (maxX - minX) * thumbPosition;
        float thumbCenterY = TRACK_HEIGHT / 2.0f;
        float thumbRadius = THUMB_DIAMETER / 2.0f;

        // Draw thumb shadow (slight offset down)
        g2.setColor(THUMB_SHADOW);
        g2.fillOval(
                Math.round(thumbCenterX - thumbRadius),
                Math.round(thumbCenterY - thumbRadius + 1),
                THUMB_DIAMETER, THUMB_DIAMETER);

        // Draw thumb
        g2.setColor(THUMB_COLOR);
        g2.fillOval(
                Math.round(thumbCenterX - thumbRadius),
                Math.round(thumbCenterY - thumbRadius),
                THUMB_DIAMETER, THUMB_DIAMETER);

        g2.dispose();
    }

    /**
     * Linearly interpolates between two colors.
     */
    private static Color interpolateColor(Color c1, Color c2, float fraction) {
        float f = Math.max(0f, Math.min(1f, fraction));
        int r = Math.round(c1.getRed() + (c2.getRed() - c1.getRed()) * f);
        int g = Math.round(c1.getGreen() + (c2.getGreen() - c1.getGreen()) * f);
        int b = Math.round(c1.getBlue() + (c2.getBlue() - c1.getBlue()) * f);
        return new Color(r, g, b);
    }
}
