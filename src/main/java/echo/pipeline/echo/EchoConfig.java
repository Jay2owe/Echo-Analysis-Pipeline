package echo.pipeline.echo;

import java.util.HashMap;
import java.util.Map;

/**
 * Gson-serializable configuration for an Echo Revolutions dataset.
 * Stores channel setup, processing parameters, and export options.
 *
 * <p>Each array field is indexed by channel number (0-based).
 * Processing methods: 0=None, 1=Manual, 2=Automatic, 3=CustomMinMax.
 */
public class EchoConfig {

    // ----- Channel setup -----
    public String[] channelNames;
    public String[] channelColors;

    // ----- Processing parameters -----
    /** Per-channel processing method: 0=None, 1=Manual, 2=Automatic, 3=CustomMinMax */
    public int[] processingMethods;
    /** Per-channel saturation percentage for automatic contrast (used when method=2) */
    public double[] automaticContrast;
    /** Per-channel custom min-max range as "min-max" string, or "0" for none (used when method=3) */
    public String[] customMinMax;

    // ----- Background subtraction -----
    /** Channel name to use as background reference, or "None" */
    public String backgroundChannel;
    /** Names of channels to subtract the background channel from */
    public String[] subtractedChannels;

    // ----- Merge / export -----
    /** Whether to create a full merge of all processed channels */
    public boolean createMerge;
    /** Partial merge specification, e.g. "2-4,3-4,2-3" (1-indexed channel pairs) */
    public String mergeChannels;

    // ----- Output options -----
    public boolean saveTiffs;
    public boolean savePngs;
    public boolean convert8bit;

    // ----- Stitching parameters -----
    /** Overlap percentage between adjacent tiles (default 3) */
    public int tileOverlapPercent;
    /** Regression threshold for stitching alignment (default 0.30) */
    public double stitchingRegressionThreshold;

    // ----- Hex color to LUT mapping -----
    private static final Map<String, String> HEX_TO_LUT = new HashMap<>();
    static {
        HEX_TO_LUT.put("#0000ff", "Blue");
        HEX_TO_LUT.put("#00ff00", "Green");
        HEX_TO_LUT.put("#ff0000", "Red");
        HEX_TO_LUT.put("#ff00ff", "Magenta");
        HEX_TO_LUT.put("#00ffff", "Cyan");
        HEX_TO_LUT.put("#ffff00", "Yellow");
        HEX_TO_LUT.put("#ffffff", "Grays");
        HEX_TO_LUT.put("#808080", "Grays");
        // Common Echo microscope hex codes (case-insensitive lookup)
        HEX_TO_LUT.put("#4169e1", "Blue");   // Royal blue (DAPI variant)
        HEX_TO_LUT.put("#ffa500", "Orange");
    }

    /**
     * Default constructor -- creates a minimal empty config with sensible defaults.
     * Arrays are zero-length; call {@link #fromScanInfo(ScanInfo)} to populate from metadata.
     */
    public EchoConfig() {
        channelNames = new String[0];
        channelColors = new String[0];
        processingMethods = new int[0];
        automaticContrast = new double[0];
        customMinMax = new String[0];
        backgroundChannel = "None";
        subtractedChannels = new String[0];
        createMerge = false;
        mergeChannels = "";
        saveTiffs = true;
        savePngs = false;
        convert8bit = false;
        tileOverlapPercent = 3;
        stitchingRegressionThreshold = 0.30;
    }

    /**
     * Factory method: build an EchoConfig from parsed ScanInfo metadata.
     * Channel names and colors are extracted from the scan; all processing
     * methods default to None (0).
     *
     * @param info parsed ScanInfo metadata (from ScanInfo.xml)
     * @return a new EchoConfig pre-populated with channel information
     */
    public static EchoConfig fromScanInfo(ScanInfo info) {
        EchoConfig cfg = new EchoConfig();

        int nChannels = info.getChannelCount();
        cfg.channelNames = new String[nChannels];
        cfg.channelColors = new String[nChannels];
        cfg.processingMethods = new int[nChannels];
        cfg.automaticContrast = new double[nChannels];
        cfg.customMinMax = new String[nChannels];

        for (int i = 0; i < nChannels; i++) {
            cfg.channelNames[i] = info.getChannelName(i);
            cfg.channelColors[i] = mapHexToLut(info.getChannelColor(i));
            cfg.processingMethods[i] = 0; // None
            cfg.automaticContrast[i] = 0.35;
            cfg.customMinMax[i] = "0";
        }

        cfg.subtractedChannels = new String[0];
        return cfg;
    }

    /**
     * Map a hex color code (e.g. "#00FF00") to the closest ImageJ LUT name.
     * Falls back to "Grays" for unrecognised codes.
     *
     * @param hex hex color string, with or without leading '#'
     * @return LUT name such as "Blue", "Green", "Red", "Magenta", etc.
     */
    public static String mapHexToLut(String hex) {
        if (hex == null || hex.isEmpty()) {
            return "Grays";
        }
        String normalized = hex.startsWith("#") ? hex.toLowerCase() : "#" + hex.toLowerCase();
        String lut = HEX_TO_LUT.get(normalized);
        if (lut != null) {
            return lut;
        }

        // Attempt approximate match by parsing RGB and picking the dominant channel
        try {
            int rgb = Integer.parseInt(normalized.substring(1), 16);
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;

            if (r > g && r > b) {
                return (b > g) ? "Magenta" : "Red";
            } else if (g > r && g > b) {
                return "Green";
            } else if (b > r && b > g) {
                return "Blue";
            } else if (r == g && r > b) {
                return "Yellow";
            } else if (r == b && r > g) {
                return "Magenta";
            } else if (g == b && g > r) {
                return "Cyan";
            }
        } catch (NumberFormatException ignored) {
            // fall through
        }
        return "Grays";
    }

    /** Returns the number of channels in this configuration. */
    public int getChannelCount() {
        return channelNames != null ? channelNames.length : 0;
    }
}
