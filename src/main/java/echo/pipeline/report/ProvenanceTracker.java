package echo.pipeline.report;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import echo.pipeline.echo.EchoConfig;
import echo.pipeline.echo.ScanInfo;

import java.io.*;
import java.time.Instant;
import java.util.*;

/**
 * Records processing provenance for reproducibility.
 *
 * <p>Tracks each processing step with parameters and timestamps, plus
 * microscope metadata and configuration. Can generate a human-readable
 * methods paragraph and serialize to JSON.
 *
 * <p>This class is NOT thread-safe -- callers must synchronize externally
 * if recording steps from multiple threads.
 */
public class ProvenanceTracker {

    /** A single recorded processing step. */
    public static class ProcessingStep {
        public final String name;
        public final Map<String, String> parameters;
        public final long timestamp;

        public ProcessingStep(String name, Map<String, String> parameters, long timestamp) {
            this.name = name;
            this.parameters = (parameters != null)
                    ? new LinkedHashMap<>(parameters)
                    : new LinkedHashMap<>();
            this.timestamp = timestamp;
        }
    }

    // ----- Internal state -----
    private final List<ProcessingStep> steps = new ArrayList<>();
    private ScanInfo scanInfo;
    private EchoConfig config;
    private final String pipelineVersion = "0.1.0";

    /**
     * Record a processing step with the given name and parameters.
     *
     * @param name   descriptive name of the step (e.g. "Background Subtraction")
     * @param params key-value pairs describing the step's parameters (may be null)
     */
    public void recordStep(String name, Map<String, String> params) {
        steps.add(new ProcessingStep(name, params, Instant.now().toEpochMilli()));
    }

    /**
     * Record the microscope metadata from a parsed ScanInfo.
     *
     * @param info parsed ScanInfo from the Echo dataset
     */
    public void recordMicroscopeInfo(ScanInfo info) {
        this.scanInfo = info;

        Map<String, String> params = new LinkedHashMap<>();
        params.put("objective", info.getObjectiveName());
        params.put("magnification", String.valueOf(info.getMagnification()));
        params.put("NA", String.valueOf(info.getNumericalAperture()));
        params.put("micronsPerPixelX", String.valueOf(info.getMicronsPerPixelX()));
        params.put("micronsPerPixelY", String.valueOf(info.getMicronsPerPixelY()));
        params.put("channels", String.valueOf(info.getChannelCount()));
        params.put("imageSize", info.getImageWidth() + "x" + info.getImageHeight());
        if (info.isZStackEnabled()) {
            params.put("zPlanes", String.valueOf(info.getZStackPlanes()));
            params.put("zSpacing", info.getZStackSpacingMicrons() + " um");
            params.put("zRange", info.getZStackRangeMicrons() + " um");
        }
        recordStep("Microscope Metadata", params);
    }

    /**
     * Record the processing configuration.
     *
     * @param config the EchoConfig used for processing
     */
    public void recordConfig(EchoConfig config) {
        this.config = config;

        Map<String, String> params = new LinkedHashMap<>();
        params.put("backgroundChannel", config.backgroundChannel);
        params.put("createMerge", String.valueOf(config.createMerge));
        params.put("saveTiffs", String.valueOf(config.saveTiffs));
        params.put("savePngs", String.valueOf(config.savePngs));
        params.put("convert8bit", String.valueOf(config.convert8bit));
        params.put("tileOverlap", config.tileOverlapPercent + "%");
        params.put("stitchingThreshold", String.valueOf(config.stitchingRegressionThreshold));

        if (config.channelNames != null) {
            for (int i = 0; i < config.channelNames.length; i++) {
                String method;
                int pm = (config.processingMethods != null && i < config.processingMethods.length)
                        ? config.processingMethods[i] : 0;
                switch (pm) {
                    case 1:  method = "Manual"; break;
                    case 2:  method = "Automatic"; break;
                    case 3:  method = "CustomMinMax"; break;
                    default: method = "None"; break;
                }
                params.put("ch" + (i + 1) + "_" + config.channelNames[i], method);
            }
        }

        recordStep("Processing Configuration", params);
    }

    /**
     * Auto-generate a methods section paragraph suitable for a paper or report.
     *
     * <p>Example output:
     * <pre>
     * Images were acquired on an Echo Revolutions microscope at 20x
     * (NA 0.45, 0.325 um/pixel). 3-channel tiled scans were processed
     * using the Echo Analysis Pipeline (v0.1.0). Channel 1 (DAPI):
     * Automatic contrast. Channel 2 (GFP): Manual adjustment.
     * Background subtraction: channel-based (DAPI). Channels were
     * merged and exported as TIFF.
     * </pre>
     *
     * @return a methods paragraph string
     */
    public String generateMethodsParagraph() {
        StringBuilder sb = new StringBuilder();

        // Acquisition line
        if (scanInfo != null) {
            sb.append("Images were acquired on an Echo Revolutions microscope at ");
            sb.append(formatNumber(scanInfo.getMagnification())).append("x");
            sb.append(" (NA ").append(formatNumber(scanInfo.getNumericalAperture()));
            sb.append(", ").append(formatNumber(scanInfo.getMicronsPerPixelX()));
            sb.append(" um/pixel). ");

            // Dataset type description
            sb.append(scanInfo.getChannelCount()).append("-channel ");
            boolean tiled = scanInfo.getImageWidth() > 0 || scanInfo.getImageHeight() > 0;
            if (scanInfo.isZStackEnabled() && tiled) {
                sb.append("tiled z-stack");
            } else if (scanInfo.isZStackEnabled()) {
                sb.append("z-stack");
            } else if (tiled) {
                sb.append("tiled");
            } else {
                sb.append("single-image");
            }
            sb.append(" scans were processed using the Echo Analysis Pipeline (v");
            sb.append(pipelineVersion).append("). ");
        } else {
            sb.append("Images were processed using the Echo Analysis Pipeline (v");
            sb.append(pipelineVersion).append("). ");
        }

        // Per-channel details
        if (config != null && config.channelNames != null) {
            for (int i = 0; i < config.channelNames.length; i++) {
                sb.append("Channel ").append(i + 1);
                sb.append(" (").append(config.channelNames[i]).append("): ");

                int pm = (config.processingMethods != null && i < config.processingMethods.length)
                        ? config.processingMethods[i] : 0;
                switch (pm) {
                    case 1:
                        sb.append("Manual adjustment");
                        break;
                    case 2:
                        double sat = (config.automaticContrast != null && i < config.automaticContrast.length)
                                ? config.automaticContrast[i] : 0.35;
                        sb.append("Automatic contrast (").append(formatNumber(sat)).append("% saturated)");
                        break;
                    case 3:
                        String range = (config.customMinMax != null && i < config.customMinMax.length)
                                ? config.customMinMax[i] : "0";
                        sb.append("Custom min-max (").append(range).append(")");
                        break;
                    default:
                        sb.append("No processing");
                        break;
                }
                sb.append(". ");
            }
        }

        // Background subtraction
        if (config != null && config.backgroundChannel != null
                && !"None".equals(config.backgroundChannel)) {
            sb.append("Background subtraction: channel-based (");
            sb.append(config.backgroundChannel).append("). ");
        }

        // Export format
        if (config != null) {
            List<String> formats = new ArrayList<>();
            if (config.saveTiffs) formats.add("TIFF");
            if (config.savePngs) formats.add("PNG");
            if (!formats.isEmpty()) {
                if (config.createMerge) {
                    sb.append("Channels were merged and exported as ");
                } else {
                    sb.append("Channels were exported as ");
                }
                sb.append(String.join(" and ", formats)).append(".");
            }
        }

        return sb.toString();
    }

    /**
     * Serialize the full provenance record to a JSON string.
     *
     * @return pretty-printed JSON representation
     */
    public String toJson() {
        // Build a serializable structure
        Map<String, Object> provenance = new LinkedHashMap<>();
        provenance.put("pipelineVersion", pipelineVersion);
        provenance.put("generatedAt", Instant.now().toString());

        if (scanInfo != null) {
            Map<String, Object> microscope = new LinkedHashMap<>();
            microscope.put("objective", scanInfo.getObjectiveName());
            microscope.put("magnification", scanInfo.getMagnification());
            microscope.put("numericalAperture", scanInfo.getNumericalAperture());
            microscope.put("micronsPerPixelX", scanInfo.getMicronsPerPixelX());
            microscope.put("micronsPerPixelY", scanInfo.getMicronsPerPixelY());
            microscope.put("channelCount", scanInfo.getChannelCount());
            microscope.put("imageWidth", scanInfo.getImageWidth());
            microscope.put("imageHeight", scanInfo.getImageHeight());
            microscope.put("zStackEnabled", scanInfo.isZStackEnabled());
            if (scanInfo.isZStackEnabled()) {
                microscope.put("zPlanes", scanInfo.getZStackPlanes());
                microscope.put("zSpacingMicrons", scanInfo.getZStackSpacingMicrons());
            }

            // Channel details
            List<Map<String, Object>> channels = new ArrayList<>();
            for (int i = 0; i < scanInfo.getChannelCount(); i++) {
                Map<String, Object> ch = new LinkedHashMap<>();
                ch.put("name", scanInfo.getChannelName(i));
                ch.put("color", scanInfo.getChannelColor(i));
                ch.put("exposureMs", scanInfo.getExposureTime(i));
                ch.put("gain", scanInfo.getGain(i));
                channels.add(ch);
            }
            microscope.put("channels", channels);
            provenance.put("microscope", microscope);
        }

        if (config != null) {
            Map<String, Object> configMap = new LinkedHashMap<>();
            configMap.put("backgroundChannel", config.backgroundChannel);
            configMap.put("createMerge", config.createMerge);
            configMap.put("saveTiffs", config.saveTiffs);
            configMap.put("savePngs", config.savePngs);
            configMap.put("convert8bit", config.convert8bit);
            configMap.put("tileOverlapPercent", config.tileOverlapPercent);
            configMap.put("stitchingRegressionThreshold", config.stitchingRegressionThreshold);
            provenance.put("config", configMap);
        }

        // Processing steps
        List<Map<String, Object>> stepList = new ArrayList<>();
        for (ProcessingStep step : steps) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("name", step.name);
            s.put("parameters", step.parameters);
            s.put("timestamp", Instant.ofEpochMilli(step.timestamp).toString());
            stepList.add(s);
        }
        provenance.put("processingSteps", stepList);

        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        return gson.toJson(provenance);
    }

    /**
     * Save the full provenance record as {@code provenance.json} in the
     * specified directory.
     *
     * @param directory output directory (created if it does not exist)
     * @throws IOException if the file cannot be written
     */
    public void saveToFile(String directory) throws IOException {
        File dir = new File(directory);
        if (!dir.exists()) {
            dir.mkdirs();
        }

        File outFile = new File(dir, "provenance.json");
        try (Writer writer = new BufferedWriter(new FileWriter(outFile))) {
            writer.write(toJson());
        }
    }

    /**
     * Get the list of recorded processing steps.
     *
     * @return unmodifiable view of the steps list
     */
    public List<ProcessingStep> getSteps() {
        return Collections.unmodifiableList(steps);
    }

    /**
     * Format a number, removing trailing zeros for clean output.
     */
    private static String formatNumber(double value) {
        if (value == (long) value) {
            return String.valueOf((long) value);
        }
        // Remove trailing zeros
        String formatted = String.format("%.6f", value);
        formatted = formatted.replaceAll("0+$", "");
        formatted = formatted.replaceAll("\\.$", "");
        return formatted;
    }
}
