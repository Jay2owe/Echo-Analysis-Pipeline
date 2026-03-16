package echo.pipeline.echo;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import ij.IJ;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads and writes {@link EchoConfig} as JSON, and imports the legacy
 * Echo preferences text format.
 *
 * <p>Config is stored at {@code <dataset>/.echo/config.json}.
 */
public class EchoConfigIO {

    private static final String CONFIG_DIR = ".echo";
    private static final String CONFIG_FILE = "config.json";
    private static final String LEGACY_SUFFIX = "_Preferences.txt";

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private EchoConfigIO() {} // utility class

    /**
     * Load configuration from {@code <directory>/.echo/config.json}.
     *
     * @param directory dataset root directory
     * @return parsed EchoConfig, or {@code null} if the file does not exist or cannot be read
     */
    public static EchoConfig load(String directory) {
        Path configPath = Paths.get(directory, CONFIG_DIR, CONFIG_FILE);
        if (!Files.exists(configPath)) {
            return null;
        }
        try (Reader reader = new InputStreamReader(
                new FileInputStream(configPath.toFile()), StandardCharsets.UTF_8)) {
            return GSON.fromJson(reader, EchoConfig.class);
        } catch (Exception e) {
            IJ.log("ERROR: Failed to read config: " + e.getMessage());
            return null;
        }
    }

    /**
     * Save configuration to {@code <directory>/.echo/config.json}.
     *
     * @param config the configuration to save
     * @param directory dataset root directory
     */
    public static void save(EchoConfig config, String directory) {
        Path dir = Paths.get(directory, CONFIG_DIR);
        try {
            Files.createDirectories(dir);
            Path configPath = dir.resolve(CONFIG_FILE);
            try (Writer writer = new OutputStreamWriter(
                    new FileOutputStream(configPath.toFile()), StandardCharsets.UTF_8)) {
                GSON.toJson(config, writer);
            }
        } catch (IOException e) {
            IJ.log("ERROR: Failed to save config: " + e.getMessage());
        }
    }

    /**
     * Check whether a config file exists in the given directory.
     *
     * @param directory dataset root directory
     * @return true if {@code .echo/config.json} exists
     */
    public static boolean exists(String directory) {
        return Files.exists(Paths.get(directory, CONFIG_DIR, CONFIG_FILE));
    }

    /**
     * Import a legacy {@code Echo_*_Preferences.txt} file and convert it to an {@link EchoConfig}.
     *
     * <p>The legacy format uses XML-like tags such as:
     * <pre>
     * &lt;Channel Names&gt; DAPI,hAPP,mCherry,Luc &lt;/Channel Names&gt;
     * </pre>
     *
     * @param directory dataset root directory (searched for *_Preferences.txt)
     * @return imported EchoConfig, or {@code null} if no legacy file found
     */
    public static EchoConfig importLegacyPreferences(String directory) {
        // Find the legacy preferences file
        File dir = new File(directory);
        File legacyFile = null;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.getName().endsWith(LEGACY_SUFFIX) && f.getName().startsWith("Echo_")) {
                    legacyFile = f;
                    break;
                }
            }
        }

        // Also check inside .echo directory
        if (legacyFile == null) {
            File echoDir = new File(directory, CONFIG_DIR);
            File[] echoFiles = echoDir.listFiles();
            if (echoFiles != null) {
                for (File f : echoFiles) {
                    if (f.getName().endsWith(LEGACY_SUFFIX)) {
                        legacyFile = f;
                        break;
                    }
                }
            }
        }

        if (legacyFile == null) {
            IJ.log("No legacy preferences file found in: " + directory);
            return null;
        }

        // Read entire file
        String content;
        try {
            content = new String(Files.readAllBytes(legacyFile.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            IJ.log("ERROR: Failed to read legacy file: " + e.getMessage());
            return null;
        }

        return parseLegacyContent(content);
    }

    /**
     * Parse the content of a legacy preferences file into an EchoConfig.
     * Visible for testing.
     */
    static EchoConfig parseLegacyContent(String content) {
        EchoConfig config = new EchoConfig();

        // Channel Names
        String names = extractTag(content, "Channel Names");
        if (names != null && !names.isEmpty()) {
            config.channelNames = splitCSV(names);
        }

        // Channel Colors
        String colors = extractTag(content, "Channel Colors");
        if (colors != null && !colors.isEmpty()) {
            config.channelColors = splitCSV(colors);
        }

        // Processing Methods
        String methods = extractTag(content, "Processing Methods");
        if (methods != null && !methods.isEmpty()) {
            config.processingMethods = parseIntArray(methods);
        } else {
            // Fall back to single "Processing" tag applied to all channels
            String singleMethod = extractTag(content, "Processing");
            if (singleMethod != null && !singleMethod.isEmpty()) {
                int method = parseIntSafe(singleMethod, 0);
                int n = config.channelNames.length;
                config.processingMethods = new int[n];
                for (int i = 0; i < n; i++) {
                    config.processingMethods[i] = method;
                }
            }
        }

        // Automatic Contrast
        String contrast = extractTag(content, "Automatic Contrast");
        if (contrast != null && !contrast.isEmpty()) {
            config.automaticContrast = parseDoubleArray(contrast);
        }

        // Custom Min-Max
        String minMax = extractTag(content, "Custom Min-Max");
        if (minMax != null && !minMax.isEmpty()) {
            config.customMinMax = splitCSV(minMax);
        }

        // Background Channel
        String bgCh = extractTag(content, "Background Channel");
        if (bgCh != null && !bgCh.isEmpty()) {
            config.backgroundChannel = bgCh;
        }

        // Subtracted Channels
        String subCh = extractTag(content, "Subtracted Channels");
        if (subCh != null && !subCh.isEmpty()) {
            config.subtractedChannels = splitCSV(subCh);
        }

        // Create Merge
        String merge = extractTag(content, "Create Merge");
        if (merge != null) {
            config.createMerge = "1".equals(merge);
        }

        // Merge Channels
        String mergeCh = extractTag(content, "Merge Channels");
        if (mergeCh != null) {
            config.mergeChannels = mergeCh;
        }

        // Save Tifs
        String tifs = extractTag(content, "Save Tifs");
        if (tifs != null) {
            config.saveTiffs = "1".equals(tifs);
        }

        // Save PNGs
        String pngs = extractTag(content, "Save PNGs");
        if (pngs != null) {
            config.savePngs = "1".equals(pngs);
        }

        // Convert 8-bit
        String convert = extractTag(content, "Convert 8-bit");
        if (convert != null) {
            config.convert8bit = "1".equals(convert);
        }

        // Ensure arrays are consistent lengths
        normalizeArrayLengths(config);

        return config;
    }

    // ---- Internal helpers ----

    /**
     * Extract the trimmed text between {@code <tag>} and {@code </tag>}.
     *
     * @return trimmed content, or {@code null} if the tag is not found
     */
    private static String extractTag(String content, String tag) {
        String open = "<" + tag + ">";
        String close = "</" + tag + ">";
        int start = content.indexOf(open);
        if (start < 0) return null;
        start += open.length();
        int end = content.indexOf(close, start);
        if (end < 0) return null;
        return content.substring(start, end).trim();
    }

    /** Split a comma-separated string, trimming each element. */
    private static String[] splitCSV(String s) {
        String[] parts = s.split(",");
        for (int i = 0; i < parts.length; i++) {
            parts[i] = parts[i].trim();
        }
        return parts;
    }

    /** Parse a comma-separated string of integers. */
    private static int[] parseIntArray(String s) {
        String[] parts = s.split(",");
        int[] result = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            result[i] = parseIntSafe(parts[i].trim(), 0);
        }
        return result;
    }

    /** Parse a comma-separated string of doubles. */
    private static double[] parseDoubleArray(String s) {
        String[] parts = s.split(",");
        double[] result = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                result[i] = Double.parseDouble(parts[i].trim());
            } catch (NumberFormatException e) {
                result[i] = 0.0;
            }
        }
        return result;
    }

    private static int parseIntSafe(String s, int defaultValue) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * Ensure all per-channel arrays have the same length as channelNames.
     * Pads shorter arrays or trims longer ones.
     */
    private static void normalizeArrayLengths(EchoConfig config) {
        int n = config.channelNames != null ? config.channelNames.length : 0;
        if (n == 0) return;

        config.channelColors = padStringArray(config.channelColors, n, "Grays");
        config.processingMethods = padIntArray(config.processingMethods, n, 0);
        config.automaticContrast = padDoubleArray(config.automaticContrast, n, 0.35);
        config.customMinMax = padStringArray(config.customMinMax, n, "0");
        if (config.subtractedChannels == null) {
            config.subtractedChannels = new String[0];
        }
    }

    private static String[] padStringArray(String[] arr, int length, String defaultVal) {
        if (arr == null) {
            arr = new String[0];
        }
        if (arr.length == length) return arr;
        String[] result = new String[length];
        for (int i = 0; i < length; i++) {
            result[i] = (i < arr.length) ? arr[i] : defaultVal;
        }
        return result;
    }

    private static int[] padIntArray(int[] arr, int length, int defaultVal) {
        if (arr == null) {
            arr = new int[0];
        }
        if (arr.length == length) return arr;
        int[] result = new int[length];
        for (int i = 0; i < length; i++) {
            result[i] = (i < arr.length) ? arr[i] : defaultVal;
        }
        return result;
    }

    private static double[] padDoubleArray(double[] arr, int length, double defaultVal) {
        if (arr == null) {
            arr = new double[0];
        }
        if (arr.length == length) return arr;
        double[] result = new double[length];
        for (int i = 0; i < length; i++) {
            result[i] = (i < arr.length) ? arr[i] : defaultVal;
        }
        return result;
    }
}
