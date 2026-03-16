package echo.pipeline.cli;

import ij.IJ;

import java.util.ArrayList;
import java.util.List;

/**
 * Parses ImageJ macro option strings for CLI / batch mode execution.
 *
 * <p>Expected format:
 * <pre>
 *   dir=[path] analyses=0,1,2 verbose headless quality_report
 * </pre>
 *
 * <p>Key-value pairs use {@code key=value} (no spaces around '=').
 * Paths containing spaces should be enclosed in square brackets: {@code dir=[C:\My Path\data]}.
 * Boolean flags are present/absent toggles.
 *
 * <h3>Supported parameters:</h3>
 * <ul>
 *   <li>{@code dir} -- dataset directory path (required)</li>
 *   <li>{@code analyses} -- comma-separated analysis indices, 0-based (default: "1")</li>
 *   <li>{@code verbose} -- flag to enable verbose logging</li>
 *   <li>{@code headless} -- flag for headless mode</li>
 *   <li>{@code quality_report} -- flag to generate a quality report</li>
 * </ul>
 */
public class CLIArgumentParser {

    private CLIArgumentParser() {} // utility class

    /**
     * Parse an ImageJ macro options string into a {@link CLIConfig}.
     *
     * @param macroOptions the raw options string from {@code ij.Macro.getOptions()}
     * @return a populated CLIConfig (never null; missing fields get defaults)
     */
    public static CLIConfig parse(String macroOptions) {
        CLIConfig config = new CLIConfig();

        if (macroOptions == null || macroOptions.trim().isEmpty()) {
            return config;
        }

        // Extract directory -- handles bracket-enclosed paths with spaces
        config.directory = extractValue(macroOptions, "dir");

        // Extract analysis indices
        String analysesStr = extractValue(macroOptions, "analyses");
        config.analysisIndices = parseAnalysisIndices(analysesStr);

        // Boolean flags -- check for presence in the options string
        config.verbose = containsFlag(macroOptions, "verbose");
        config.headless = containsFlag(macroOptions, "headless");
        config.qualityReport = containsFlag(macroOptions, "quality_report");

        return config;
    }

    /**
     * Extract the value for a key from the macro options string.
     * Supports bracket-enclosed values: {@code key=[value with spaces]}.
     * Also supports simple values: {@code key=value}.
     *
     * @param options the full options string
     * @param key the parameter name
     * @return the extracted value, or empty string if not found
     */
    static String extractValue(String options, String key) {
        // Try bracket-enclosed first: key=[...]
        String bracketPattern = key + "=[";
        int bracketStart = options.indexOf(bracketPattern);
        if (bracketStart >= 0) {
            int valueStart = bracketStart + bracketPattern.length();
            int valueEnd = options.indexOf(']', valueStart);
            if (valueEnd >= 0) {
                return options.substring(valueStart, valueEnd).trim();
            }
        }

        // Try simple key=value
        String simplePattern = key + "=";
        int start = options.indexOf(simplePattern);
        if (start < 0) {
            return "";
        }

        // Make sure we're matching the full key, not a substring
        if (start > 0) {
            char preceding = options.charAt(start - 1);
            if (preceding != ' ' && preceding != '\t') {
                return "";
            }
        }

        int valueStart = start + simplePattern.length();
        if (valueStart >= options.length()) {
            return "";
        }

        // Value ends at next space or end of string
        int valueEnd = options.indexOf(' ', valueStart);
        if (valueEnd < 0) {
            valueEnd = options.length();
        }
        return options.substring(valueStart, valueEnd).trim();
    }

    /**
     * Check whether a boolean flag is present in the options string.
     * A flag is present if it appears as a standalone word (space-delimited).
     */
    static boolean containsFlag(String options, String flag) {
        // Pad with spaces for boundary matching
        String padded = " " + options.trim() + " ";
        return padded.contains(" " + flag + " ");
    }

    /**
     * Parse a comma-separated list of analysis indices.
     * Invalid entries are silently skipped.
     *
     * @param s comma-separated indices, e.g. "0,1,2"
     * @return list of valid integer indices (empty if input is null/empty)
     */
    static List<Integer> parseAnalysisIndices(String s) {
        List<Integer> indices = new ArrayList<>();
        if (s == null || s.isEmpty()) {
            return indices;
        }
        String[] parts = s.split(",");
        for (String part : parts) {
            try {
                int idx = Integer.parseInt(part.trim());
                if (idx >= 0) {
                    indices.add(idx);
                }
            } catch (NumberFormatException e) {
                IJ.log("WARNING: Ignoring invalid analysis index: " + part.trim());
            }
        }
        return indices;
    }
}
