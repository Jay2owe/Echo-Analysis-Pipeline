package echo.pipeline.io;

import ij.IJ;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * CSV result export utilities.
 *
 * <p>Provides methods for writing, reading, and appending CSV files.
 * Fields containing commas, quotes, or newlines are automatically
 * quoted using RFC 4180 conventions.
 */
public class CsvExporter {

    private CsvExporter() { /* utility class */ }

    /**
     * Write a CSV file with headers and data rows.
     *
     * <p>Fields containing commas, double quotes, or newlines are enclosed
     * in double quotes. Embedded double quotes are escaped by doubling them.
     *
     * @param path    output file path
     * @param headers column header names
     * @param rows    data rows; each String[] must have the same length as headers
     */
    public static void writeTable(String path, String[] headers, List<String[]> rows) {
        ensureParentDirectory(path);

        try (BufferedWriter writer = new BufferedWriter(new FileWriter(path))) {
            // Write header row
            writer.write(formatRow(headers));
            writer.newLine();

            // Write data rows
            for (String[] row : rows) {
                writer.write(formatRow(row));
                writer.newLine();
            }

            IJ.log("CSV written: " + path + " (" + rows.size() + " rows)");

        } catch (IOException e) {
            IJ.log("ERROR: Failed to write CSV: " + path);
            IJ.log("  " + e.getMessage());
        }
    }

    /**
     * Append rows from a source CSV to a destination CSV.
     *
     * <p>The source file's header row is skipped. All subsequent rows are
     * appended to the destination file. If the destination does not exist,
     * the source is copied as-is (header included) to create it.
     *
     * @param sourcePath path to the source CSV file
     * @param destPath   path to the destination CSV file
     */
    public static void appendRows(String sourcePath, String destPath) {
        File sourceFile = new File(sourcePath);
        File destFile = new File(destPath);

        if (!sourceFile.exists()) {
            IJ.log("WARNING: Source CSV not found: " + sourcePath);
            return;
        }

        // If destination doesn't exist, copy source as the initial file
        if (!destFile.exists()) {
            ensureParentDirectory(destPath);
            try {
                Files.copy(sourceFile.toPath(), destFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
                IJ.log("CSV created from source: " + destPath);
            } catch (IOException e) {
                IJ.log("ERROR: Failed to copy CSV: " + e.getMessage());
            }
            return;
        }

        // Append rows (skip source header)
        try (BufferedReader reader = new BufferedReader(new FileReader(sourceFile));
             BufferedWriter writer = new BufferedWriter(new FileWriter(destFile, true))) {

            String line;
            boolean firstLine = true;
            while ((line = reader.readLine()) != null) {
                if (firstLine) {
                    firstLine = false;
                    continue; // skip header
                }
                writer.newLine();
                writer.write(line);
            }

            IJ.log("Rows appended to: " + destPath);

        } catch (IOException e) {
            IJ.log("ERROR: Failed to append CSV rows: " + e.getMessage());
        }
    }

    /**
     * Read a CSV file into a list of rows.
     *
     * <p>The first row is treated as headers and included as the first
     * element of the returned list. Simple comma splitting is used --
     * this does not handle quoted fields containing commas (sufficient
     * for the pipeline's own output, which quotes only when necessary).
     *
     * @param path path to the CSV file
     * @return list of rows (each row is a String array); the first row
     *         contains headers. Returns an empty list if the file cannot
     *         be read.
     */
    public static List<String[]> readTable(String path) {
        List<String[]> rows = new ArrayList<>();
        File file = new File(path);

        if (!file.exists()) {
            IJ.log("WARNING: CSV file not found: " + path);
            return rows;
        }

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                rows.add(parseCsvLine(line));
            }
        } catch (IOException e) {
            IJ.log("ERROR: Failed to read CSV: " + path);
            IJ.log("  " + e.getMessage());
        }

        return rows;
    }

    /**
     * Convenience method for writing intensity measurement results with
     * standard columns.
     *
     * <p>Writes a CSV with columns: ROI, Channel, IntDen, Area, RawIntDen, CTCF.
     *
     * @param path        output file path
     * @param channelName channel name for the "Channel" column
     * @param intDen      integrated density values
     * @param area        area values
     * @param rawIntDen   raw integrated density values
     * @param ctcf        corrected total cell fluorescence values
     * @param roiNames    ROI names for each measurement row
     */
    public static void writeMeasurementTable(String path, String channelName,
                                              List<Double> intDen, List<Double> area,
                                              List<Double> rawIntDen, List<Double> ctcf,
                                              List<String> roiNames) {
        String[] headers = {"ROI", "Channel", "IntDen", "Area", "RawIntDen", "CTCF"};

        int rowCount = intDen.size();
        List<String[]> rows = new ArrayList<>(rowCount);

        for (int i = 0; i < rowCount; i++) {
            String[] row = new String[6];
            row[0] = (roiNames != null && i < roiNames.size()) ? roiNames.get(i) : "ROI_" + (i + 1);
            row[1] = channelName != null ? channelName : "";
            row[2] = formatDouble(intDen.get(i));
            row[3] = formatDouble(area.get(i));
            row[4] = formatDouble(rawIntDen.get(i));
            row[5] = formatDouble(ctcf.get(i));
            rows.add(row);
        }

        writeTable(path, headers, rows);
    }

    // ---- Internal helpers ----

    /**
     * Format a row of fields as a CSV line. Fields containing commas,
     * double quotes, or newlines are enclosed in double quotes, with
     * embedded double quotes escaped by doubling.
     */
    private static String formatRow(String[] fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(escapeField(fields[i]));
        }
        return sb.toString();
    }

    /**
     * Escape a single CSV field value according to RFC 4180.
     */
    private static String escapeField(String field) {
        if (field == null) return "";
        if (field.contains(",") || field.contains("\"") || field.contains("\n") || field.contains("\r")) {
            return "\"" + field.replace("\"", "\"\"") + "\"";
        }
        return field;
    }

    /**
     * Parse a CSV line into fields, handling quoted fields that may
     * contain commas.
     */
    private static String[] parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);

            if (inQuotes) {
                if (ch == '"') {
                    // Check for escaped quote ("")
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++; // skip next quote
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    fields.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(ch);
                }
            }
        }
        fields.add(current.toString());

        return fields.toArray(new String[0]);
    }

    /**
     * Format a double value for CSV output.
     * Uses up to 6 decimal places, stripping unnecessary trailing zeros.
     */
    private static String formatDouble(Double value) {
        if (value == null || value.isNaN()) return "";
        if (value.isInfinite()) return value > 0 ? "Infinity" : "-Infinity";

        // If it's a whole number, format without decimals
        if (value == Math.floor(value) && !Double.isInfinite(value)) {
            return String.format("%.0f", value);
        }
        // Otherwise use up to 6 decimal places, trimming trailing zeros
        String formatted = String.format("%.6f", value);
        formatted = formatted.replaceAll("0+$", "");
        formatted = formatted.replaceAll("\\.$", "");
        return formatted;
    }

    /**
     * Ensure the parent directory of a file path exists.
     */
    private static void ensureParentDirectory(String filePath) {
        File parent = new File(filePath).getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
    }
}
