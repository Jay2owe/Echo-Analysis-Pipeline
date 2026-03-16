package echo.pipeline.image;

import ij.ImagePlus;
import ij.gui.Roi;
import ij.measure.Measurements;
import ij.process.ImageProcessor;
import ij.process.ImageStatistics;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * Thread-safe intensity measurements that avoid the global {@code ResultsTable}.
 *
 * <p>All methods are static and operate only on the provided {@link ImagePlus}
 * and {@link Roi} arguments. No global state is read or modified.
 */
public class ThreadSafeMeasure {

    private ThreadSafeMeasure() {} // utility class

    /**
     * Container for measurement results from a single ROI on a single image/slice.
     */
    public static class MeasurementResult {
        /** Integrated density: Area * Mean (calibrated units). */
        public final double intDen;
        /** Raw integrated density: sum of all pixel values within ROI. */
        public final double rawIntDen;
        /** Mean pixel intensity within ROI. */
        public final double mean;
        /** ROI area in calibrated units. */
        public final double area;
        /** Percentage of ROI area above threshold (0-100). Only meaningful for thresholded measurements. */
        public final double percentArea;
        /** Corrected Total Cell Fluorescence: IntDen - (Area * Mean_background). Zero if no background ROI. */
        public final double ctcf;

        public MeasurementResult(double intDen, double rawIntDen, double mean,
                                 double area, double percentArea, double ctcf) {
            this.intDen = intDen;
            this.rawIntDen = rawIntDen;
            this.mean = mean;
            this.area = area;
            this.percentArea = percentArea;
            this.ctcf = ctcf;
        }

        @Override
        public String toString() {
            return String.format(
                    "MeasurementResult{intDen=%.2f, rawIntDen=%.2f, mean=%.4f, " +
                    "area=%.2f, percentArea=%.2f, ctcf=%.2f}",
                    intDen, rawIntDen, mean, area, percentArea, ctcf);
        }
    }

    /**
     * Measure intensity statistics within an ROI on the current slice of an image.
     *
     * @param imp the image to measure
     * @param roi the region of interest
     * @return measurement results with ctcf = 0 (no background correction)
     */
    public static MeasurementResult measure(ImagePlus imp, Roi roi) {
        ImageProcessor ip = imp.getProcessor();
        ip.setRoi(roi);

        int measurements = Measurements.AREA | Measurements.MEAN |
                           Measurements.INTEGRATED_DENSITY;
        ImageStatistics stats = ImageStatistics.getStatistics(ip, measurements,
                imp.getCalibration());

        double area = stats.area;            // calibrated area
        double mean = stats.mean;            // mean intensity
        double intDen = area * mean;         // integrated density

        // Compute raw integrated density by summing pixel values within the ROI
        double rawIntDen = computeRawIntDen(ip, roi);

        return new MeasurementResult(intDen, rawIntDen, mean, area, 100.0, 0.0);
    }

    /**
     * Measure intensity within an ROI with background correction (CTCF).
     *
     * <p>CTCF = IntDen - (Area_roi * Mean_background)
     *
     * @param imp           the image to measure
     * @param roi           the signal ROI
     * @param backgroundRoi the background ROI (for mean background estimation)
     * @return measurement results with CTCF computed
     */
    public static MeasurementResult measureWithBackground(ImagePlus imp, Roi roi,
                                                           Roi backgroundRoi) {
        // Measure the signal ROI
        MeasurementResult signal = measure(imp, roi);

        // Measure the background ROI to get mean background
        ImageProcessor ip = imp.getProcessor();
        ip.setRoi(backgroundRoi);
        int measurements = Measurements.MEAN;
        ImageStatistics bgStats = ImageStatistics.getStatistics(ip, measurements,
                imp.getCalibration());
        double meanBackground = bgStats.mean;

        // CTCF = IntDen - (Area * Mean_background)
        double ctcf = signal.intDen - (signal.area * meanBackground);

        return new MeasurementResult(signal.intDen, signal.rawIntDen, signal.mean,
                signal.area, signal.percentArea, ctcf);
    }

    /**
     * Measure only pixels within a threshold range inside the ROI.
     *
     * <p>This operates directly on original pixel values -- it does NOT
     * convert to a binary mask (which was a bug in the old macro). Only
     * pixels whose values fall within [{@code minThreshold}, {@code maxThreshold}]
     * are included in the measurement.
     *
     * @param minThreshold minimum pixel value (inclusive)
     * @param maxThreshold maximum pixel value (inclusive)
     * @return measurement results where:
     *         <ul>
     *           <li>{@code percentArea} = (thresholded pixels / total ROI pixels) * 100</li>
     *           <li>{@code rawIntDen} = sum of thresholded pixel values</li>
     *           <li>{@code mean} = rawIntDen / thresholded pixel count</li>
     *           <li>{@code intDen} = area (calibrated) * mean</li>
     *         </ul>
     */
    public static MeasurementResult measureThresholded(ImagePlus imp, Roi roi,
                                                        double minThreshold,
                                                        double maxThreshold) {
        ImageProcessor ip = imp.getProcessor();
        ip.setRoi(roi);

        Rectangle bounds = roi.getBounds();
        int totalPixels = 0;
        int thresholdedPixels = 0;
        double sum = 0.0;

        // Get pixel calibration for area conversion
        double pixelWidth = imp.getCalibration().pixelWidth;
        double pixelHeight = imp.getCalibration().pixelHeight;

        for (int y = bounds.y; y < bounds.y + bounds.height; y++) {
            for (int x = bounds.x; x < bounds.x + bounds.width; x++) {
                // Check pixel is within image bounds
                if (x < 0 || x >= ip.getWidth() || y < 0 || y >= ip.getHeight()) {
                    continue;
                }
                // Check pixel is inside the ROI
                if (!roi.contains(x, y)) {
                    continue;
                }
                totalPixels++;

                double value = ip.getPixelValue(x, y);
                if (value >= minThreshold && value <= maxThreshold) {
                    thresholdedPixels++;
                    sum += value;
                }
            }
        }

        double percentArea = (totalPixels > 0)
                ? (thresholdedPixels / (double) totalPixels) * 100.0
                : 0.0;
        double mean = (thresholdedPixels > 0) ? sum / thresholdedPixels : 0.0;
        double rawIntDen = sum;
        // Calibrated area of thresholded pixels
        double area = thresholdedPixels * pixelWidth * pixelHeight;
        double intDen = area * mean;

        return new MeasurementResult(intDen, rawIntDen, mean, area, percentArea, 0.0);
    }

    /**
     * Measure each slice of a stack using the given ROI.
     *
     * @param stack a multi-slice ImagePlus
     * @param roi   the ROI to measure on each slice
     * @return list of measurement results, one per slice (1-indexed internally,
     *         0-indexed in the returned list)
     */
    public static List<MeasurementResult> measureAllSlices(ImagePlus stack, Roi roi) {
        List<MeasurementResult> results = new ArrayList<>();
        int currentSlice = stack.getCurrentSlice();

        for (int s = 1; s <= stack.getStackSize(); s++) {
            stack.setSliceWithoutUpdate(s);
            results.add(measure(stack, roi));
        }

        // Restore original slice position
        stack.setSliceWithoutUpdate(currentSlice);
        return results;
    }

    /**
     * Compute the raw integrated density (sum of pixel values) within an ROI.
     */
    private static double computeRawIntDen(ImageProcessor ip, Roi roi) {
        Rectangle bounds = roi.getBounds();
        double sum = 0.0;

        for (int y = bounds.y; y < bounds.y + bounds.height; y++) {
            for (int x = bounds.x; x < bounds.x + bounds.width; x++) {
                if (x < 0 || x >= ip.getWidth() || y < 0 || y >= ip.getHeight()) {
                    continue;
                }
                if (roi.contains(x, y)) {
                    sum += ip.getPixelValue(x, y);
                }
            }
        }
        return sum;
    }
}
