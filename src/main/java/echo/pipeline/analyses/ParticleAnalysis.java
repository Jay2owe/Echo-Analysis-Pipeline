package echo.pipeline.analyses;

import echo.pipeline.echo.EchoConfig;
import echo.pipeline.echo.EchoConfigIO;
import echo.pipeline.io.CsvExporter;
import echo.pipeline.report.QualityReport;
import echo.pipeline.ui.PipelineDialog;
import ij.IJ;
import ij.ImagePlus;
import ij.measure.Measurements;
import ij.measure.ResultsTable;
import ij.plugin.filter.ParticleAnalyzer;
import ij.process.ImageProcessor;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Particle detection and quantification analysis.
 *
 * <p>Detects particles/objects in processed channel images using thresholding
 * and ImageJ's ParticleAnalyzer. Supports configurable size filtering,
 * threshold methods, edge exclusion, hole inclusion, and watershed separation.
 *
 * <p>Output is written to {@code directory/Data Analysis/Particles/} as
 * per-channel CSV files and a summary CSV.
 */
public class ParticleAnalysis implements Analysis {

    private static final String[] THRESHOLD_METHODS = {"Manual", "Otsu", "Default"};

    private static final int PA_MEASUREMENTS =
            Measurements.AREA | Measurements.MEAN | Measurements.INTEGRATED_DENSITY
            | Measurements.CENTROID | Measurements.PERIMETER | Measurements.SHAPE_DESCRIPTORS;

    private final boolean verbose;
    private final boolean qcReport;

    /**
     * @param verbose  whether to print verbose log output
     * @param qcReport whether to generate a quality report
     */
    public ParticleAnalysis(boolean verbose, boolean qcReport) {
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
        IJ.log("=== Particle Analysis ===");
        IJ.log("Directory: " + directory);

        if (qcReport) {
            QualityReport.getInstance().startAnalysis("Particle Analysis");
        }

        // ---- Step 1: Load config ----
        EchoConfig config = EchoConfigIO.load(directory);
        if (config == null) {
            IJ.log("ERROR: No configuration found. Run 'Configure Channels' first.");
            return;
        }

        int nChannels = config.getChannelCount();
        if (nChannels == 0) {
            IJ.log("ERROR: No channels configured.");
            return;
        }

        // ---- Step 2: Show dialog ----
        PipelineDialog dialog = new PipelineDialog("Particle Analysis");
        dialog.addHeader("Particle Analysis");
        dialog.addHelpText("Configure particle detection parameters for each channel.");

        // Per-channel settings
        for (int i = 0; i < nChannels; i++) {
            String chName = config.channelNames[i];
            dialog.addHeader("Channel " + (i + 1) + ": " + chName);
            dialog.addToggle("Analyze " + chName, true);
            dialog.addNumericField(chName + " Min particle size (um^2)", 10);
            dialog.addNumericField(chName + " Max particle size (um^2)", 10000);
            dialog.addChoice(chName + " Threshold method", THRESHOLD_METHODS, "Otsu");
            dialog.addNumericField(chName + " Manual threshold value", 0);
        }

        // Global settings
        dialog.addHeader("Global Settings");
        dialog.addToggle("Exclude on edges", true);
        dialog.addToggle("Include holes", false);
        dialog.addToggle("Watershed separation", true);

        dialog.showDialog();
        if (dialog.wasCanceled()) {
            IJ.log("Particle Analysis cancelled by user.");
            return;
        }

        // ---- Read dialog values ----
        boolean[] analyzeChannel = new boolean[nChannels];
        double[] minSize = new double[nChannels];
        double[] maxSize = new double[nChannels];
        String[] thresholdMethod = new String[nChannels];
        double[] manualThreshold = new double[nChannels];

        for (int i = 0; i < nChannels; i++) {
            analyzeChannel[i] = dialog.getNextBoolean();
            minSize[i] = dialog.getNextNumber();
            maxSize[i] = dialog.getNextNumber();
            thresholdMethod[i] = dialog.getNextChoice();
            manualThreshold[i] = dialog.getNextNumber();
        }

        boolean excludeEdges = dialog.getNextBoolean();
        boolean includeHoles = dialog.getNextBoolean();
        boolean watershed = dialog.getNextBoolean();

        // Log QC parameters
        if (qcReport) {
            for (int i = 0; i < nChannels; i++) {
                if (analyzeChannel[i]) {
                    QualityReport qr = QualityReport.getInstance();
                    qr.addParameter("Particle Analysis", config.channelNames[i] + "_minSize", String.valueOf(minSize[i]));
                    qr.addParameter("Particle Analysis", config.channelNames[i] + "_maxSize", String.valueOf(maxSize[i]));
                    qr.addParameter("Particle Analysis", config.channelNames[i] + "_threshold", thresholdMethod[i]);
                    qr.addParameter("Particle Analysis", config.channelNames[i] + "_manualThreshold", String.valueOf(manualThreshold[i]));
                }
            }
            QualityReport qr = QualityReport.getInstance();
            qr.addParameter("Particle Analysis", "excludeEdges", String.valueOf(excludeEdges));
            qr.addParameter("Particle Analysis", "includeHoles", String.valueOf(includeHoles));
            qr.addParameter("Particle Analysis", "watershed", String.valueOf(watershed));
        }

        // ---- Step 3: Process images ----
        String outputBase = directory + File.separator + "Data Analysis" + File.separator + "Particles";
        new File(outputBase).mkdirs();

        // Find the output images directory
        String imagesDir = directory + File.separator + "Output" + File.separator + "Images";
        if (!new File(imagesDir).isDirectory()) {
            // Fall back to looking directly for Images directory
            imagesDir = directory + File.separator + "Images";
        }
        if (!new File(imagesDir).isDirectory()) {
            IJ.log("ERROR: No output images directory found. Run 'Visualisation' first.");
            if (qcReport) {
                QualityReport.getInstance().endAnalysis("Particle Analysis");
            }
            return;
        }

        // Discover region subdirectories (or treat the images dir itself as a single region)
        List<File> regionDirs = discoverRegions(imagesDir);
        if (regionDirs.isEmpty()) {
            IJ.log("ERROR: No image regions found in: " + imagesDir);
            if (qcReport) {
                QualityReport.getInstance().endAnalysis("Particle Analysis");
            }
            return;
        }

        // Summary data across all regions and channels
        List<String[]> summaryRows = new ArrayList<>();

        int totalRegions = regionDirs.size();
        int regionCount = 0;

        for (File regionDir : regionDirs) {
            regionCount++;
            String regionName = regionDir.getName();
            IJ.log("Processing region " + regionCount + "/" + totalRegions + ": " + regionName);
            IJ.showProgress(regionCount - 1, totalRegions);

            for (int ch = 0; ch < nChannels; ch++) {
                if (!analyzeChannel[ch]) continue;

                String channelName = config.channelNames[ch];
                if (verbose) {
                    IJ.log("  Channel: " + channelName);
                }

                // Find the channel image file
                ImagePlus channelImp = findAndOpenChannelImage(regionDir, ch, channelName);
                if (channelImp == null) {
                    IJ.log("  WARNING: Could not find image for channel: " + channelName
                            + " in " + regionDir.getAbsolutePath());
                    continue;
                }

                try {
                    // Duplicate for processing
                    ImagePlus workImp = channelImp.duplicate();
                    workImp.setTitle("PA_" + channelName + "_" + regionName);

                    // Pre-processing
                    ImageProcessor ip = workImp.getProcessor();
                    ip.blurGaussian(2.0);
                    IJ.run(workImp, "Subtract Background...", "rolling=50");
                    IJ.run(workImp, "Median...", "radius=2");

                    // Get total image area for % area calculation
                    double imageArea = workImp.getWidth() * workImp.getHeight();
                    // Convert to calibrated area if calibration exists
                    double pixelArea = workImp.getCalibration().pixelWidth
                            * workImp.getCalibration().pixelHeight;
                    double totalCalibratedArea = imageArea * pixelArea;

                    // Apply threshold
                    if ("Manual".equals(thresholdMethod[ch])) {
                        ip.setThreshold(manualThreshold[ch], ip.getMax(),
                                ImageProcessor.NO_LUT_UPDATE);
                    } else {
                        String method = thresholdMethod[ch]; // "Otsu" or "Default"
                        ip.setAutoThreshold(method);
                    }

                    // Convert to mask
                    IJ.run(workImp, "Convert to Mask", "");

                    // Watershed separation
                    if (watershed) {
                        IJ.run(workImp, "Watershed", "");
                    }

                    // QC thumbnail capture
                    if (qcReport) {
                        QualityReport.getInstance().captureQCThumbnail(
                                workImp, channelName, regionName);
                    }

                    // Configure ParticleAnalyzer options
                    int options = ParticleAnalyzer.SHOW_NONE;
                    if (excludeEdges) {
                        options |= ParticleAnalyzer.EXCLUDE_EDGE_PARTICLES;
                    }
                    if (includeHoles) {
                        options |= ParticleAnalyzer.INCLUDE_HOLES;
                    }

                    // Create local ResultsTable (not the global one)
                    ResultsTable rt = new ResultsTable();

                    ParticleAnalyzer pa = new ParticleAnalyzer(
                            options, PA_MEASUREMENTS, rt,
                            minSize[ch], maxSize[ch]);

                    pa.analyze(workImp);

                    // Collect results
                    int particleCount = rt.getCounter();
                    if (verbose) {
                        IJ.log("    Particles found: " + particleCount);
                    }

                    // Export per-channel CSV
                    String[] headers = {"Particle", "Area", "Circularity", "IntDen",
                            "Mean", "X", "Y", "Perimeter"};
                    List<String[]> rows = new ArrayList<>();

                    double totalArea = 0;
                    double totalIntDen = 0;
                    double totalCircularity = 0;

                    for (int p = 0; p < particleCount; p++) {
                        String[] row = new String[8];
                        row[0] = String.valueOf(p + 1);
                        row[1] = formatValue(rt.getValue("Area", p));
                        row[2] = formatValue(rt.getValue("Circ.", p));
                        row[3] = formatValue(rt.getValue("IntDen", p));
                        row[4] = formatValue(rt.getValue("Mean", p));
                        row[5] = formatValue(rt.getValue("X", p));
                        row[6] = formatValue(rt.getValue("Y", p));
                        row[7] = formatValue(rt.getValue("Perim.", p));
                        rows.add(row);

                        totalArea += rt.getValue("Area", p);
                        totalIntDen += rt.getValue("IntDen", p);
                        totalCircularity += rt.getValue("Circ.", p);
                    }

                    String csvPath = outputBase + File.separator
                            + regionName + "_" + channelName + "_Particles.csv";
                    CsvExporter.writeTable(csvPath, headers, rows);

                    // Calculate summary statistics
                    double meanArea = (particleCount > 0) ? totalArea / particleCount : 0;
                    double percentArea = (totalCalibratedArea > 0)
                            ? (totalArea / totalCalibratedArea) * 100.0 : 0;

                    String[] summaryRow = new String[6];
                    summaryRow[0] = channelName;
                    summaryRow[1] = regionName;
                    summaryRow[2] = String.valueOf(particleCount);
                    summaryRow[3] = formatValue(meanArea);
                    summaryRow[4] = formatValue(percentArea);
                    summaryRow[5] = formatValue(totalIntDen);
                    summaryRows.add(summaryRow);

                    if (verbose) {
                        IJ.log("    Mean Area: " + formatValue(meanArea));
                        IJ.log("    % Area Coverage: " + formatValue(percentArea));
                        IJ.log("    Total IntDen: " + formatValue(totalIntDen));
                    }

                    // Clean up
                    workImp.close();
                } finally {
                    channelImp.close();
                }
            }
        }

        // ---- Step 4: Export summary CSV ----
        String[] summaryHeaders = {"Channel", "Region", "Count", "Mean_Area",
                "Percent_Area", "Total_IntDen"};
        String summaryPath = outputBase + File.separator + "Summary.csv";
        CsvExporter.writeTable(summaryPath, summaryHeaders, summaryRows);

        IJ.showProgress(1.0);
        IJ.log("Particle Analysis complete. Results saved to: " + outputBase);

        if (qcReport) {
            QualityReport.getInstance().endAnalysis("Particle Analysis");
        }
    }

    /**
     * Discover region subdirectories within the images directory.
     * If no subdirectories exist, treat the images directory itself as a single region.
     */
    private List<File> discoverRegions(String imagesDir) {
        List<File> regions = new ArrayList<>();
        File dir = new File(imagesDir);
        File[] children = dir.listFiles();

        if (children != null) {
            // Check if there are subdirectories (regions)
            boolean hasSubdirs = false;
            for (File child : children) {
                if (child.isDirectory() && !child.getName().startsWith(".")) {
                    hasSubdirs = true;
                    regions.add(child);
                }
            }

            // If no subdirectories, use the images dir itself
            if (!hasSubdirs) {
                regions.add(dir);
            }
        }

        return regions;
    }

    /**
     * Find and open a channel image file within a region directory.
     * Looks for files matching the naming convention: {index}_{channelName}.tif
     * or {index}_{channelName}.png, falling back to name-only matching.
     *
     * @param regionDir   the region directory to search
     * @param channelIdx  0-based channel index
     * @param channelName the channel name
     * @return opened ImagePlus, or null if not found
     */
    private ImagePlus findAndOpenChannelImage(File regionDir, int channelIdx, String channelName) {
        String sanitized = channelName.replaceAll("[^a-zA-Z0-9._-]", "_");

        // Try standard naming convention: {1-based index}_{name}.tif
        String prefix = (channelIdx + 1) + "_" + sanitized;
        File[] files = regionDir.listFiles();
        if (files == null) return null;

        // First pass: exact prefix match
        for (File f : files) {
            String name = f.getName();
            if ((name.startsWith(prefix + ".") || name.startsWith(prefix + "_"))
                    && (name.endsWith(".tif") || name.endsWith(".tiff") || name.endsWith(".png"))) {
                ImagePlus imp = IJ.openImage(f.getAbsolutePath());
                if (imp != null) return imp;
            }
        }

        // Second pass: channel name anywhere in filename
        for (File f : files) {
            String name = f.getName().toLowerCase();
            if (name.contains(channelName.toLowerCase())
                    && (name.endsWith(".tif") || name.endsWith(".tiff") || name.endsWith(".png"))
                    && !name.contains("merge")) {
                ImagePlus imp = IJ.openImage(f.getAbsolutePath());
                if (imp != null) return imp;
            }
        }

        return null;
    }

    /**
     * Format a double value for CSV output, removing unnecessary trailing zeros.
     */
    private static String formatValue(double value) {
        if (Double.isNaN(value)) return "";
        if (Double.isInfinite(value)) return value > 0 ? "Infinity" : "-Infinity";
        if (value == Math.floor(value) && !Double.isInfinite(value)) {
            return String.format("%.0f", value);
        }
        String formatted = String.format("%.4f", value);
        formatted = formatted.replaceAll("0+$", "");
        formatted = formatted.replaceAll("\\.$", "");
        return formatted;
    }
}
