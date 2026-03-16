package echo.pipeline.report;

import ij.IJ;
import ij.ImagePlus;
import ij.process.ImageProcessor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Thread-safe singleton for collecting quality-control data during pipeline
 * execution and generating a standalone HTML report.
 *
 * <p>Records per-analysis timing and parameters, global pipeline settings,
 * and QC thumbnail images. The final report is a self-contained HTML file
 * with inline CSS and base64-encoded images (no external dependencies).
 *
 * <p>All public methods are synchronized for thread safety.
 */
public class QualityReport {

    // ---- Singleton ----

    private static QualityReport instance;

    /**
     * Get the singleton QualityReport instance.
     *
     * @return the shared QualityReport instance
     */
    public static synchronized QualityReport getInstance() {
        if (instance == null) {
            instance = new QualityReport();
        }
        return instance;
    }

    /** Reset the singleton (primarily for testing). */
    public static synchronized void resetInstance() {
        instance = null;
    }

    // ---- Inner classes ----

    /** A recorded analysis section with parameters and timing. */
    public static class AnalysisSection {
        public final String name;
        public final Map<String, String> parameters;
        public long startTime;
        public long endTime;

        public AnalysisSection(String name) {
            this.name = name;
            this.parameters = new LinkedHashMap<>();
            this.startTime = System.currentTimeMillis();
            this.endTime = 0;
        }

        /** Duration in milliseconds, or 0 if not yet ended. */
        public long getDurationMs() {
            if (endTime <= 0) return 0;
            return endTime - startTime;
        }

        /** Format duration as human-readable string. */
        public String getFormattedDuration() {
            long ms = getDurationMs();
            if (ms <= 0) return "N/A";
            long seconds = ms / 1000;
            long minutes = seconds / 60;
            seconds = seconds % 60;
            if (minutes > 0) {
                return minutes + "m " + seconds + "s";
            }
            return seconds + "." + (ms % 1000) / 100 + "s";
        }
    }

    /** A captured QC thumbnail image stored as base64-encoded JPEG. */
    public static class QCImage {
        public final String channelName;
        public final String regionName;
        public final byte[] thumbnailJpeg;

        public QCImage(String channelName, String regionName, byte[] thumbnailJpeg) {
            this.channelName = channelName;
            this.regionName = regionName;
            this.thumbnailJpeg = thumbnailJpeg;
        }
    }

    // ---- Fields ----

    private final List<AnalysisSection> sections;
    private final Map<String, String> globalSettings;
    private final List<QCImage> qcImages;

    private QualityReport() {
        this.sections = new ArrayList<>();
        this.globalSettings = new LinkedHashMap<>();
        this.qcImages = new ArrayList<>();
    }

    // ---- Public methods ----

    /**
     * Begin timing an analysis section.
     *
     * @param name the analysis name (e.g. "Particle Analysis")
     */
    public synchronized void startAnalysis(String name) {
        // Check if section already exists (restart case)
        for (AnalysisSection section : sections) {
            if (section.name.equals(name)) {
                section.startTime = System.currentTimeMillis();
                section.endTime = 0;
                return;
            }
        }
        sections.add(new AnalysisSection(name));
    }

    /**
     * End timing an analysis section.
     *
     * @param name the analysis name (must match a previous startAnalysis call)
     */
    public synchronized void endAnalysis(String name) {
        for (AnalysisSection section : sections) {
            if (section.name.equals(name)) {
                section.endTime = System.currentTimeMillis();
                return;
            }
        }
        IJ.log("WARNING: QualityReport.endAnalysis() called for unknown section: " + name);
    }

    /**
     * Add a parameter key-value pair to a named analysis section.
     *
     * @param analysis the analysis section name
     * @param key      parameter name
     * @param value    parameter value
     */
    public synchronized void addParameter(String analysis, String key, String value) {
        for (AnalysisSection section : sections) {
            if (section.name.equals(analysis)) {
                section.parameters.put(key, value);
                return;
            }
        }
        // Section not found -- create it on the fly
        AnalysisSection section = new AnalysisSection(analysis);
        section.parameters.put(key, value);
        sections.add(section);
    }

    /**
     * Add a global pipeline setting.
     *
     * @param key   setting name (e.g. "Threads", "Memory")
     * @param value setting value
     */
    public synchronized void addGlobalSetting(String key, String value) {
        globalSettings.put(key, value);
    }

    /**
     * Capture a QC thumbnail from an ImagePlus, resized to 300px width
     * and encoded as JPEG.
     *
     * @param imp         the image to capture
     * @param channelName channel name label
     * @param regionName  region name label
     */
    public synchronized void captureQCThumbnail(ImagePlus imp, String channelName,
                                                 String regionName) {
        if (imp == null) return;

        try {
            // Calculate thumbnail dimensions (300px width, proportional height)
            int targetWidth = 300;
            int originalWidth = imp.getWidth();
            int originalHeight = imp.getHeight();
            int targetHeight = (int) ((double) originalHeight / originalWidth * targetWidth);
            if (targetHeight < 1) targetHeight = 1;

            // Resize using ImageProcessor
            ImageProcessor ip = imp.getProcessor().duplicate();
            ip = ip.resize(targetWidth, targetHeight);

            // Convert to BufferedImage
            BufferedImage buffered = ip.getBufferedImage();

            // Encode as JPEG
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(buffered, "jpeg", baos);
            byte[] jpegBytes = baos.toByteArray();

            qcImages.add(new QCImage(channelName, regionName, jpegBytes));

        } catch (Exception e) {
            IJ.log("WARNING: Failed to capture QC thumbnail for " + channelName
                    + " / " + regionName + ": " + e.getMessage());
        }
    }

    /**
     * Generate and write the standalone HTML quality report.
     *
     * @param directory the dataset directory; report is written to
     *                  {@code directory/Quality_Report/QC_Report.html}
     */
    public synchronized void writeReport(String directory) {
        String reportDir = directory + File.separator + "Quality_Report";
        new File(reportDir).mkdirs();
        String reportPath = reportDir + File.separator + "QC_Report.html";

        String now = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.systemDefault())
                .format(Instant.now());

        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n");
        html.append("<meta charset=\"UTF-8\">\n");
        html.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n");
        html.append("<title>Echo Pipeline Quality Report</title>\n");
        html.append("<style>\n");
        appendCss(html);
        html.append("</style>\n</head>\n<body>\n");

        // Title
        html.append("<div class=\"container\">\n");
        html.append("<h1>Echo Pipeline Quality Report</h1>\n");
        html.append("<p class=\"date\">Generated: ").append(escapeHtml(now)).append("</p>\n");

        // Global settings
        if (!globalSettings.isEmpty()) {
            html.append("<details open>\n<summary>Global Settings</summary>\n");
            html.append("<table>\n<thead><tr><th>Setting</th><th>Value</th></tr></thead>\n<tbody>\n");
            int row = 0;
            for (Map.Entry<String, String> entry : globalSettings.entrySet()) {
                String cls = (row % 2 == 0) ? "even" : "odd";
                html.append("<tr class=\"").append(cls).append("\">");
                html.append("<td>").append(escapeHtml(entry.getKey())).append("</td>");
                html.append("<td>").append(escapeHtml(entry.getValue())).append("</td>");
                html.append("</tr>\n");
                row++;
            }
            html.append("</tbody></table>\n</details>\n");
        }

        // Per-analysis sections
        if (!sections.isEmpty()) {
            html.append("<h2>Analysis Sections</h2>\n");
            for (AnalysisSection section : sections) {
                html.append("<details open>\n<summary>").append(escapeHtml(section.name));
                html.append(" <span class=\"timing\">(").append(section.getFormattedDuration())
                        .append(")</span></summary>\n");

                if (!section.parameters.isEmpty()) {
                    html.append("<table>\n<thead><tr><th>Parameter</th><th>Value</th></tr></thead>\n<tbody>\n");
                    int row = 0;
                    for (Map.Entry<String, String> entry : section.parameters.entrySet()) {
                        String cls = (row % 2 == 0) ? "even" : "odd";
                        html.append("<tr class=\"").append(cls).append("\">");
                        html.append("<td>").append(escapeHtml(entry.getKey())).append("</td>");
                        html.append("<td>").append(escapeHtml(entry.getValue())).append("</td>");
                        html.append("</tr>\n");
                        row++;
                    }
                    html.append("</tbody></table>\n");
                } else {
                    html.append("<p class=\"empty\">No parameters recorded.</p>\n");
                }

                html.append("</details>\n");
            }
        }

        // QC Thumbnails
        if (!qcImages.isEmpty()) {
            html.append("<details open>\n<summary>QC Thumbnails</summary>\n");
            html.append("<div class=\"thumbnail-grid\">\n");
            for (QCImage img : qcImages) {
                String base64 = Base64.getEncoder().encodeToString(img.thumbnailJpeg);
                html.append("<div class=\"thumbnail-card\">\n");
                html.append("<img src=\"data:image/jpeg;base64,").append(base64).append("\" ");
                html.append("alt=\"").append(escapeHtml(img.channelName)).append(" - ")
                        .append(escapeHtml(img.regionName)).append("\">\n");
                html.append("<p>").append(escapeHtml(img.channelName)).append(" / ")
                        .append(escapeHtml(img.regionName)).append("</p>\n");
                html.append("</div>\n");
            }
            html.append("</div>\n</details>\n");
        }

        // Processing provenance section
        html.append("<details>\n<summary>Processing Provenance</summary>\n");
        html.append("<table>\n<thead><tr><th>Property</th><th>Value</th></tr></thead>\n<tbody>\n");
        html.append("<tr class=\"even\"><td>Report Generated</td><td>")
                .append(escapeHtml(now)).append("</td></tr>\n");
        html.append("<tr class=\"odd\"><td>Pipeline</td><td>Echo Analysis Pipeline</td></tr>\n");
        html.append("<tr class=\"even\"><td>Analysis Sections</td><td>")
                .append(sections.size()).append("</td></tr>\n");
        html.append("<tr class=\"odd\"><td>QC Thumbnails</td><td>")
                .append(qcImages.size()).append("</td></tr>\n");

        // Total processing time
        long totalMs = 0;
        for (AnalysisSection section : sections) {
            totalMs += section.getDurationMs();
        }
        long totalSec = totalMs / 1000;
        long totalMin = totalSec / 60;
        totalSec = totalSec % 60;
        String totalTime = (totalMin > 0) ? totalMin + "m " + totalSec + "s" : totalSec + "s";
        html.append("<tr class=\"even\"><td>Total Processing Time</td><td>")
                .append(totalTime).append("</td></tr>\n");
        html.append("</tbody></table>\n</details>\n");

        html.append("</div>\n</body>\n</html>\n");

        // Write to file
        try (Writer writer = new OutputStreamWriter(
                new FileOutputStream(reportPath), StandardCharsets.UTF_8)) {
            writer.write(html.toString());
            IJ.log("Quality report written: " + reportPath);
        } catch (IOException e) {
            IJ.log("ERROR: Failed to write quality report: " + e.getMessage());
        }
    }

    // ---- Internal helpers ----

    /** Append inline CSS styles to the HTML builder. */
    private void appendCss(StringBuilder html) {
        html.append("* { box-sizing: border-box; margin: 0; padding: 0; }\n");
        html.append("body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, ");
        html.append("'Helvetica Neue', Arial, sans-serif; color: #333; background: #f8f9fa; ");
        html.append("line-height: 1.6; }\n");
        html.append(".container { max-width: 960px; margin: 0 auto; padding: 24px; }\n");
        html.append("h1 { font-size: 1.8rem; margin-bottom: 4px; color: #1a1a2e; }\n");
        html.append("h2 { font-size: 1.3rem; margin: 24px 0 12px 0; color: #16213e; }\n");
        html.append(".date { color: #666; font-size: 0.9rem; margin-bottom: 24px; }\n");
        html.append("details { background: #fff; border: 1px solid #dee2e6; border-radius: 6px; ");
        html.append("margin-bottom: 16px; overflow: hidden; }\n");
        html.append("summary { padding: 12px 16px; font-weight: 600; cursor: pointer; ");
        html.append("background: #f1f3f5; border-bottom: 1px solid #dee2e6; user-select: none; }\n");
        html.append("summary:hover { background: #e9ecef; }\n");
        html.append(".timing { font-weight: normal; color: #868e96; font-size: 0.9em; }\n");
        html.append("table { width: 100%; border-collapse: collapse; margin: 0; }\n");
        html.append("th { background: #495057; color: #fff; text-align: left; padding: 8px 12px; ");
        html.append("font-size: 0.85rem; }\n");
        html.append("td { padding: 6px 12px; font-size: 0.85rem; border-bottom: 1px solid #eee; }\n");
        html.append("tr.even { background: #fff; }\n");
        html.append("tr.odd { background: #f8f9fa; }\n");
        html.append(".empty { padding: 12px 16px; color: #999; font-style: italic; }\n");
        html.append(".thumbnail-grid { display: flex; flex-wrap: wrap; gap: 12px; padding: 16px; }\n");
        html.append(".thumbnail-card { text-align: center; border: 1px solid #dee2e6; ");
        html.append("border-radius: 4px; padding: 8px; background: #fff; }\n");
        html.append(".thumbnail-card img { max-width: 300px; height: auto; border-radius: 2px; }\n");
        html.append(".thumbnail-card p { margin-top: 6px; font-size: 0.8rem; color: #555; }\n");
        html.append("@media (max-width: 600px) { .container { padding: 12px; } ");
        html.append(".thumbnail-grid { flex-direction: column; } ");
        html.append(".thumbnail-card img { max-width: 100%; } }\n");
    }

    /** Escape HTML special characters. */
    private static String escapeHtml(String text) {
        if (text == null) return "";
        return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
