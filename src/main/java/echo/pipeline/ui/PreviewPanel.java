package echo.pipeline.ui;

import ij.ImagePlus;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;

/**
 * A panel for displaying a live image preview within a dialog.
 * Scales an ImagePlus to fit the panel while maintaining aspect ratio,
 * with an optional text overlay for annotations such as channel names.
 */
public class PreviewPanel extends JPanel {

    private static final int PREFERRED_WIDTH = 400;
    private static final int PREFERRED_HEIGHT = 300;
    private static final Color BACKGROUND_COLOR = Color.BLACK;
    private static final Color OVERLAY_TEXT_COLOR = Color.WHITE;
    private static final Color OVERLAY_SHADOW_COLOR = new Color(0, 0, 0, 180);
    private static final Font OVERLAY_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 14);
    private static final int OVERLAY_MARGIN = 10;

    private BufferedImage displayImage;
    private String overlayText;

    public PreviewPanel() {
        setBackground(BACKGROUND_COLOR);
        setOpaque(true);
    }

    /**
     * Updates the displayed image from an ImagePlus.
     * Extracts the current BufferedImage from the ImagePlus and triggers a repaint.
     *
     * @param imp the ImagePlus to display, or null to clear
     */
    public void setImage(ImagePlus imp) {
        if (imp == null) {
            this.displayImage = null;
        } else {
            this.displayImage = imp.getBufferedImage();
        }
        repaint();
    }

    /**
     * Sets a text overlay drawn on top of the image (e.g., channel name).
     *
     * @param text the overlay text, or null to clear
     */
    public void setOverlayText(String text) {
        this.overlayText = text;
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(PREFERRED_WIDTH, PREFERRED_HEIGHT);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int panelWidth = getWidth();
        int panelHeight = getHeight();

        // Fill background
        g2.setColor(BACKGROUND_COLOR);
        g2.fillRect(0, 0, panelWidth, panelHeight);

        // Draw scaled image centered
        if (displayImage != null) {
            int imgWidth = displayImage.getWidth();
            int imgHeight = displayImage.getHeight();

            // Calculate scale to fit while maintaining aspect ratio
            double scaleX = (double) panelWidth / imgWidth;
            double scaleY = (double) panelHeight / imgHeight;
            double scale = Math.min(scaleX, scaleY);

            int drawWidth = (int) Math.round(imgWidth * scale);
            int drawHeight = (int) Math.round(imgHeight * scale);

            // Center the image
            int x = (panelWidth - drawWidth) / 2;
            int y = (panelHeight - drawHeight) / 2;

            g2.drawImage(displayImage, x, y, drawWidth, drawHeight, null);
        }

        // Draw overlay text in bottom-left corner
        if (overlayText != null && !overlayText.isEmpty()) {
            g2.setFont(OVERLAY_FONT);
            FontMetrics fm = g2.getFontMetrics();
            int textWidth = fm.stringWidth(overlayText);
            int textHeight = fm.getHeight();
            int textX = OVERLAY_MARGIN;
            int textY = panelHeight - OVERLAY_MARGIN;

            // Draw shadow background for readability
            g2.setColor(OVERLAY_SHADOW_COLOR);
            g2.fillRoundRect(
                    textX - 4,
                    textY - fm.getAscent() - 2,
                    textWidth + 8,
                    textHeight + 4,
                    6, 6);

            // Draw text
            g2.setColor(OVERLAY_TEXT_COLOR);
            g2.drawString(overlayText, textX, textY);
        }

        g2.dispose();
    }
}
