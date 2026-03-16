package echo.pipeline.echo;

import ij.IJ;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Represents a discovered Echo Revolutions dataset -- a directory containing
 * a ScanInfo.xml file and (optionally) an XYZPositions.txt file.
 *
 * <p>Use the static factory methods {@link #discover(String)} and
 * {@link #discoverAll(String)} to locate and parse datasets.
 *
 * <p>The dataset is classified into one of four types based on the tile grid
 * and z-stack dimensions:
 * <ul>
 *   <li>{@link DatasetType#IMAGE} -- single field-of-view, single z-plane</li>
 *   <li>{@link DatasetType#TILE} -- tiled mosaic, single z-plane</li>
 *   <li>{@link DatasetType#IMAGE_STACK} -- single field-of-view with z-stack</li>
 *   <li>{@link DatasetType#TILE_STACK} -- tiled mosaic with z-stack</li>
 * </ul>
 */
public class EchoDataset {

    private final String directory;
    private final String name;
    private final ScanInfo scanInfo;
    private final PositionData positionData;
    private final DatasetType type;

    /**
     * Construct an EchoDataset with all fields.
     *
     * @param directory    absolute path to the dataset directory
     * @param name         human-readable name (typically from directory name)
     * @param scanInfo     parsed ScanInfo metadata
     * @param positionData parsed position data (may be null if XYZPositions.txt missing)
     * @param type         classified dataset type
     */
    public EchoDataset(String directory, String name, ScanInfo scanInfo,
                       PositionData positionData, DatasetType type) {
        this.directory = directory;
        this.name = name;
        this.scanInfo = scanInfo;
        this.positionData = positionData;
        this.type = type;
    }

    // ---- Getters ----

    /** Absolute path to the dataset directory. */
    public String getDirectory()          { return directory; }

    /** Human-readable name derived from the directory. */
    public String getName()               { return name; }

    /** Parsed ScanInfo.xml metadata. Never null for a valid dataset. */
    public ScanInfo getScanInfo()          { return scanInfo; }

    /** Parsed XYZPositions.txt data. May be null if the file was missing or unreadable. */
    public PositionData getPositionData()  { return positionData; }

    /** Classified type of this dataset. */
    public DatasetType getType()           { return type; }

    /** Whether this dataset has tile position data. */
    public boolean hasPositionData()       { return positionData != null; }

    /** Whether this is a tiled (mosaic) dataset. */
    public boolean isTiled()               { return type == DatasetType.TILE || type == DatasetType.TILE_STACK; }

    /** Whether this dataset has a z-stack. */
    public boolean hasZStack()             { return type == DatasetType.IMAGE_STACK || type == DatasetType.TILE_STACK; }

    // ---- Static factory methods ----

    /**
     * Discover and parse an Echo dataset from a directory.
     *
     * <p>The directory must contain a ScanInfo.xml file. XYZPositions.txt is
     * optional but expected.
     *
     * <ol>
     *   <li>Checks for ScanInfo.xml</li>
     *   <li>Parses ScanInfo.xml</li>
     *   <li>Parses XYZPositions.txt (if present)</li>
     *   <li>Classifies the dataset type</li>
     * </ol>
     *
     * @param directory path to a directory containing ScanInfo.xml
     * @return the discovered EchoDataset, or {@code null} if ScanInfo.xml is missing
     *         or cannot be parsed
     */
    public static EchoDataset discover(String directory) {
        File dir = new File(directory);
        if (!dir.isDirectory()) {
            IJ.log("WARNING: Not a directory: " + directory);
            return null;
        }

        // Check for ScanInfo.xml
        File scanInfoFile = new File(dir, ScanInfoParser.FILENAME);
        if (!scanInfoFile.exists()) {
            return null; // Not an Echo dataset directory
        }

        // Parse ScanInfo.xml
        ScanInfo scanInfo = ScanInfoParser.parse(scanInfoFile.getAbsolutePath());
        if (scanInfo == null) {
            IJ.log("WARNING: Failed to parse ScanInfo.xml in: " + directory);
            return null;
        }

        // Parse XYZPositions.txt (optional)
        PositionData positionData = PositionParser.parseFromDirectory(directory);

        // Classify the dataset type
        boolean tiled = false;
        boolean zStacked = false;

        if (positionData != null) {
            tiled = positionData.isTiled();
            zStacked = positionData.hasZStack();
        } else {
            // Fall back to ScanInfo metadata for z-stack detection
            zStacked = scanInfo.isZStackEnabled();
        }

        DatasetType type = DatasetType.classify(tiled, zStacked);

        // Derive a human-readable name from the directory
        String name = dir.getName();

        return new EchoDataset(dir.getAbsolutePath(), name, scanInfo, positionData, type);
    }

    /**
     * Recursively discover all Echo datasets under a root directory.
     *
     * <p>Searches all subdirectories for those containing a ScanInfo.xml file.
     * Skips hidden directories (starting with '.') and the output directories
     * typically created by the pipeline.
     *
     * @param rootDirectory the root directory to search
     * @return list of discovered datasets (may be empty, never null)
     */
    public static List<EchoDataset> discoverAll(String rootDirectory) {
        List<EchoDataset> datasets = new ArrayList<>();
        File root = new File(rootDirectory);

        if (!root.isDirectory()) {
            IJ.log("WARNING: Root is not a directory: " + rootDirectory);
            return datasets;
        }

        discoverRecursive(root, datasets);

        if (datasets.isEmpty()) {
            IJ.log("WARNING: No Echo datasets found under: " + rootDirectory);
        } else {
            IJ.log("Found " + datasets.size() + " Echo dataset(s) under: " + rootDirectory);
        }

        return datasets;
    }

    /**
     * Recursive helper for dataset discovery.
     */
    private static void discoverRecursive(File dir, List<EchoDataset> datasets) {
        if (!dir.isDirectory()) return;

        // Skip hidden directories and common output directories
        String dirName = dir.getName();
        if (dirName.startsWith(".") || dirName.equals("Output") || dirName.equals("output")) {
            return;
        }

        // Try to discover a dataset in this directory
        File scanInfoFile = new File(dir, ScanInfoParser.FILENAME);
        if (scanInfoFile.exists()) {
            EchoDataset dataset = discover(dir.getAbsolutePath());
            if (dataset != null) {
                datasets.add(dataset);
            }
            // Do NOT recurse into dataset directories -- they won't contain nested datasets
            return;
        }

        // Recurse into subdirectories
        File[] children = dir.listFiles();
        if (children != null) {
            // Sort for deterministic ordering
            java.util.Arrays.sort(children);
            for (File child : children) {
                if (child.isDirectory()) {
                    discoverRecursive(child, datasets);
                }
            }
        }
    }

    // ---- toString ----

    @Override
    public String toString() {
        return "EchoDataset{" +
                "name='" + name + "'" +
                ", type=" + type +
                ", channels=" + scanInfo.getChannelCount() +
                (positionData != null
                        ? ", grid=" + positionData.getNumRows() + "x" + positionData.getNumCols()
                        : "") +
                ", dir=" + directory +
                '}';
    }
}
