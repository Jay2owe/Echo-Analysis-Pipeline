package echo.pipeline.analyses;

import echo.pipeline.echo.EchoConfig;
import echo.pipeline.echo.EchoConfigIO;
import echo.pipeline.echo.EchoDataset;
import echo.pipeline.echo.ScanInfo;
import echo.pipeline.ui.PipelineDialog;
import ij.IJ;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Interactive channel configuration analysis.
 *
 * <p>Presents a dialog for the user to configure channel names, colors,
 * processing methods, background subtraction, merging, and export options.
 * Auto-detects settings from ScanInfo.xml when available, and can import
 * legacy preference files.
 *
 * <p>The resulting {@link EchoConfig} is saved to {@code .echo/config.json}.
 */
public class CreateConfigAnalysis implements Analysis {

    private static final int MAX_CHANNELS = 4;

    private static final String[] COLOR_OPTIONS = {
            "Red", "Green", "Blue", "Cyan", "Magenta", "Yellow", "Grey"
    };

    private static final String[] METHOD_OPTIONS = {
            "None", "Manual", "Automatic", "Custom Min-Max"
    };

    private final boolean verbose;
    private final boolean qcReport;

    /**
     * @param verbose  whether to print verbose log output
     * @param qcReport whether to generate a quality report
     */
    public CreateConfigAnalysis(boolean verbose, boolean qcReport) {
        this.verbose = verbose;
        this.qcReport = qcReport;
    }

    @Override
    public boolean verbose() {
        return verbose;
    }

    @Override
    public boolean qualityReport() {
        return qcReport;
    }

    @Override
    public void execute(String directory) {
        IJ.log("=== Create Configuration ===");
        IJ.log("Directory: " + directory);

        // ---- Step 1: Try auto-detection from ScanInfo.xml ----
        EchoConfig autoConfig = null;
        try {
            EchoDataset dataset = EchoDataset.discover(directory);
            if (dataset != null) {
                ScanInfo scanInfo = dataset.getScanInfo();
                autoConfig = EchoConfig.fromScanInfo(scanInfo);
                IJ.log("Auto-detected " + scanInfo.getChannelCount()
                        + " channel(s) from ScanInfo.xml");
                if (verbose) {
                    for (int i = 0; i < scanInfo.getChannelCount(); i++) {
                        IJ.log("  Channel " + (i + 1) + ": " + scanInfo.getChannelName(i)
                                + " (" + scanInfo.getChannelColor(i) + ")");
                    }
                }
            }
        } catch (Exception e) {
            IJ.log("WARNING: Auto-detection failed: " + e.getMessage());
        }

        // ---- Step 2: Check for legacy preferences ----
        EchoConfig legacyConfig = null;
        try {
            legacyConfig = EchoConfigIO.importLegacyPreferences(directory);
            if (legacyConfig != null) {
                IJ.log("Found legacy preferences file");
            }
        } catch (Exception e) {
            if (verbose) {
                IJ.log("No legacy preferences found: " + e.getMessage());
            }
        }

        // Use auto-detected config as base, fall back to legacy, then blank
        EchoConfig baseConfig = autoConfig;
        if (baseConfig == null) {
            baseConfig = legacyConfig;
        }
        if (baseConfig == null) {
            baseConfig = new EchoConfig();
        }

        // ---- Step 3: If legacy config found and auto config also present, offer import ----
        if (legacyConfig != null && autoConfig != null) {
            PipelineDialog importDialog = new PipelineDialog("Import Legacy Preferences?");
            importDialog.addHeader("Legacy Preferences Found");
            importDialog.addHelpText(
                    "A legacy preferences file was found in this directory. "
                    + "Would you like to import those settings? "
                    + "They will be merged with the auto-detected configuration.");
            importDialog.addToggle("Import legacy preferences", true);
            importDialog.showDialog();

            if (!importDialog.wasCanceled() && importDialog.getNextBoolean()) {
                // Merge legacy onto auto-detected: legacy overrides processing settings
                mergeConfigs(baseConfig, legacyConfig);
                IJ.log("Imported legacy preferences");
            }
        }

        // ---- Step 4: Build and show main configuration dialog ----
        int nChannels = baseConfig.getChannelCount();
        if (nChannels == 0) {
            nChannels = MAX_CHANNELS; // default to max if no detection
            ensureArraySize(baseConfig, nChannels);
        }

        PipelineDialog dialog = new PipelineDialog("Echo Pipeline Configuration");

        // -- Channel Configuration --
        dialog.addHeader("Channel Configuration");
        dialog.addHelpText("Configure each channel's name, display color, "
                + "and contrast processing method.");

        for (int i = 0; i < nChannels; i++) {
            String chLabel = "Channel " + (i + 1);
            dialog.addHeader(chLabel);

            // Channel name
            String defaultName = (i < baseConfig.channelNames.length)
                    ? baseConfig.channelNames[i] : "Channel " + (i + 1);
            dialog.addStringField(chLabel + " Name", defaultName);

            // Channel color
            String defaultColor = (i < baseConfig.channelColors.length)
                    ? baseConfig.channelColors[i] : "Grey";
            dialog.addChoice(chLabel + " Color", COLOR_OPTIONS, findColor(defaultColor));

            // Processing method
            int defaultMethod = (i < baseConfig.processingMethods.length)
                    ? baseConfig.processingMethods[i] : 0;
            dialog.addChoice(chLabel + " Processing", METHOD_OPTIONS,
                    METHOD_OPTIONS[Math.min(defaultMethod, METHOD_OPTIONS.length - 1)]);

            // Saturation % (for Automatic)
            double defaultSat = (i < baseConfig.automaticContrast.length)
                    ? baseConfig.automaticContrast[i] : 0.35;
            dialog.addNumericField(chLabel + " Saturation %", defaultSat);

            // Custom Min-Max (for Custom Min-Max method)
            String defaultMinMax = (i < baseConfig.customMinMax.length)
                    ? baseConfig.customMinMax[i] : "0";
            dialog.addStringField(chLabel + " Min-Max Range", defaultMinMax);
        }

        // -- Background Subtraction --
        dialog.addHeader("Background Subtraction");
        dialog.addHelpText("Select a channel to use as background reference. "
                + "Toggle which channels to subtract it from.");

        // Build background channel choices: "None" + channel names
        String[] bgChoices = new String[nChannels + 1];
        bgChoices[0] = "None";
        for (int i = 0; i < nChannels; i++) {
            bgChoices[i + 1] = (i < baseConfig.channelNames.length)
                    ? baseConfig.channelNames[i] : "Channel " + (i + 1);
        }
        String defaultBg = baseConfig.backgroundChannel != null
                ? baseConfig.backgroundChannel : "None";
        dialog.addChoice("Background Channel", bgChoices, defaultBg);

        // Per-channel subtract toggles
        List<String> subtractedList = baseConfig.subtractedChannels != null
                ? Arrays.asList(baseConfig.subtractedChannels)
                : new ArrayList<>();
        for (int i = 0; i < nChannels; i++) {
            String chName = (i < baseConfig.channelNames.length)
                    ? baseConfig.channelNames[i] : "Channel " + (i + 1);
            boolean defaultSubtract = subtractedList.contains(chName);
            dialog.addToggle("Subtract from " + chName, defaultSubtract);
        }

        // -- Channel Merging --
        dialog.addHeader("Channel Merging");
        dialog.addHelpText("Create composite images from multiple channels. "
                + "Custom merges use comma-separated pairs (e.g., \"2-4,3-4\").");
        dialog.addToggle("Create full merge", baseConfig.createMerge);
        String defaultMergeSpec = baseConfig.mergeChannels != null
                ? baseConfig.mergeChannels : "";
        dialog.addStringField("Custom merges", defaultMergeSpec);

        // -- Export Options --
        dialog.addHeader("Export Options");
        dialog.addToggle("Save TIFFs", baseConfig.saveTiffs);
        dialog.addToggle("Save PNGs", baseConfig.savePngs);
        dialog.addToggle("Convert to 8-bit", baseConfig.convert8bit);

        // ---- Show dialog ----
        dialog.showDialog();
        if (dialog.wasCanceled()) {
            IJ.log("Configuration cancelled by user.");
            return;
        }

        // ---- Step 5: Read values from dialog ----
        EchoConfig config = new EchoConfig();
        config.channelNames = new String[nChannels];
        config.channelColors = new String[nChannels];
        config.processingMethods = new int[nChannels];
        config.automaticContrast = new double[nChannels];
        config.customMinMax = new String[nChannels];

        for (int i = 0; i < nChannels; i++) {
            config.channelNames[i] = dialog.getNextString();       // name
            config.channelColors[i] = dialog.getNextChoice();      // color
            String methodStr = dialog.getNextChoice();             // processing method
            config.processingMethods[i] = methodStringToInt(methodStr);
            config.automaticContrast[i] = dialog.getNextNumber();  // saturation %
            config.customMinMax[i] = dialog.getNextString();       // min-max range
        }

        // Background subtraction
        config.backgroundChannel = dialog.getNextChoice();

        List<String> subtracted = new ArrayList<>();
        for (int i = 0; i < nChannels; i++) {
            if (dialog.getNextBoolean()) {
                subtracted.add(config.channelNames[i]);
            }
        }
        config.subtractedChannels = subtracted.toArray(new String[0]);

        // Merging
        config.createMerge = dialog.getNextBoolean();
        config.mergeChannels = dialog.getNextString();

        // Export
        config.saveTiffs = dialog.getNextBoolean();
        config.savePngs = dialog.getNextBoolean();
        config.convert8bit = dialog.getNextBoolean();

        // Carry over stitching params from base config
        config.tileOverlapPercent = baseConfig.tileOverlapPercent;
        config.stitchingRegressionThreshold = baseConfig.stitchingRegressionThreshold;

        // ---- Step 6: Save config ----
        EchoConfigIO.save(config, directory);
        IJ.log("Configuration saved to: " + directory);

        if (verbose) {
            IJ.log("  Channels: " + config.getChannelCount());
            for (int i = 0; i < config.getChannelCount(); i++) {
                IJ.log("    " + (i + 1) + ": " + config.channelNames[i]
                        + " [" + config.channelColors[i] + "] method="
                        + METHOD_OPTIONS[config.processingMethods[i]]);
            }
            IJ.log("  Background: " + config.backgroundChannel);
            IJ.log("  Merge: " + config.createMerge
                    + (config.mergeChannels.isEmpty() ? "" : " custom=" + config.mergeChannels));
            IJ.log("  Export: TIFF=" + config.saveTiffs
                    + " PNG=" + config.savePngs + " 8-bit=" + config.convert8bit);
        }

        IJ.log("=== Configuration Complete ===");
    }

    /**
     * Convert a method display string to the integer code used by EchoConfig.
     */
    private static int methodStringToInt(String method) {
        if (method == null) return 0;
        switch (method) {
            case "Manual":         return 1;
            case "Automatic":      return 2;
            case "Custom Min-Max": return 3;
            default:               return 0; // None
        }
    }

    /**
     * Find the matching color in the options array, falling back to "Grey".
     */
    private static String findColor(String color) {
        if (color == null) return "Grey";
        for (String opt : COLOR_OPTIONS) {
            if (opt.equalsIgnoreCase(color) || opt.equalsIgnoreCase(color.replace("Grays", "Grey"))) {
                return opt;
            }
        }
        // Handle "Grays" from EchoConfig.mapHexToLut
        if ("Grays".equalsIgnoreCase(color) || "Gray".equalsIgnoreCase(color)) {
            return "Grey";
        }
        return "Grey";
    }

    /**
     * Ensure config arrays are at least the given size, padding with defaults.
     */
    private static void ensureArraySize(EchoConfig config, int size) {
        if (config.channelNames == null || config.channelNames.length < size) {
            String[] names = new String[size];
            for (int i = 0; i < size; i++) {
                names[i] = (config.channelNames != null && i < config.channelNames.length)
                        ? config.channelNames[i] : "Channel " + (i + 1);
            }
            config.channelNames = names;
        }
        if (config.channelColors == null || config.channelColors.length < size) {
            String[] colors = new String[size];
            for (int i = 0; i < size; i++) {
                colors[i] = (config.channelColors != null && i < config.channelColors.length)
                        ? config.channelColors[i] : "Grey";
            }
            config.channelColors = colors;
        }
        if (config.processingMethods == null || config.processingMethods.length < size) {
            int[] methods = new int[size];
            for (int i = 0; i < size; i++) {
                methods[i] = (config.processingMethods != null && i < config.processingMethods.length)
                        ? config.processingMethods[i] : 0;
            }
            config.processingMethods = methods;
        }
        if (config.automaticContrast == null || config.automaticContrast.length < size) {
            double[] contrast = new double[size];
            for (int i = 0; i < size; i++) {
                contrast[i] = (config.automaticContrast != null && i < config.automaticContrast.length)
                        ? config.automaticContrast[i] : 0.35;
            }
            config.automaticContrast = contrast;
        }
        if (config.customMinMax == null || config.customMinMax.length < size) {
            String[] minMax = new String[size];
            for (int i = 0; i < size; i++) {
                minMax[i] = (config.customMinMax != null && i < config.customMinMax.length)
                        ? config.customMinMax[i] : "0";
            }
            config.customMinMax = minMax;
        }
    }

    /**
     * Merge processing-related fields from a legacy config onto a base config.
     * Legacy values override base values where they are non-default.
     */
    private static void mergeConfigs(EchoConfig base, EchoConfig legacy) {
        int n = base.getChannelCount();

        // Override processing methods if legacy has them set
        if (legacy.processingMethods != null) {
            for (int i = 0; i < Math.min(n, legacy.processingMethods.length); i++) {
                if (legacy.processingMethods[i] != 0) {
                    base.processingMethods[i] = legacy.processingMethods[i];
                }
            }
        }

        // Override automatic contrast if non-default
        if (legacy.automaticContrast != null) {
            for (int i = 0; i < Math.min(n, legacy.automaticContrast.length); i++) {
                if (legacy.automaticContrast[i] != 0.35) {
                    base.automaticContrast[i] = legacy.automaticContrast[i];
                }
            }
        }

        // Override custom min-max if set
        if (legacy.customMinMax != null) {
            for (int i = 0; i < Math.min(n, legacy.customMinMax.length); i++) {
                if (!"0".equals(legacy.customMinMax[i])) {
                    base.customMinMax[i] = legacy.customMinMax[i];
                }
            }
        }

        // Override background settings
        if (legacy.backgroundChannel != null && !"None".equals(legacy.backgroundChannel)) {
            base.backgroundChannel = legacy.backgroundChannel;
        }
        if (legacy.subtractedChannels != null && legacy.subtractedChannels.length > 0) {
            base.subtractedChannels = legacy.subtractedChannels;
        }

        // Override merge and export settings
        if (legacy.createMerge) {
            base.createMerge = true;
        }
        if (legacy.mergeChannels != null && !legacy.mergeChannels.isEmpty()) {
            base.mergeChannels = legacy.mergeChannels;
        }

        base.saveTiffs = legacy.saveTiffs;
        base.savePngs = legacy.savePngs;
        base.convert8bit = legacy.convert8bit;
    }
}
