package echo.pipeline.roi;

import ij.ImagePlus;
import ij.gui.Overlay;
import ij.gui.Roi;
import ij.process.ImageProcessor;
import ij.process.ImageStatistics;

import java.awt.Color;
import java.awt.Rectangle;

/**
 * Thread-safe ROI operations that never touch global state.
 *
 * <p>All methods are static. Those that return a new {@link ImagePlus}
 * leave the original unmodified. Methods documented as "in place"
 * modify the provided image directly.
 */
public class RoiOps {

    private RoiOps() {} // utility class

    /**
     * Crop an image to the bounding box of the given ROI and clear all
     * pixels outside the ROI boundary within that crop.
     *
     * @param imp source image (not modified)
     * @param roi the ROI to crop to
     * @return a new ImagePlus containing only the cropped region with
     *         pixels outside the ROI set to zero
     */
    public static ImagePlus cropToRoi(ImagePlus imp, Roi roi) {
        // Duplicate the image so we don't touch the original
        ImagePlus dup = imp.duplicate();

        Rectangle bounds = roi.getBounds();

        // Clamp bounds to image dimensions
        int x = Math.max(0, bounds.x);
        int y = Math.max(0, bounds.y);
        int w = Math.min(bounds.width, dup.getWidth() - x);
        int h = Math.min(bounds.height, dup.getHeight() - y);

        // Process each slice in the stack (or just the single slice)
        int nSlices = dup.getStackSize();
        ij.ImageStack croppedStack = new ij.ImageStack(w, h);

        for (int s = 1; s <= nSlices; s++) {
            ImageProcessor ip = dup.getStack().getProcessor(s);

            // Set ROI and clear outside
            ip.setRoi(roi);
            ip.setColor(0);
            ip.fillOutside(roi);

            // Crop to bounding box
            ip.setRoi(x, y, w, h);
            ImageProcessor cropped = ip.crop();
            croppedStack.addSlice(dup.getStack().getSliceLabel(s), cropped);
        }

        ImagePlus result = new ImagePlus(imp.getTitle() + "_cropped", croppedStack);
        result.setCalibration(imp.getCalibration().copy());

        // If the original was a multi-slice stack, preserve dimensions
        if (imp.getNChannels() > 1 || imp.getNSlices() > 1 || imp.getNFrames() > 1) {
            result.setDimensions(imp.getNChannels(), imp.getNSlices(), imp.getNFrames());
        }

        return result;
    }

    /**
     * Set all pixels outside the given ROI to zero. Modifies the image
     * in place. Works on 8-bit, 16-bit, and 32-bit images.
     *
     * @param imp image to modify (all slices are processed)
     * @param roi the ROI -- pixels outside this region are zeroed
     */
    public static void clearOutsideRoi(ImagePlus imp, Roi roi) {
        int nSlices = imp.getStackSize();
        for (int s = 1; s <= nSlices; s++) {
            ImageProcessor ip = imp.getStack().getProcessor(s);
            ip.setRoi(roi);
            ip.setColor(0);
            ip.fillOutside(roi);
        }
    }

    /**
     * Compute the area of an ROI in physical units (e.g. microns squared).
     *
     * <p>Uses the ROI's {@link ImageStatistics} to get the pixel area,
     * then scales by the provided pixel dimensions.
     *
     * @param roi         the ROI to measure
     * @param pixelWidth  physical width of one pixel (e.g. microns)
     * @param pixelHeight physical height of one pixel (e.g. microns)
     * @return area in physical units (pixelWidth * pixelHeight * pixel_area)
     */
    public static double measureArea(Roi roi, double pixelWidth, double pixelHeight) {
        ImageStatistics stats = roi.getStatistics();
        // stats.area is in pixel units
        return stats.area * pixelWidth * pixelHeight;
    }

    /**
     * Draw the ROI outline on a flattened RGB copy of the image.
     *
     * @param imp   source image (not modified)
     * @param roi   the ROI to draw
     * @param color outline color
     * @return a new RGB ImagePlus with the ROI outline drawn
     */
    public static ImagePlus flattenRoiOverlay(ImagePlus imp, Roi roi, Color color) {
        // Duplicate so we don't modify original
        ImagePlus dup = imp.duplicate();

        // Create an overlay with the ROI
        Overlay overlay = new Overlay(roi);
        roi.setStrokeColor(color);
        roi.setStrokeWidth(1.0);
        dup.setOverlay(overlay);

        // Flatten the overlay onto the image (produces an RGB image)
        ImagePlus flattened = dup.flatten();
        flattened.setTitle(imp.getTitle() + "_overlay");

        return flattened;
    }
}
