package echo.pipeline.image;

import ij.ImagePlus;
import ij.ImageStack;
import ij.plugin.filter.BackgroundSubtracter;
import ij.process.ImageProcessor;

/**
 * Background correction methods for fluorescence microscopy images.
 *
 * <p>All methods are thread-safe and return new {@link ImagePlus} instances
 * without modifying the originals. Pixel arithmetic is performed using direct
 * array access for performance.
 *
 * <p>Usage:
 * <pre>
 *   ImagePlus corrected = BackgroundCorrector.subtractChannel(image, background);
 *   ImagePlus noBg = BackgroundCorrector.rollingBall(image, 50.0);
 * </pre>
 */
public class BackgroundCorrector {

    private BackgroundCorrector() {} // utility class

    /**
     * Pixel-wise subtraction of a background image from a foreground image.
     *
     * <p>For 16-bit images, direct {@code short[]} array access is used for
     * performance and thread safety. For other bit depths, generic
     * {@link ImageProcessor#getf}/{@link ImageProcessor#setf} is used.
     * All results are clamped to zero (no negative values).
     *
     * @param image      the foreground image
     * @param background the background image (must match dimensions)
     * @return a new ImagePlus with background subtracted
     * @throws IllegalArgumentException if inputs are null or dimensions differ
     */
    public static ImagePlus subtractChannel(ImagePlus image, ImagePlus background) {
        if (image == null || background == null) {
            throw new IllegalArgumentException("Image and background must not be null");
        }
        if (image.getWidth() != background.getWidth()
                || image.getHeight() != background.getHeight()) {
            throw new IllegalArgumentException(
                    "Image dimensions (" + image.getWidth() + "x" + image.getHeight()
                    + ") do not match background (" + background.getWidth() + "x"
                    + background.getHeight() + ")");
        }

        ImagePlus result = image.duplicate();
        result.setTitle("BgSub_" + image.getTitle());

        int nSlices = result.getStackSize();
        int bgSlices = background.getStackSize();

        for (int s = 1; s <= nSlices; s++) {
            ImageProcessor rp = result.getStack().getProcessor(s);
            // Use corresponding background slice, or slice 1 if background is single-slice
            int bgIdx = Math.min(s, bgSlices);
            ImageProcessor bp = background.getStack().getProcessor(bgIdx);

            if (image.getBitDepth() == 16) {
                subtract16Bit(rp, bp);
            } else {
                subtractGeneric(rp, bp);
            }
        }
        return result;
    }

    /**
     * Apply rolling-ball background subtraction.
     *
     * <p>Uses the ImageJ {@link BackgroundSubtracter} with the specified radius.
     * The subtraction is performed on a duplicate so the original is not modified.
     *
     * @param image  the image to process
     * @param radius rolling ball radius in pixels
     * @return a new ImagePlus with background subtracted
     * @throws IllegalArgumentException if image is null or radius is non-positive
     */
    public static ImagePlus rollingBall(ImagePlus image, double radius) {
        if (image == null) {
            throw new IllegalArgumentException("Image must not be null");
        }
        if (radius <= 0) {
            throw new IllegalArgumentException("Radius must be positive, got: " + radius);
        }

        ImagePlus result = image.duplicate();
        result.setTitle("RB_" + image.getTitle());

        BackgroundSubtracter subtractor = new BackgroundSubtracter();
        ImageStack stack = result.getStack();

        for (int s = 1; s <= stack.getSize(); s++) {
            ImageProcessor ip = stack.getProcessor(s);
            // Parameters: ip, radius, createBackground, lightBackground,
            //             useParaboloid, doPresmooth, correctCorners
            subtractor.rollingBallBackground(
                    ip, radius, false, false, false, true, true);
        }
        return result;
    }

    /**
     * Subtract a constant value from all pixels.
     *
     * <p>Results are clamped to zero. The original image is not modified.
     *
     * @param image the image to process
     * @param value the constant to subtract
     * @return a new ImagePlus with the constant subtracted
     * @throws IllegalArgumentException if image is null
     */
    public static ImagePlus subtractConstant(ImagePlus image, double value) {
        if (image == null) {
            throw new IllegalArgumentException("Image must not be null");
        }

        ImagePlus result = image.duplicate();
        result.setTitle("ConstSub_" + image.getTitle());

        ImageStack stack = result.getStack();
        for (int s = 1; s <= stack.getSize(); s++) {
            ImageProcessor ip = stack.getProcessor(s);
            int width = ip.getWidth();
            int height = ip.getHeight();

            if (result.getBitDepth() == 16) {
                short[] pixels = (short[]) ip.getPixels();
                for (int i = 0; i < pixels.length; i++) {
                    int v = (pixels[i] & 0xFFFF) - (int) Math.round(value);
                    pixels[i] = (short) Math.max(v, 0);
                }
            } else {
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        float v = ip.getf(x, y) - (float) value;
                        ip.setf(x, y, Math.max(v, 0f));
                    }
                }
            }
        }
        return result;
    }

    /**
     * 16-bit pixel-wise subtraction using direct short[] array access.
     * Values are treated as unsigned and clamped to 0.
     */
    private static void subtract16Bit(ImageProcessor result, ImageProcessor background) {
        short[] rPixels = (short[]) result.getPixels();
        short[] bPixels = (short[]) background.getPixels();

        for (int i = 0; i < rPixels.length; i++) {
            int val = (rPixels[i] & 0xFFFF) - (bPixels[i] & 0xFFFF);
            rPixels[i] = (short) Math.max(val, 0);
        }
    }

    /**
     * Generic pixel-wise subtraction for non-16-bit images.
     */
    private static void subtractGeneric(ImageProcessor result, ImageProcessor background) {
        int width = result.getWidth();
        int height = result.getHeight();

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float val = result.getf(x, y) - background.getf(x, y);
                result.setf(x, y, Math.max(val, 0f));
            }
        }
    }
}
