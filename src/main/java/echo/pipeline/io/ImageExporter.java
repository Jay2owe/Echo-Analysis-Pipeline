package echo.pipeline.io;

import ij.IJ;
import ij.ImagePlus;
import ij.process.ImageConverter;

import java.io.File;

/**
 * Export processed images in multiple formats (PNG, TIFF, 8-bit).
 *
 * <p>All methods are static utilities. Exports preserve the original
 * ImagePlus -- any bit-depth conversion is performed on a duplicate.
 *
 * <p>Output naming conventions:
 * <ul>
 *   <li>Channels: {@code {index}_{channelName}.{ext}}</li>
 *   <li>Merges: {@code {mergeName}.{ext}}</li>
 * </ul>
 */
public class ImageExporter {

    private ImageExporter() { /* utility class */ }

    /**
     * Save an image as PNG.
     *
     * @param imp  the image to save
     * @param path full output path including filename and .png extension
     */
    public static void saveAsPng(ImagePlus imp, String path) {
        if (imp == null) {
            IJ.log("WARNING: Cannot save null image as PNG: " + path);
            return;
        }
        ensureParentDirectory(path);
        IJ.saveAs(imp, "PNG", path);
    }

    /**
     * Save an image as TIFF.
     *
     * @param imp  the image to save
     * @param path full output path including filename and .tif extension
     */
    public static void saveAsTiff(ImagePlus imp, String path) {
        if (imp == null) {
            IJ.log("WARNING: Cannot save null image as TIFF: " + path);
            return;
        }
        ensureParentDirectory(path);
        IJ.saveAs(imp, "Tiff", path);
    }

    /**
     * Convert an image to 8-bit and save in the specified format.
     *
     * <p>The original image is not modified -- a duplicate is created,
     * converted to 8-bit, saved, and then discarded.
     *
     * @param imp    the image to save (not modified)
     * @param path   full output path including filename and extension
     * @param format format string for {@link IJ#saveAs} (e.g. "PNG", "Tiff")
     */
    public static void saveAs8bit(ImagePlus imp, String path, String format) {
        if (imp == null) {
            IJ.log("WARNING: Cannot save null image as 8-bit: " + path);
            return;
        }
        ensureParentDirectory(path);

        // Duplicate to avoid modifying the original
        ImagePlus copy = imp.duplicate();
        if (copy.getBitDepth() != 8) {
            new ImageConverter(copy).convertToGray8();
        }
        IJ.saveAs(copy, format, path);
        copy.close();
    }

    /**
     * Export a single channel image with proper naming conventions.
     *
     * <p>Output files are named {@code {channelIndex}_{channelName}.{ext}}
     * and placed in the specified output directory.
     *
     * @param imp          the channel image to export
     * @param outputDir    directory to write files into
     * @param channelIndex 1-based channel index (used in filename prefix)
     * @param channelName  human-readable channel name (e.g. "DAPI")
     * @param asTiff       whether to save as TIFF
     * @param asPng        whether to save as PNG
     * @param as8bit       whether to also save an 8-bit PNG copy
     */
    public static void exportChannel(ImagePlus imp, String outputDir,
                                      int channelIndex, String channelName,
                                      boolean asTiff, boolean asPng, boolean as8bit) {
        if (imp == null) {
            IJ.log("WARNING: Cannot export null channel image: " + channelName);
            return;
        }

        String baseName = channelIndex + "_" + sanitizeFilename(channelName);
        String basePath = outputDir + File.separator + baseName;

        if (asTiff) {
            saveAsTiff(imp, basePath + ".tif");
        }
        if (asPng) {
            saveAsPng(imp, basePath + ".png");
        }
        if (as8bit) {
            saveAs8bit(imp, basePath + "_8bit.png", "PNG");
        }
    }

    /**
     * Export a merge image with proper naming conventions.
     *
     * <p>Output files are named {@code {mergeName}.{ext}} and placed in
     * the specified output directory.
     *
     * @param imp       the merge image to export
     * @param outputDir directory to write files into
     * @param mergeName name for the merge (e.g. "Merge", "Merge_2-3")
     * @param asTiff    whether to save as TIFF
     * @param asPng     whether to save as PNG
     * @param as8bit    whether to also save an 8-bit PNG copy
     */
    public static void exportMerge(ImagePlus imp, String outputDir,
                                    String mergeName,
                                    boolean asTiff, boolean asPng, boolean as8bit) {
        if (imp == null) {
            IJ.log("WARNING: Cannot export null merge image: " + mergeName);
            return;
        }

        String baseName = sanitizeFilename(mergeName);
        String basePath = outputDir + File.separator + baseName;

        if (asTiff) {
            saveAsTiff(imp, basePath + ".tif");
        }
        if (asPng) {
            saveAsPng(imp, basePath + ".png");
        }
        if (as8bit) {
            saveAs8bit(imp, basePath + "_8bit.png", "PNG");
        }
    }

    /**
     * Create the standard output folder structure for a dataset.
     *
     * <p>Creates the following directories under {@code baseDir}:
     * <ul>
     *   <li>{@code Images/} -- processed channel and merge images</li>
     *   <li>{@code Tiles/} -- individual tile exports (for tiled datasets)</li>
     *   <li>{@code ROIs/} -- ROI zip files</li>
     *   <li>{@code Data Analysis/} -- CSV and measurement results</li>
     * </ul>
     *
     * <p>For tiled datasets (datasetType contains "TILE"), the Tiles/
     * directory is always created. For non-tiled datasets it is still
     * created but may remain empty.
     *
     * @param baseDir     root output directory
     * @param datasetType the dataset type string (e.g. "IMAGE", "TILE",
     *                    "IMAGE_STACK", "TILE_STACK") -- used to log context
     */
    public static void createOutputDirectories(String baseDir, String datasetType) {
        String[] subdirs = {"Images", "Tiles", "ROIs", "Data Analysis"};

        File base = new File(baseDir);
        if (!base.exists()) {
            if (!base.mkdirs()) {
                IJ.log("ERROR: Could not create output directory: " + baseDir);
                return;
            }
        }

        for (String subdir : subdirs) {
            File dir = new File(base, subdir);
            if (!dir.exists()) {
                if (!dir.mkdirs()) {
                    IJ.log("WARNING: Could not create subdirectory: " + dir.getAbsolutePath());
                }
            }
        }

        IJ.log("Output directories created at: " + baseDir
                + " (dataset type: " + datasetType + ")");
    }

    /**
     * Ensure the parent directory of a file path exists, creating it if needed.
     */
    private static void ensureParentDirectory(String filePath) {
        File parent = new File(filePath).getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
    }

    /**
     * Remove characters that are unsafe in filenames.
     * Preserves letters, digits, hyphens, underscores, and periods.
     */
    private static String sanitizeFilename(String name) {
        if (name == null || name.isEmpty()) return "unnamed";
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
