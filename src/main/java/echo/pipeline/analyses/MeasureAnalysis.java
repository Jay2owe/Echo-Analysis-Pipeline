package echo.pipeline.analyses;

import echo.pipeline.echo.EchoConfig;
import echo.pipeline.echo.EchoConfigIO;
import echo.pipeline.echo.EchoDataset;
import echo.pipeline.echo.DatasetType;
import echo.pipeline.image.ThreadSafeMeasure;
import echo.pipeline.image.ThreadSafeMeasure.MeasurementResult;
import echo.pipeline.io.CsvExporter;
import echo.pipeline.roi.RoiIO;
import echo.pipeline.ui.PipelineDialog;

import ij.IJ;
import ij.ImagePlus;
import ij.gui.Roi;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fluorescence intensity measurement within saved ROI sets.
 *
 * <p>Supports standard measurements, thresholded measurements, and
 * CTCF (Corrected Total Cell Fluorescence) with background subtraction.
 * Results are exported as per-channel CSV files.
 */
public class MeasureAnalysis implements Analysis {

    private final boolean verbose;
    private final boolean qcReport;

    /**
     * @param verbose  whether to print verbose log output
     * @param qcReport whether to generate a quality report
     */
    public MeasureAnalysis(boolean verbose, boolean qcReport) {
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
        // 1. Load config
        EchoConfig config = EchoConfigIO.load(directory);
        if (config == null) {
            IJ.log("ERROR: No config found in " + directory);
            return;
        }

        // Discover dataset for type classification
        EchoDataset dataset = EchoDataset.discover(directory);
        if (dataset == null) {
            IJ.log("ERROR: Could not discover Echo dataset in " + directory);
            return;
        }

        // 2. List available ROI sets
        String[] roiSetFiles = RoiIO.listRoiSets(directory);
        if (roiSetFiles.length == 0) {
            IJ.log("ERROR: No ROI sets found in " + directory + "/ROIs/");
            return;
        }

        // Strip .zip extension for display
        String[] roiSetNames = new String[roiSetFiles.length];
        for (int i = 0; i < roiSetFiles.length; i++) {
            String name = roiSetFiles[i];
            roiSetNames[i] = name.toLowerCase().endsWith(".zip")
                    ? name.substring(0, name.length() - 4) : name;
        }

        // 3. Show dialog
        PipelineDialog dialog = new PipelineDialog("Measure ROI Intensities");

        dialog.addHeader("ROI Selection");
        for (String roiSetName : roiSetNames) {
            dialog.addToggle(roiSetName, true);
        }

        dialog.addHeader("Measurement Options");
        for (String channelName : config.channelNames) {
            dialog.addToggle("Measure " + channelName, true);
        }

        dialog.addToggle("Use threshold", false);
        dialog.addNumericField("Min threshold value", 0);
        dialog.addNumericField("Max threshold value", 65535);

        dialog.addToggle("Background ROI for CTCF", false);

        dialog.addHeader("Batch Options");
        dialog.addToggle("Combine results from all regions", false);

        dialog.showDialog();

        if (dialog.wasCanceled()) {
            IJ.log("Measure analysis canceled by user.");
            return;
        }

        // Read dialog values: ROI set toggles
        List<String> selectedRoiSets = new ArrayList<>();
        for (String roiSetName : roiSetNames) {
            if (dialog.getNextBoolean()) {
                selectedRoiSets.add(roiSetName);
            }
        }

        // Channel measurement toggles
        List<Integer> selectedChannelIndices = new ArrayList<>();
        List<String> selectedChannelNames = new ArrayList<>();
        for (int i = 0; i < config.channelNames.length; i++) {
            if (dialog.getNextBoolean()) {
                selectedChannelIndices.add(i);
                selectedChannelNames.add(config.channelNames[i]);
            }
        }

        boolean useThreshold = dialog.getNextBoolean();
        double minThreshold = dialog.getNextNumber();
        double maxThreshold = dialog.getNextNumber();
        boolean useBackground = dialog.getNextBoolean();
        boolean combineResults = dialog.getNextBoolean();

        if (selectedRoiSets.isEmpty()) {
            IJ.log("WARNING: No ROI sets selected. Nothing to measure.");
            return;
        }
        if (selectedChannelIndices.isEmpty()) {
            IJ.log("WARNING: No channels selected. Nothing to measure.");
            return;
        }

        if (verbose) {
            IJ.log("Selected ROI sets: " + selectedRoiSets);
            IJ.log("Selected channels: " + selectedChannelNames);
            IJ.log("Threshold: " + useThreshold + " [" + minThreshold + ", " + maxThreshold + "]");
            IJ.log("Background CTCF: " + useBackground);
            IJ.log("Combine results: " + combineResults);
        }

        // Prepare output directory
        String outputDir = directory + File.separator + "Data Analysis"
                + File.separator + "ROI Intensities";
        new File(outputDir).mkdirs();

        // 4. Process each selected ROI set
        for (String roiSetName : selectedRoiSets) {
            IJ.log("Processing ROI set: " + roiSetName);

            Roi[] rois;
            try {
                rois = RoiIO.loadRoiSet(directory, roiSetName);
            } catch (IOException e) {
                IJ.log("ERROR: Failed to load ROI set '" + roiSetName + "': " + e.getMessage());
                continue;
            }

            if (rois.length == 0) {
                IJ.log("WARNING: ROI set '" + roiSetName + "' contains no ROIs. Skipping.");
                continue;
            }

            // Identify background ROI if CTCF is enabled (last ROI in the set)
            Roi bgRoi = null;
            Roi[] measureRois = rois;
            if (useBackground) {
                if (rois.length < 2) {
                    IJ.log("WARNING: Background CTCF requires at least 2 ROIs (signal + background). "
                            + "Using all ROIs without background correction.");
                } else {
                    bgRoi = rois[rois.length - 1];
                    measureRois = Arrays.copyOf(rois, rois.length - 1);
                    if (verbose) {
                        IJ.log("  Background ROI: " + bgRoi.getName());
                    }
                }
            }

            // Find image directories/files based on dataset type
            List<ImageLocation> imageLocations = findImageLocations(
                    directory, dataset.getType());

            if (imageLocations.isEmpty()) {
                IJ.log("WARNING: No processed images found for measurement.");
                continue;
            }

            // For each selected channel, measure across all images
            for (int ci = 0; ci < selectedChannelIndices.size(); ci++) {
                int chIdx = selectedChannelIndices.get(ci);
                String channelName = selectedChannelNames.get(ci);
                String channelFilePrefix = (chIdx + 1) + "_" + channelName;

                // Accumulators for this channel across all images/regions
                List<Double> allIntDen = new ArrayList<>();
                List<Double> allArea = new ArrayList<>();
                List<Double> allRawIntDen = new ArrayList<>();
                List<Double> allCtcf = new ArrayList<>();
                List<String> allRoiNames = new ArrayList<>();

                for (ImageLocation loc : imageLocations) {
                    File channelFile = findChannelFile(loc.directory, channelFilePrefix);
                    if (channelFile == null) {
                        if (verbose) {
                            IJ.log("  WARNING: Channel file not found for '"
                                    + channelFilePrefix + "' in " + loc.directory);
                        }
                        continue;
                    }

                    ImagePlus imp = IJ.openImage(channelFile.getAbsolutePath());
                    if (imp == null) {
                        IJ.log("WARNING: Could not open: " + channelFile.getAbsolutePath());
                        continue;
                    }

                    if (verbose) {
                        IJ.log("  Measuring " + channelName + " in " + loc.name);
                    }

                    // Measure each ROI
                    for (Roi roi : measureRois) {
                        MeasurementResult result;

                        if (useThreshold) {
                            result = ThreadSafeMeasure.measureThresholded(
                                    imp, roi, minThreshold, maxThreshold);
                        } else if (bgRoi != null) {
                            result = ThreadSafeMeasure.measureWithBackground(
                                    imp, roi, bgRoi);
                        } else {
                            result = ThreadSafeMeasure.measure(imp, roi);
                        }

                        allIntDen.add(result.intDen);
                        allArea.add(result.area);
                        allRawIntDen.add(result.rawIntDen);
                        allCtcf.add(result.ctcf);

                        // Prefix ROI name with region/image name for context
                        String roiLabel = loc.name + "_" + roi.getName();
                        allRoiNames.add(roiLabel);

                        if (verbose) {
                            IJ.log("    " + roi.getName() + ": IntDen="
                                    + String.format("%.2f", result.intDen)
                                    + ", Area=" + String.format("%.2f", result.area)
                                    + ", CTCF=" + String.format("%.2f", result.ctcf));
                        }
                    }

                    imp.close();
                }

                // 5. Export per-channel CSV
                if (!allIntDen.isEmpty()) {
                    String csvFileName = sanitize(roiSetName) + "_" + sanitize(channelName) + ".csv";
                    String csvPath = outputDir + File.separator + csvFileName;

                    CsvExporter.writeMeasurementTable(
                            csvPath, channelName,
                            allIntDen, allArea, allRawIntDen, allCtcf, allRoiNames);

                    IJ.log("  Results saved: " + csvPath + " (" + allIntDen.size() + " measurements)");

                    // 6. Combine results if requested
                    if (combineResults) {
                        String masterCsvPath = outputDir + File.separator
                                + "Combined_" + sanitize(channelName) + ".csv";
                        CsvExporter.appendRows(csvPath, masterCsvPath);

                        if (verbose) {
                            IJ.log("  Appended to master CSV: " + masterCsvPath);
                        }
                    }
                } else {
                    IJ.log("  WARNING: No measurements collected for channel '"
                            + channelName + "' in ROI set '" + roiSetName + "'.");
                }
            }
        }

        IJ.log("Measure analysis complete.");
    }

    // ---------------------------------------------------------------
    //  Internal helpers
    // ---------------------------------------------------------------

    /**
     * Represents a location containing processed channel images.
     */
    private static class ImageLocation {
        final String directory;
        final String name;

        ImageLocation(String directory, String name) {
            this.directory = directory;
            this.name = name;
        }
    }

    /**
     * Find all image locations (directories containing channel files)
     * based on dataset type.
     *
     * <p>For TILE datasets: returns the single Tiles/ directory.
     * For IMAGE datasets: returns each region subdirectory under Images/.
     */
    private List<ImageLocation> findImageLocations(String directory, DatasetType type) {
        List<ImageLocation> locations = new ArrayList<>();

        if (type == DatasetType.TILE || type == DatasetType.TILE_STACK) {
            File tilesDir = new File(directory, "Tiles");
            if (tilesDir.isDirectory()) {
                locations.add(new ImageLocation(
                        tilesDir.getAbsolutePath(), "Tiles"));
            }
        } else {
            File imagesDir = new File(directory, "Images");
            if (imagesDir.isDirectory()) {
                File[] regionDirs = imagesDir.listFiles(File::isDirectory);
                if (regionDirs != null) {
                    Arrays.sort(regionDirs);
                    for (File regionDir : regionDirs) {
                        locations.add(new ImageLocation(
                                regionDir.getAbsolutePath(), regionDir.getName()));
                    }
                }
            }
        }

        return locations;
    }

    /**
     * Find the channel image file in a directory by its filename prefix.
     *
     * @param dirPath           path to the directory to search
     * @param channelFilePrefix expected prefix (e.g. "1_DAPI")
     * @return the first matching image file, or null if not found
     */
    private File findChannelFile(String dirPath, String channelFilePrefix) {
        File dir = new File(dirPath);
        if (!dir.isDirectory()) return null;

        File[] files = dir.listFiles((d, name) ->
                name.startsWith(channelFilePrefix) && isImageFile(name));

        if (files != null && files.length > 0) {
            Arrays.sort(files);
            return files[0];
        }
        return null;
    }

    /**
     * Check if a filename has a recognized image extension.
     */
    private boolean isImageFile(String name) {
        String lower = name.toLowerCase();
        return lower.endsWith(".tif") || lower.endsWith(".tiff") || lower.endsWith(".png");
    }

    /**
     * Sanitize a string for use as a filename component.
     */
    private String sanitize(String name) {
        if (name == null || name.isEmpty()) return "unnamed";
        return name.replaceAll("[^a-zA-Z0-9._\\- ]", "_");
    }
}
