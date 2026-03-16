package echo.pipeline.echo;

import ij.IJ;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

/**
 * Parses Echo Revolutions XYZPositions.txt files.
 *
 * <p>The file is typically UTF-16LE encoded (with BOM) and comma-delimited.
 * Each data row contains:
 * <pre>
 * No, X, Y, Z, R, C, Ch, Zs, wMicrons, hMicrons, wPixels, hPixels
 * </pre>
 *
 * <p>Where R = row (0-based), C = column (0-based), Ch = channel main-index,
 * Zs = z-slice index (0-based).
 *
 * <p>Usage:
 * <pre>
 *   PositionData data = PositionParser.parse("/path/to/XYZPositions.txt");
 * </pre>
 */
public class PositionParser {

    /** Standard filename for the positions file. */
    public static final String FILENAME = "XYZPositions.txt";

    /** Minimum number of columns expected in each data row. */
    private static final int MIN_COLUMNS = 12;

    private PositionParser() {} // utility class

    /**
     * Parse an XYZPositions.txt file and return a populated {@link PositionData}.
     *
     * @param filePath absolute path to XYZPositions.txt
     * @return parsed PositionData, or {@code null} if the file cannot be read
     */
    public static PositionData parse(String filePath) {
        File file = new File(filePath);
        if (!file.exists() || !file.isFile()) {
            IJ.log("WARNING: XYZPositions.txt not found: " + filePath);
            return null;
        }

        List<String> lines = readLines(file);
        if (lines == null || lines.size() < 2) {
            IJ.log("WARNING: XYZPositions.txt is empty or has no data rows: " + filePath);
            return null;
        }

        return parseLines(lines, filePath);
    }

    /**
     * Parse an XYZPositions.txt file located in the given directory.
     *
     * @param directory directory containing XYZPositions.txt
     * @return parsed PositionData, or {@code null} if not found or unreadable
     */
    public static PositionData parseFromDirectory(String directory) {
        String path = directory.endsWith(File.separator)
                ? directory + FILENAME
                : directory + File.separator + FILENAME;
        return parse(path);
    }

    /**
     * Read all lines from the positions file, handling UTF-16LE and UTF-8 encodings.
     * The Echo software typically writes UTF-16LE with a BOM.
     */
    private static List<String> readLines(File file) {
        // Try UTF-16LE first (most common for Echo files)
        List<String> lines = tryReadLines(file, StandardCharsets.UTF_16LE);
        if (lines != null && !lines.isEmpty()) {
            // Validate that the header looks correct
            String header = lines.get(0).trim();
            // Strip BOM if present
            if (header.startsWith("\uFEFF")) {
                header = header.substring(1).trim();
            }
            if (looksLikeHeader(header)) {
                return lines;
            }
        }

        // Fall back to UTF-16 (auto-detect byte order)
        lines = tryReadLines(file, StandardCharsets.UTF_16);
        if (lines != null && !lines.isEmpty() && looksLikeHeader(cleanHeader(lines.get(0)))) {
            return lines;
        }

        // Fall back to UTF-8
        lines = tryReadLines(file, StandardCharsets.UTF_8);
        if (lines != null && !lines.isEmpty() && looksLikeHeader(cleanHeader(lines.get(0)))) {
            return lines;
        }

        IJ.log("WARNING: Could not determine encoding for XYZPositions.txt");
        return null;
    }

    private static List<String> tryReadLines(File file, Charset charset) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), charset))) {
            List<String> lines = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    lines.add(trimmed);
                }
            }
            return lines;
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean looksLikeHeader(String line) {
        if (line == null) return false;
        String lower = line.toLowerCase();
        return lower.contains("no") && lower.contains("x") && lower.contains("ch");
    }

    private static String cleanHeader(String line) {
        if (line == null) return null;
        String cleaned = line.trim();
        if (cleaned.startsWith("\uFEFF")) {
            cleaned = cleaned.substring(1).trim();
        }
        return cleaned;
    }

    /**
     * Parse the lines into a PositionData object.
     */
    private static PositionData parseLines(List<String> lines, String filePath) {
        PositionData data = new PositionData();

        // Detect delimiter from header: comma or tab
        String header = cleanHeader(lines.get(0));
        String delimiter = header.contains("\t") ? "\t" : ",";

        // Parse column indices from header
        String[] headerCols = header.split(delimiter);
        Map<String, Integer> colMap = new HashMap<>();
        for (int i = 0; i < headerCols.length; i++) {
            colMap.put(headerCols[i].trim().toLowerCase(), i);
        }

        // Validate required columns exist
        int colNo = getColIndex(colMap, "no", 0);
        int colX = getColIndex(colMap, "x", 1);
        int colY = getColIndex(colMap, "y", 2);
        int colZ = getColIndex(colMap, "z", 3);
        int colR = getColIndex(colMap, "r", 4);
        int colC = getColIndex(colMap, "c", 5);
        int colCh = getColIndex(colMap, "ch", 6);
        int colZs = getColIndex(colMap, "zs", 7);
        int colWMicrons = getColIndex(colMap, "wmicrons", 8);
        int colHMicrons = getColIndex(colMap, "hmicrons", 9);
        int colWPixels = getColIndex(colMap, "wpixels", 10);
        int colHPixels = getColIndex(colMap, "hpixels", 11);

        int maxR = 0, maxC = 0, minZs = Integer.MAX_VALUE, maxZs = Integer.MIN_VALUE;
        Set<Integer> channelSet = new HashSet<>();
        int wPixels = 0, hPixels = 0;
        double wMicrons = 0, hMicrons = 0;
        int parseErrors = 0;

        for (int lineIdx = 1; lineIdx < lines.size(); lineIdx++) {
            String line = lines.get(lineIdx).trim();
            if (line.isEmpty()) continue;

            // Strip BOM if present on data lines (unlikely but defensive)
            if (line.startsWith("\uFEFF")) {
                line = line.substring(1).trim();
            }

            String[] parts = line.split(delimiter);
            // Trim all parts
            for (int i = 0; i < parts.length; i++) {
                parts[i] = parts[i].trim();
            }

            if (parts.length < MIN_COLUMNS) {
                parseErrors++;
                if (parseErrors <= 3) {
                    IJ.log("WARNING: Skipping malformed line " + (lineIdx + 1)
                            + " (expected " + MIN_COLUMNS + " columns, got " + parts.length + ")");
                }
                continue;
            }

            try {
                int no = parseIntValue(parts[colNo]);
                double x = Double.parseDouble(parts[colX]);
                double y = Double.parseDouble(parts[colY]);
                double z = Double.parseDouble(parts[colZ]);
                int r = parseIntValue(parts[colR]);
                int c = parseIntValue(parts[colC]);
                int ch = parseIntValue(parts[colCh]);
                int zs = parseIntValue(parts[colZs]);

                PositionData.TilePosition pos = new PositionData.TilePosition(
                        no, x, y, z, r, c, ch, zs);
                data.addPosition(pos);

                maxR = Math.max(maxR, r);
                maxC = Math.max(maxC, c);
                minZs = Math.min(minZs, zs);
                maxZs = Math.max(maxZs, zs);
                channelSet.add(ch);

                // Capture tile dimensions from first valid row
                if (wPixels == 0) {
                    wPixels = parseIntValue(parts[colWPixels]);
                    hPixels = parseIntValue(parts[colHPixels]);
                    wMicrons = Double.parseDouble(parts[colWMicrons]);
                    hMicrons = Double.parseDouble(parts[colHMicrons]);
                }
            } catch (NumberFormatException e) {
                parseErrors++;
                if (parseErrors <= 3) {
                    IJ.log("WARNING: Number format error on line " + (lineIdx + 1) + ": " + e.getMessage());
                }
            }
        }

        if (data.getPositions().isEmpty()) {
            IJ.log("WARNING: No valid position data found in: " + filePath);
            return null;
        }

        if (parseErrors > 3) {
            IJ.log("WARNING: " + parseErrors + " total parse errors in " + filePath);
        }

        // Fix min/max if no z-stack data
        if (minZs == Integer.MAX_VALUE) minZs = 0;
        if (maxZs == Integer.MIN_VALUE) maxZs = 0;

        data.setNumChannels(channelSet.size());
        data.setNumRows(maxR + 1);   // 0-based index -> count
        data.setNumCols(maxC + 1);
        data.setZMin(minZs);
        data.setZMax(maxZs);
        data.setImageWidthPixels(wPixels);
        data.setImageHeightPixels(hPixels);
        data.setImageWidthMicrons(wMicrons);
        data.setImageHeightMicrons(hMicrons);

        return data;
    }

    /**
     * Get a column index from the header map, falling back to a default position.
     */
    private static int getColIndex(Map<String, Integer> colMap, String name, int defaultIndex) {
        Integer idx = colMap.get(name);
        return idx != null ? idx : defaultIndex;
    }

    /**
     * Parse an integer value, handling possible decimal notation (e.g. "2.0" -> 2).
     */
    private static int parseIntValue(String s) {
        s = s.trim();
        if (s.contains(".")) {
            return (int) Double.parseDouble(s);
        }
        return Integer.parseInt(s);
    }
}
