package echo.pipeline.image;

import ij.IJ;
import ij.ImagePlus;
import ij.plugin.ContrastEnhancer;
import ij.process.ImageProcessor;
import ij.process.ImageStatistics;

import java.awt.GraphicsEnvironment;

/**
 * Contrast enhancement methods for fluorescence microscopy images.
 *
 * <p>Includes automatic histogram stretching, manual display range setting,
 * interactive adjustment, and preview computation.
 *
 * <p>Usage:
 * <pre>
 *   ContrastProcessor.enhanceAutomatic(imp, 0.35);
 *   double[] range = ContrastProcessor.getAutoMinMax(imp, 0.35);
 * </pre>
 */
public class ContrastProcessor {

    private ContrastProcessor() {} // utility class

    /**
     * Enhance contrast by stretching the histogram with the specified saturation.
     *
     * <p>Uses {@link ContrastEnhancer#stretchHistogram(ImageProcessor, double)}
     * to redistribute pixel intensities.
     *
     * @param imp              the image to enhance (modified in place)
     * @param saturatedPercent percentage of pixels to saturate at both ends (0-100)
     * @throws IllegalArgumentException if imp is null
     */
    public static void enhanceAutomatic(ImagePlus imp, double saturatedPercent) {
        if (imp == null) {
            throw new IllegalArgumentException("Image must not be null");
        }

        ContrastEnhancer enhancer = new ContrastEnhancer();
        enhancer.stretchHistogram(imp.getProcessor(), saturatedPercent);
        imp.updateAndDraw();
    }

    /**
     * Set the display range (min/max) for the image.
     *
     * <p>This adjusts how pixel values map to screen brightness without
     * modifying the underlying pixel data.
     *
     * @param imp the image to adjust (modified in place)
     * @param min minimum display value
     * @param max maximum display value
     * @throws IllegalArgumentException if imp is null or min >= max
     */
    public static void setMinMax(ImagePlus imp, double min, double max) {
        if (imp == null) {
            throw new IllegalArgumentException("Image must not be null");
        }
        if (min >= max) {
            throw new IllegalArgumentException(
                    "Min (" + min + ") must be less than max (" + max + ")");
        }

        imp.setDisplayRange(min, max);
        imp.updateAndDraw();
    }

    /**
     * Open the interactive Brightness/Contrast dialog for manual adjustment.
     *
     * <p>This only works in non-headless mode (i.e. when a display is available).
     * In headless mode the call is silently skipped with a log message.
     *
     * @param imp the image to adjust
     * @throws IllegalArgumentException if imp is null
     */
    public static void enhanceManual(ImagePlus imp) {
        if (imp == null) {
            throw new IllegalArgumentException("Image must not be null");
        }

        if (GraphicsEnvironment.isHeadless()) {
            IJ.log("WARNING: Brightness/Contrast dialog not available in headless mode");
            return;
        }

        imp.show();
        IJ.run("Brightness/Contrast...");
    }

    /**
     * Compute the automatic min/max display range for the given saturation
     * percentage, without applying it to the image.
     *
     * <p>Walks the histogram from both ends, accumulating pixel counts until
     * the specified saturation fraction is reached. This is useful for
     * previewing what {@link #enhanceAutomatic} would compute.
     *
     * @param imp              the image to analyse
     * @param saturatedPercent percentage of pixels to saturate at each end (0-100)
     * @return a two-element array {@code [min, max]} representing the computed
     *         display range
     * @throws IllegalArgumentException if imp is null
     */
    public static double[] getAutoMinMax(ImagePlus imp, double saturatedPercent) {
        if (imp == null) {
            throw new IllegalArgumentException("Image must not be null");
        }

        ImageProcessor ip = imp.getProcessor();
        ImageStatistics stats = ip.getStats();
        int[] histogram = stats.histogram;

        // Total pixel count
        long totalPixels = 0;
        for (int count : histogram) {
            totalPixels += count;
        }

        // Number of pixels to saturate at each end
        long threshold = Math.round(totalPixels * saturatedPercent / 100.0);

        // Walk from the low end
        double min = 0;
        long cumulative = 0;
        for (int i = 0; i < histogram.length; i++) {
            cumulative += histogram[i];
            if (cumulative > threshold) {
                min = i;
                break;
            }
        }

        // Walk from the high end
        double max = histogram.length - 1;
        cumulative = 0;
        for (int i = histogram.length - 1; i >= 0; i--) {
            cumulative += histogram[i];
            if (cumulative > threshold) {
                max = i;
                break;
            }
        }

        // Scale histogram bin indices back to actual pixel value range
        // ImageJ histograms for 16-bit images are 256 bins by default,
        // mapping from stats.histMin to stats.histMax
        double binWidth = (stats.histMax - stats.histMin) / histogram.length;
        double actualMin = stats.histMin + min * binWidth;
        double actualMax = stats.histMin + max * binWidth;

        return new double[]{actualMin, actualMax};
    }
}
