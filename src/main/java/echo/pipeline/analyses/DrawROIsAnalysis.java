package echo.pipeline.analyses;

import echo.pipeline.echo.EchoConfig;
import echo.pipeline.echo.EchoConfigIO;
import echo.pipeline.echo.EchoDataset;
import echo.pipeline.echo.DatasetType;
import echo.pipeline.echo.ScanInfo;
import echo.pipeline.io.CsvExporter;
import echo.pipeline.io.ImageExporter;
import echo.pipeline.roi.RoiIO;
import echo.pipeline.roi.RoiOps;
import echo.pipeline.ui.PipelineDialog;

import ij.IJ;
import ij.ImagePlus;
import ij.gui.Roi;
import ij.gui.WaitForUserDialog;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Interactive ROI drawing analysis.
 *
 * <p>Guides the user through drawing freehand ROIs on each processed image,
 * then saves the ROIs as a zip set and exports their properties (area,
 * bounding box) as CSV.
 */
public class DrawROIsAnalysis implements Analysis {

    private final boolean verbose;
    private final boolean qcReport;

    /**
     * @param verbose  whether to print verbose log output
     * @param qcReport whether to generate a quality report
     */
    public DrawROIsAnalysis(boolean verbose, boolean qcReport) {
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

        // Discover dataset for pixel calibration and type
        EchoDataset dataset = EchoDataset.discover(directory);
        if (dataset == null) {
            IJ.log("ERROR: Could not discover Echo dataset in " + directory);
            return;
        }
        ScanInfo scanInfo = dataset.getScanInfo();
        double pixelWidth = scanInfo.getMicronsPerPixelX();
        double pixelHeight = scanInfo.getMicronsPerPixelY();

        // 2. Show dialog
        PipelineDialog dialog = new PipelineDialog("Draw ROIs");
        dialog.addHeader("ROI Drawing Settings");
        dialog.addStringField("ROI set name", "ROI Set 1");
        dialog.addChoice("Channel to display", config.channelNames,
                config.channelNames.length > 0 ? config.channelNames[0] : null);
        dialog.addNumericField("Number of ROIs per image", 1);
        dialog.showDialog();

        if (dialog.wasCanceled()) {
            IJ.log("Draw ROIs canceled by user.");
            return;
        }

        String roiSetName = dialog.getNextString();
        String selectedChannel = dialog.getNextChoice();
        int roisPerImage = (int) dialog.getNextNumber();
        if (roisPerImage < 1) roisPerImage = 1;

        if (verbose) {
            IJ.log("ROI set: " + roiSetName + ", Channel: " + selectedChannel
                    + ", ROIs per image: " + roisPerImage);
        }

        // Determine channel index for filename lookup
        int channelIndex = -1;
        for (int i = 0; i < config.channelNames.length; i++) {
            if (config.channelNames[i].equals(selectedChannel)) {
                channelIndex = i;
                break;
            }
        }
        if (channelIndex < 0) {
            IJ.log("ERROR: Channel '" + selectedChannel + "' not found in config.");
            return;
        }
        // Channel files use 1-based index prefix: e.g. "1_DAPI.tif"
        String channelFilePrefix = (channelIndex + 1) + "_" + selectedChannel;

        // 3. Find processed images
        List<File> imageFiles = findProcessedImages(directory, dataset.getType(), channelFilePrefix);
        if (imageFiles.isEmpty()) {
            IJ.log("ERROR: No processed images found for channel '" + selectedChannel + "'.");
            return;
        }

        if (verbose) {
            IJ.log("Found " + imageFiles.size() + " image(s) to draw ROIs on.");
        }

        // 4. For each image, draw ROIs
        List<Roi> allRois = new ArrayList<>();
        List<String[]> csvRows = new ArrayList<>();

        // Prepare output directory for flattened overlay images
        String roiOverlayDir = directory + File.separator + "ROIs" + File.separator
                + sanitize(roiSetName) + "_overlays";
        new File(roiOverlayDir).mkdirs();

        for (File imageFile : imageFiles) {
            ImagePlus imp = IJ.openImage(imageFile.getAbsolutePath());
            if (imp == null) {
                IJ.log("WARNING: Could not open image: " + imageFile.getAbsolutePath());
                continue;
            }
            imp.show();

            String imageName = imageFile.getName();
            // Strip extension for display
            String baseName = imageName.contains(".")
                    ? imageName.substring(0, imageName.lastIndexOf('.'))
                    : imageName;

            for (int n = 1; n <= roisPerImage; n++) {
                // Set freehand tool
                IJ.setTool("freehand");

                // Prompt user
                WaitForUserDialog waitDialog = new WaitForUserDialog(
                        "Draw ROI",
                        "Draw ROI " + n + " on " + baseName + ", then click OK");
                waitDialog.show();

                // Get the drawn ROI
                Roi roi = imp.getRoi();
                if (roi == null) {
                    IJ.log("WARNING: No ROI drawn for ROI " + n + " on " + baseName + ". Skipping.");
                    continue;
                }

                // Name the ROI
                String roiName = "ROI_" + n + "_" + baseName;
                roi.setName(roiName);
                allRois.add(roi);

                // Measure area
                double area = RoiOps.measureArea(roi, pixelWidth, pixelHeight);
                java.awt.Rectangle bounds = roi.getBounds();

                // Create flattened overlay
                ImagePlus flattened = RoiOps.flattenRoiOverlay(imp, roi, Color.YELLOW);
                String flattenedPath = roiOverlayDir + File.separator + roiName + ".png";
                ImageExporter.saveAsPng(flattened, flattenedPath);
                flattened.close();

                // CSV row: ROI Name, Area (um2), Width, Height
                csvRows.add(new String[]{
                        roiName,
                        String.format("%.4f", area),
                        String.valueOf(bounds.width),
                        String.valueOf(bounds.height)
                });

                if (verbose) {
                    IJ.log("  " + roiName + " - Area: " + String.format("%.4f", area)
                            + " um^2, Bounds: " + bounds.width + "x" + bounds.height);
                }
            }

            imp.close();
        }

        if (allRois.isEmpty()) {
            IJ.log("WARNING: No ROIs were drawn. Nothing to save.");
            return;
        }

        // 5. Save all ROIs as zip
        String roiDir = directory + File.separator + "ROIs";
        new File(roiDir).mkdirs();
        String zipPath = roiDir + File.separator + sanitize(roiSetName) + ".zip";

        try {
            RoiIO.saveRoisToZip(allRois.toArray(new Roi[0]), zipPath);
            IJ.log("ROIs saved: " + zipPath + " (" + allRois.size() + " ROIs)");
        } catch (IOException e) {
            IJ.log("ERROR: Failed to save ROI zip: " + e.getMessage());
        }

        // 6. Save ROI properties CSV
        String csvPath = directory + File.separator + "Data Analysis" + File.separator
                + sanitize(roiSetName) + "_properties.csv";
        String[] headers = {"ROI Name", "Area (um2)", "Width", "Height"};
        CsvExporter.writeTable(csvPath, headers, csvRows);
        IJ.log("ROI properties CSV saved: " + csvPath);

        IJ.log("Draw ROIs analysis complete. " + allRois.size() + " ROIs saved to '"
                + roiSetName + "'.");
    }

    /**
     * Find processed channel images in the output directory structure.
     *
     * <p>For TILE/TILE_STACK datasets: looks in {@code directory/Tiles/} for files
     * matching the channel prefix. For IMAGE/IMAGE_STACK datasets: looks in
     * {@code directory/Images/<region>/} subdirectories.
     *
     * @param directory        dataset root directory
     * @param type             dataset type
     * @param channelFilePrefix the channel file prefix (e.g. "1_DAPI")
     * @return list of image files found
     */
    private List<File> findProcessedImages(String directory, DatasetType type,
                                           String channelFilePrefix) {
        List<File> results = new ArrayList<>();

        if (type == DatasetType.TILE || type == DatasetType.TILE_STACK) {
            // Tiled datasets: look in Tiles/
            File tilesDir = new File(directory, "Tiles");
            if (tilesDir.isDirectory()) {
                File[] files = tilesDir.listFiles((dir, name) ->
                        name.startsWith(channelFilePrefix) && isImageFile(name));
                if (files != null) {
                    Arrays.sort(files);
                    results.addAll(Arrays.asList(files));
                }
            }
        } else {
            // IMAGE datasets: look in Images/<region>/
            File imagesDir = new File(directory, "Images");
            if (imagesDir.isDirectory()) {
                File[] regionDirs = imagesDir.listFiles(File::isDirectory);
                if (regionDirs != null) {
                    Arrays.sort(regionDirs);
                    for (File regionDir : regionDirs) {
                        File[] files = regionDir.listFiles((dir, name) ->
                                name.startsWith(channelFilePrefix) && isImageFile(name));
                        if (files != null) {
                            Arrays.sort(files);
                            results.addAll(Arrays.asList(files));
                        }
                    }
                }
            }
        }

        return results;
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
