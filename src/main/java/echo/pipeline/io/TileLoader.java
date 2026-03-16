package echo.pipeline.io;

import ij.IJ;
import ij.ImagePlus;

import java.io.File;
import java.io.FilenameFilter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Parallel tile loading using a producer-consumer pattern.
 *
 * <p>Echo Revolutions stores each tile as a separate TIFF file named
 * {@code Tile######.tif}. This class provides sequential and parallel
 * loading utilities, as well as helpers to discover and enumerate tile
 * files matching a specific channel and z-slice.
 *
 * <p>Tile file numbering is sequential in the order defined by
 * XYZPositions.txt: tiles are ordered by (channel, z-slice, row, column).
 * For a dataset with C channels, Z z-slices, and T tiles per slice,
 * the 1-based file number for channel {@code c}, z-slice {@code z},
 * tile {@code t} (all 0-based) is:
 * <pre>
 *     fileNumber = (c * Z * T) + (z * T) + t + 1
 * </pre>
 */
public class TileLoader {

    private TileLoader() { /* utility class */ }

    /**
     * Load multiple TIFF tiles sequentially from a directory.
     *
     * @param directory path to the directory containing tile files
     * @param filenames array of tile filenames to load
     * @return array of loaded ImagePlus objects; entries may be null if a file
     *         could not be loaded
     */
    public static ImagePlus[] loadTiles(String directory, String[] filenames) {
        ImagePlus[] tiles = new ImagePlus[filenames.length];
        for (int i = 0; i < filenames.length; i++) {
            tiles[i] = loadSingleTile(directory, filenames[i]);
        }
        return tiles;
    }

    /**
     * Load multiple TIFF tiles in parallel using a bounded thread pool.
     *
     * <p>Each tile is loaded via {@link IJ#openImage(String)}, which is
     * thread-safe for independent file reads. The number of concurrent
     * loading threads is capped at the specified {@code threads} parameter.
     *
     * @param directory path to the directory containing tile files
     * @param filenames array of tile filenames to load
     * @param threads   maximum number of concurrent loading threads
     * @return array of loaded ImagePlus objects in the same order as
     *         {@code filenames}; entries may be null if loading failed
     */
    public static ImagePlus[] loadTilesParallel(String directory, String[] filenames, int threads) {
        if (threads < 1) threads = 1;
        if (filenames.length == 0) return new ImagePlus[0];

        // For very small sets or single thread, fall back to sequential
        if (filenames.length <= 2 || threads == 1) {
            return loadTiles(directory, filenames);
        }

        ImagePlus[] tiles = new ImagePlus[filenames.length];
        ExecutorService executor = Executors.newFixedThreadPool(
                Math.min(threads, filenames.length));

        try {
            List<Future<ImagePlus>> futures = new ArrayList<>(filenames.length);

            for (int i = 0; i < filenames.length; i++) {
                final String filename = filenames[i];
                futures.add(executor.submit(new Callable<ImagePlus>() {
                    @Override
                    public ImagePlus call() {
                        return loadSingleTile(directory, filename);
                    }
                }));
            }

            for (int i = 0; i < futures.size(); i++) {
                try {
                    tiles[i] = futures.get(i).get();
                } catch (Exception e) {
                    IJ.log("WARNING: Failed to load tile " + filenames[i]
                            + ": " + e.getMessage());
                    tiles[i] = null;
                }
            }
        } finally {
            executor.shutdown();
        }

        return tiles;
    }

    /**
     * Load a single TIFF tile from a directory.
     *
     * @param directory path to the directory containing the tile file
     * @param filename  name of the tile file (e.g. "Tile000001.tif")
     * @return the loaded ImagePlus, or null if loading failed
     */
    public static ImagePlus loadSingleTile(String directory, String filename) {
        String path = directory + File.separator + filename;
        File f = new File(path);
        if (!f.exists()) {
            IJ.log("WARNING: Tile file not found: " + path);
            return null;
        }

        ImagePlus imp = IJ.openImage(path);
        if (imp == null) {
            IJ.log("WARNING: Could not open tile: " + path);
        }
        return imp;
    }

    /**
     * Generate tile filenames for a specific channel and z-slice.
     *
     * <p>Convenience overload that assumes a single z-slice (zSliceCount = 1),
     * suitable for non-z-stack datasets. For z-stack datasets, use
     * {@link #findTileFiles(String, int, int, int, int)}.
     *
     * @param directory path to the dataset directory
     * @param channel   0-based channel index
     * @param zSlice    0-based z-slice index (typically 0 for non-z-stack)
     * @param numTiles  tiles per channel per z-slice (rows * cols)
     * @return array of tile filenames for the given channel and z-slice
     */
    public static String[] findTileFiles(String directory, int channel, int zSlice, int numTiles) {
        return findTileFiles(directory, channel, zSlice, numTiles, 1);
    }

    /**
     * Generate tile filenames for a specific channel and z-slice, given full
     * dataset geometry.
     *
     * <p>Echo Revolutions names tiles sequentially as {@code Tile######.tif}
     * (1-based, zero-padded to 6 digits). The ordering follows the
     * XYZPositions.txt sequence: for each channel, for each z-slice,
     * {@code numTiles} tiles in row-major order.
     *
     * @param directory   path to the dataset directory
     * @param channel     0-based channel index
     * @param zSlice      0-based z-slice index
     * @param numTiles    tiles per channel per z-slice (rows * cols)
     * @param zSliceCount total number of z-slices per channel
     * @return array of tile filenames for the given channel and z-slice
     */
    public static String[] findTileFiles(String directory, int channel, int zSlice,
                                          int numTiles, int zSliceCount) {
        // Ordering: for each channel, for each z-slice, numTiles sequential tiles
        // 0-based offset into the tile sequence:
        int offset = (channel * zSliceCount * numTiles) + (zSlice * numTiles);

        String[] result = new String[numTiles];
        for (int t = 0; t < numTiles; t++) {
            int tileNumber = offset + t + 1; // 1-based file numbering
            result[t] = String.format("Tile%06d.tif", tileNumber);
        }
        return result;
    }

    /**
     * List all {@code Tile*.tif} files in a directory, sorted numerically
     * by the tile number embedded in the filename.
     *
     * @param directory path to the directory to search
     * @return sorted array of tile filenames (names only, not full paths);
     *         empty array if no tiles found or directory is invalid
     */
    public static String[] listTileFiles(String directory) {
        File dir = new File(directory);
        if (!dir.isDirectory()) {
            return new String[0];
        }

        String[] files = dir.list(new FilenameFilter() {
            @Override
            public boolean accept(File d, String name) {
                return name.startsWith("Tile") && name.endsWith(".tif");
            }
        });

        if (files == null || files.length == 0) {
            return new String[0];
        }

        // Sort numerically by the tile number
        Arrays.sort(files, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return extractTileNumber(a) - extractTileNumber(b);
            }
        });

        return files;
    }

    /**
     * Extract the numeric portion from a tile filename like "Tile000123.tif".
     *
     * @param filename the tile filename
     * @return the tile number, or Integer.MAX_VALUE if parsing fails
     */
    private static int extractTileNumber(String filename) {
        try {
            String numStr = filename.substring(4, filename.lastIndexOf('.'));
            return Integer.parseInt(numStr);
        } catch (Exception e) {
            return Integer.MAX_VALUE;
        }
    }
}
