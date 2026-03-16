package echo.pipeline.image;

import ij.IJ;
import ij.ImagePlus;
import ij.WindowManager;

import java.io.*;
import java.util.Locale;

/**
 * Wraps the Fiji Grid/Collection stitching plugin for tile assembly.
 *
 * <p>Provides two stitching approaches:
 * <ul>
 *   <li><b>Grid mode</b> -- positions are computed from a regular grid layout.</li>
 *   <li><b>Positions from file</b> -- uses known stage coordinates written to a
 *       TileConfiguration.txt file for higher accuracy.</li>
 * </ul>
 *
 * <p>Both methods assume linear blending and snake-by-rows ordering (Right &amp; Down).
 *
 * <p>Usage:
 * <pre>
 *   ImagePlus stitched = TileStitcher.stitchViaPlugin(dir, "tile_{iii}.tif", 4, 3, 10);
 * </pre>
 */
public class TileStitcher {

    /** Default regression threshold for stitching correlation. */
    private static final double REGRESSION_THRESHOLD = 0.30;
    /** Default max/avg displacement threshold. */
    private static final double MAX_AVG_DISPLACEMENT = 2.50;
    /** Default absolute displacement threshold. */
    private static final double ABSOLUTE_DISPLACEMENT = 3.50;

    private TileStitcher() {} // utility class

    /**
     * Stitch a grid of tiles using the Grid/Collection stitching plugin in grid mode.
     *
     * <p>Tiles are assumed to be in snake-by-rows order (Right &amp; Down) with
     * linear blending fusion.
     *
     * @param directory    path to the directory containing tile images
     * @param filePattern  filename pattern with index placeholder, e.g. "tile_{iii}.tif"
     * @param gridX        number of tiles in the X (column) direction
     * @param gridY        number of tiles in the Y (row) direction
     * @param overlapPercent approximate tile overlap percentage (0-100)
     * @return the stitched ImagePlus, or {@code null} if stitching fails
     */
    public static ImagePlus stitchViaPlugin(String directory, String filePattern,
                                            int gridX, int gridY, int overlapPercent) {
        if (directory == null || filePattern == null) {
            throw new IllegalArgumentException("Directory and file pattern must not be null");
        }

        // Normalise directory separator
        if (!directory.endsWith(File.separator)) {
            directory = directory + File.separator;
        }

        String params = String.format(Locale.US,
                "type=[Grid: snake by rows] order=[Right & Down] "
                + "grid_size_x=%d grid_size_y=%d overlap=%d "
                + "first_file_index_i=0 "
                + "directory=[%s] "
                + "file_names=[%s] "
                + "output_textfile_name=TileConfiguration.txt "
                + "fusion_method=[Linear Blending] "
                + "regression_threshold=%f "
                + "max/avg_displacement_threshold=%f "
                + "absolute_displacement_threshold=%f "
                + "compute_overlap "
                + "computation_parameters=[Save computation time (but use more RAM)] "
                + "image_output=[Fuse and display]",
                gridX, gridY, overlapPercent,
                directory, filePattern,
                REGRESSION_THRESHOLD, MAX_AVG_DISPLACEMENT, ABSOLUTE_DISPLACEMENT);

        // Record open windows before stitching
        int windowCountBefore = WindowManager.getImageCount();

        IJ.run("Grid/Collection stitching", params);

        // The stitching plugin opens a new image; grab the most recent one
        ImagePlus result = findNewImage(windowCountBefore);
        if (result == null) {
            IJ.log("WARNING: Grid stitching did not produce an output image");
        }
        return result;
    }

    /**
     * Stitch tiles using known stage positions written to a TileConfiguration.txt file.
     *
     * <p>This approach is more accurate than grid mode when actual stage coordinates
     * are available (e.g. from XYZPositions.txt).
     *
     * @param directory     path to the directory containing tile images
     * @param filePattern   filename pattern (used for logging; actual names go in config file)
     * @param gridX         number of tiles in X (used for naming context only)
     * @param gridY         number of tiles in Y (used for naming context only)
     * @param tilePositions array of [x, y] coordinates for each tile, ordered by tile index
     * @return the stitched ImagePlus, or {@code null} if stitching fails
     */
    public static ImagePlus stitchFromPositions(String directory, String filePattern,
                                                int gridX, int gridY,
                                                double[][] tilePositions) {
        if (directory == null || filePattern == null || tilePositions == null) {
            throw new IllegalArgumentException("Arguments must not be null");
        }

        // Normalise directory separator
        if (!directory.endsWith(File.separator)) {
            directory = directory + File.separator;
        }

        // Build tile filenames from the pattern
        int numTiles = tilePositions.length;
        String[] tileFiles = new String[numTiles];
        for (int i = 0; i < numTiles; i++) {
            tileFiles[i] = expandPattern(filePattern, i);
        }

        // Write the configuration file
        writeTileConfiguration(directory, tileFiles, tilePositions);

        String params = String.format(Locale.US,
                "type=[Positions from file] "
                + "order=[Defined by TileConfiguration] "
                + "directory=[%s] "
                + "layout_file=TileConfiguration.txt "
                + "fusion_method=[Linear Blending] "
                + "regression_threshold=%f "
                + "max/avg_displacement_threshold=%f "
                + "absolute_displacement_threshold=%f "
                + "compute_overlap "
                + "computation_parameters=[Save computation time (but use more RAM)] "
                + "image_output=[Fuse and display]",
                directory,
                REGRESSION_THRESHOLD, MAX_AVG_DISPLACEMENT, ABSOLUTE_DISPLACEMENT);

        int windowCountBefore = WindowManager.getImageCount();

        IJ.run("Grid/Collection stitching", params);

        ImagePlus result = findNewImage(windowCountBefore);
        if (result == null) {
            IJ.log("WARNING: Position-based stitching did not produce an output image");
        }
        return result;
    }

    /**
     * Write a TileConfiguration.txt file for the Grid/Collection stitching plugin.
     *
     * <p>The file format is:
     * <pre>
     * # Define the number of dimensions we are working on
     * dim = 2
     *
     * # Define the image coordinates
     * filename; ; (x, y)
     * </pre>
     *
     * @param directory  directory to write the file in
     * @param tileFiles  array of tile filenames
     * @param positions  array of [x, y] coordinates for each tile
     * @throws IllegalArgumentException if array lengths do not match
     */
    public static void writeTileConfiguration(String directory, String[] tileFiles,
                                              double[][] positions) {
        if (tileFiles.length != positions.length) {
            throw new IllegalArgumentException(
                    "Number of tile files (" + tileFiles.length
                    + ") does not match number of positions (" + positions.length + ")");
        }

        if (!directory.endsWith(File.separator)) {
            directory = directory + File.separator;
        }

        File configFile = new File(directory + "TileConfiguration.txt");

        try (PrintWriter pw = new PrintWriter(
                new BufferedWriter(new FileWriter(configFile)))) {
            pw.println("# Define the number of dimensions we are working on");
            pw.println("dim = 2");
            pw.println();
            pw.println("# Define the image coordinates");

            for (int i = 0; i < tileFiles.length; i++) {
                double x = positions[i][0];
                double y = positions[i][1];
                pw.printf(Locale.US, "%s; ; (%.6f, %.6f)%n", tileFiles[i], x, y);
            }
        } catch (IOException e) {
            IJ.log("ERROR: Failed to write TileConfiguration.txt: " + e.getMessage());
        }
    }

    /**
     * Expand a filename pattern by replacing index placeholders.
     *
     * <p>Supports {@code {i}}, {@code {ii}}, {@code {iii}}, etc. where the number
     * of characters determines zero-padding width.
     */
    private static String expandPattern(String pattern, int index) {
        // Find {i+} patterns and replace with zero-padded index
        StringBuilder result = new StringBuilder();
        int pos = 0;
        while (pos < pattern.length()) {
            int braceStart = pattern.indexOf('{', pos);
            if (braceStart < 0) {
                result.append(pattern.substring(pos));
                break;
            }
            int braceEnd = pattern.indexOf('}', braceStart);
            if (braceEnd < 0) {
                result.append(pattern.substring(pos));
                break;
            }

            result.append(pattern, pos, braceStart);
            String placeholder = pattern.substring(braceStart + 1, braceEnd);

            // Check if placeholder is all 'i' characters
            if (!placeholder.isEmpty() && placeholder.chars().allMatch(c -> c == 'i')) {
                int width = placeholder.length();
                result.append(String.format(Locale.US, "%0" + width + "d", index));
            } else {
                // Not a recognised placeholder, keep as-is
                result.append(pattern, braceStart, braceEnd + 1);
            }
            pos = braceEnd + 1;
        }
        return result.toString();
    }

    /**
     * Find a newly opened image by comparing against the window count before stitching.
     */
    private static ImagePlus findNewImage(int windowCountBefore) {
        int windowCountAfter = WindowManager.getImageCount();
        if (windowCountAfter > windowCountBefore) {
            return WindowManager.getCurrentImage();
        }
        return null;
    }
}
