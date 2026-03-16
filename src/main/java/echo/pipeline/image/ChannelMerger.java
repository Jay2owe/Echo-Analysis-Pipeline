package echo.pipeline.image;

import ij.CompositeImage;
import ij.IJ;
import ij.ImagePlus;
import ij.ImageStack;
import ij.plugin.RGBStackMerge;
import ij.process.LUT;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Multi-channel merge operations for composite fluorescence images.
 *
 * <p>Maps color names to the Grid/Collection stitching c1-c7 channel indices
 * used by {@link RGBStackMerge}:
 * <ol>
 *   <li>Red</li>
 *   <li>Green</li>
 *   <li>Blue</li>
 *   <li>Grey (Gray)</li>
 *   <li>Cyan</li>
 *   <li>Magenta</li>
 *   <li>Yellow</li>
 * </ol>
 *
 * <p>Usage:
 * <pre>
 *   ImagePlus composite = ChannelMerger.mergeAll(channels, new String[]{"Green", "Red", "Blue"});
 * </pre>
 */
public class ChannelMerger {

    /** Maximum number of channels supported by RGBStackMerge. */
    private static final int MAX_CHANNELS = 7;

    private ChannelMerger() {} // utility class

    /**
     * Create a composite image from all provided channels.
     *
     * <p>Each channel is assigned the LUT corresponding to its color name.
     * The merge uses {@link RGBStackMerge} with channels placed in slots
     * determined by their color names.
     *
     * @param channels   array of single-channel ImagePlus objects
     * @param colorNames array of color names, one per channel
     * @return a composite ImagePlus, or {@code null} if merge fails
     * @throws IllegalArgumentException if inputs are null or lengths differ
     */
    public static ImagePlus mergeAll(ImagePlus[] channels, String[] colorNames) {
        if (channels == null || colorNames == null) {
            throw new IllegalArgumentException("Channels and color names must not be null");
        }
        if (channels.length != colorNames.length) {
            throw new IllegalArgumentException(
                    "Number of channels (" + channels.length
                    + ") does not match number of color names (" + colorNames.length + ")");
        }
        if (channels.length == 0) {
            throw new IllegalArgumentException("At least one channel is required");
        }

        return doMerge(channels, colorNames);
    }

    /**
     * Merge only the channels at the specified indices.
     *
     * @param channels       full array of channel ImagePlus objects
     * @param colorNames     full array of color names
     * @param channelIndices 1-based indices of channels to include in the merge
     * @return a composite ImagePlus, or {@code null} if merge fails
     * @throws IllegalArgumentException if inputs are invalid
     */
    public static ImagePlus mergeSubset(ImagePlus[] channels, String[] colorNames,
                                        int[] channelIndices) {
        if (channels == null || colorNames == null || channelIndices == null) {
            throw new IllegalArgumentException("Arguments must not be null");
        }

        ImagePlus[] subset = new ImagePlus[channelIndices.length];
        String[] subsetColors = new String[channelIndices.length];
        for (int i = 0; i < channelIndices.length; i++) {
            int idx = channelIndices[i] - 1; // convert 1-based to 0-based
            if (idx < 0 || idx >= channels.length) {
                throw new IllegalArgumentException(
                        "Channel index " + channelIndices[i] + " is out of range (1-"
                        + channels.length + ")");
            }
            subset[i] = channels[idx];
            subsetColors[i] = colorNames[idx];
        }

        return doMerge(subset, subsetColors);
    }

    /**
     * Merge channels according to a specification string.
     *
     * <p>The spec uses dash-separated 1-based channel numbers, e.g.:
     * <ul>
     *   <li>"2-4" -- merge channels 2 and 4</li>
     *   <li>"1-2-3" -- merge channels 1, 2, and 3</li>
     * </ul>
     *
     * @param channels   full array of channel ImagePlus objects
     * @param colorNames full array of color names
     * @param mergeSpec  dash-separated channel indices (1-based)
     * @return a composite ImagePlus, or {@code null} if merge fails
     * @throws IllegalArgumentException if inputs are invalid or spec is malformed
     */
    public static ImagePlus mergeFromSpec(ImagePlus[] channels, String[] colorNames,
                                          String mergeSpec) {
        if (mergeSpec == null || mergeSpec.trim().isEmpty()) {
            throw new IllegalArgumentException("Merge spec must not be null or empty");
        }

        int[] indices = parseSpec(mergeSpec);
        return mergeSubset(channels, colorNames, indices);
    }

    /**
     * Parse comma-separated merge specifications into a list of channel index arrays.
     *
     * <p>Each spec is a dash-separated list of 1-based channel numbers.
     * For example, "2-4,3-4,1-2-3" produces three arrays:
     * {@code [2,4], [3,4], [1,2,3]}.
     *
     * @param specs comma-separated merge specifications
     * @return list of int arrays, each containing 1-based channel indices
     * @throws IllegalArgumentException if specs is null or empty
     */
    public static List<int[]> parseMergeSpecs(String specs) {
        if (specs == null || specs.trim().isEmpty()) {
            throw new IllegalArgumentException("Specs string must not be null or empty");
        }

        List<int[]> result = new ArrayList<>();
        String[] parts = specs.split(",");
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                result.add(parseSpec(trimmed));
            }
        }

        if (result.isEmpty()) {
            throw new IllegalArgumentException("No valid merge specs found in: " + specs);
        }
        return result;
    }

    /**
     * Apply a pseudocolor LUT to an image by color name.
     *
     * <p>Supported color names: Red, Green, Blue, Cyan, Magenta, Yellow, Grey/Gray.
     *
     * @param imp       the image to apply the LUT to (modified in place)
     * @param colorName the color name
     * @throws IllegalArgumentException if imp is null or color name is unrecognised
     */
    public static void applyLUT(ImagePlus imp, String colorName) {
        if (imp == null) {
            throw new IllegalArgumentException("Image must not be null");
        }

        Color color = colorNameToColor(colorName);
        if (color == null) {
            throw new IllegalArgumentException("Unrecognised color name: " + colorName);
        }

        LUT lut = LUT.createLutFromColor(color);
        imp.setLut(lut);
        imp.updateAndDraw();
    }

    // ---- Internal helpers ----

    /**
     * Perform the actual merge using RGBStackMerge.
     *
     * <p>Maps each color name to a merge slot (c1-c7) and places the
     * corresponding channel image into that slot.
     */
    private static ImagePlus doMerge(ImagePlus[] channels, String[] colorNames) {
        // RGBStackMerge expects an array of 7 ImagePlus (null for unused slots)
        ImagePlus[] mergeArray = new ImagePlus[MAX_CHANNELS];

        for (int i = 0; i < channels.length; i++) {
            int slot = colorNameToSlot(colorNames[i]);
            if (slot < 0) {
                IJ.log("WARNING: Unrecognised color '" + colorNames[i]
                        + "' for channel " + (i + 1) + ", skipping");
                continue;
            }
            if (mergeArray[slot] != null) {
                IJ.log("WARNING: Multiple channels assigned to color '"
                        + colorNames[i] + "', last one wins");
            }
            mergeArray[slot] = channels[i];
        }

        RGBStackMerge merger = new RGBStackMerge();
        ImagePlus merged = merger.mergeHyperstacks(mergeArray, false);

        if (merged != null) {
            merged.setTitle("Composite");
            if (merged instanceof CompositeImage) {
                ((CompositeImage) merged).setMode(CompositeImage.COMPOSITE);
            }
        }
        return merged;
    }

    /**
     * Parse a single dash-separated merge spec into an array of 1-based channel indices.
     */
    private static int[] parseSpec(String spec) {
        String[] parts = spec.trim().split("-");
        int[] indices = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                indices[i] = Integer.parseInt(parts[i].trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(
                        "Invalid channel number in merge spec '" + spec + "': " + parts[i]);
            }
            if (indices[i] < 1) {
                throw new IllegalArgumentException(
                        "Channel indices must be >= 1, got " + indices[i] + " in spec '" + spec + "'");
            }
        }
        return indices;
    }

    /**
     * Map a color name to RGBStackMerge slot index (0-based).
     *
     * <p>Slot mapping:
     * 0=Red, 1=Green, 2=Blue, 3=Grey, 4=Cyan, 5=Magenta, 6=Yellow
     *
     * @return slot index (0-6), or -1 if unrecognised
     */
    private static int colorNameToSlot(String colorName) {
        if (colorName == null) return -1;
        switch (colorName.toLowerCase(Locale.ROOT)) {
            case "red":     return 0;
            case "green":   return 1;
            case "blue":    return 2;
            case "grey":
            case "gray":    return 3;
            case "cyan":    return 4;
            case "magenta": return 5;
            case "yellow":  return 6;
            default:        return -1;
        }
    }

    /**
     * Map a color name to a {@link Color} for LUT creation.
     *
     * @return the Color, or {@code null} if unrecognised
     */
    private static Color colorNameToColor(String colorName) {
        if (colorName == null) return null;
        switch (colorName.toLowerCase(Locale.ROOT)) {
            case "red":     return Color.RED;
            case "green":   return Color.GREEN;
            case "blue":    return Color.BLUE;
            case "grey":
            case "gray":    return Color.GRAY;
            case "cyan":    return Color.CYAN;
            case "magenta": return Color.MAGENTA;
            case "yellow":  return Color.YELLOW;
            default:        return null;
        }
    }
}
