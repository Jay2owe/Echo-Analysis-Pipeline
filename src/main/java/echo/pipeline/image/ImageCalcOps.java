package echo.pipeline.image;

import ij.ImagePlus;
import ij.ImageStack;
import ij.process.ImageProcessor;

/**
 * Thread-safe image arithmetic operations.
 *
 * <p>All methods return new {@link ImagePlus} instances and never modify the
 * input images. Operations are performed using direct pixel array access for
 * performance and thread safety.
 *
 * <p>All methods support stacks (each slice is processed independently).
 *
 * <p>Usage:
 * <pre>
 *   ImagePlus diff = ImageCalcOps.subtract(imageA, imageB);
 *   ImagePlus masked = ImageCalcOps.bitwiseAnd(image, mask);
 * </pre>
 */
public class ImageCalcOps {

    private ImageCalcOps() {} // utility class

    /**
     * Pixel-wise subtraction: result = a - b, clamped to 0.
     *
     * @param a the first image (minuend)
     * @param b the second image (subtrahend)
     * @return a new ImagePlus containing {@code max(a - b, 0)} for each pixel
     * @throws IllegalArgumentException if inputs are null or dimensions differ
     */
    public static ImagePlus subtract(ImagePlus a, ImagePlus b) {
        validateInputs(a, b);
        return applyOperation(a, b, Operation.SUBTRACT, "Sub");
    }

    /**
     * Pixel-wise addition: result = a + b.
     *
     * <p>For integer types, values are clamped to the maximum representable value
     * (255 for 8-bit, 65535 for 16-bit).
     *
     * @param a the first image
     * @param b the second image
     * @return a new ImagePlus containing {@code a + b} for each pixel
     * @throws IllegalArgumentException if inputs are null or dimensions differ
     */
    public static ImagePlus add(ImagePlus a, ImagePlus b) {
        validateInputs(a, b);
        return applyOperation(a, b, Operation.ADD, "Add");
    }

    /**
     * Pixel-wise bitwise AND: result = a AND b.
     *
     * <p>Useful for applying binary masks. For float images, values are converted
     * to integers before the AND operation.
     *
     * @param a the first image
     * @param b the second image (typically a mask)
     * @return a new ImagePlus containing {@code a & b} for each pixel
     * @throws IllegalArgumentException if inputs are null or dimensions differ
     */
    public static ImagePlus bitwiseAnd(ImagePlus a, ImagePlus b) {
        validateInputs(a, b);
        return applyOperation(a, b, Operation.AND, "And");
    }

    // ---- Internal ----

    private enum Operation { SUBTRACT, ADD, AND }

    /**
     * Validate that two images have compatible dimensions and stack sizes.
     */
    private static void validateInputs(ImagePlus a, ImagePlus b) {
        if (a == null || b == null) {
            throw new IllegalArgumentException("Both images must not be null");
        }
        if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) {
            throw new IllegalArgumentException(
                    "Image dimensions do not match: "
                    + a.getWidth() + "x" + a.getHeight() + " vs "
                    + b.getWidth() + "x" + b.getHeight());
        }
        if (a.getStackSize() != b.getStackSize() && b.getStackSize() != 1) {
            throw new IllegalArgumentException(
                    "Stack sizes do not match: " + a.getStackSize()
                    + " vs " + b.getStackSize()
                    + " (second image must have same stack size or be single-slice)");
        }
    }

    /**
     * Apply a pixel-wise operation across all slices.
     */
    private static ImagePlus applyOperation(ImagePlus a, ImagePlus b,
                                            Operation op, String prefix) {
        ImagePlus result = a.duplicate();
        result.setTitle(prefix + "_" + a.getTitle());

        ImageStack stackR = result.getStack();
        ImageStack stackB = b.getStack();
        int nSlices = stackR.getSize();
        int bSlices = stackB.getSize();
        int bitDepth = a.getBitDepth();

        for (int s = 1; s <= nSlices; s++) {
            ImageProcessor rpProc = stackR.getProcessor(s);
            int bIdx = Math.min(s, bSlices);
            ImageProcessor bpProc = stackB.getProcessor(bIdx);

            switch (bitDepth) {
                case 8:
                    process8Bit(rpProc, bpProc, op);
                    break;
                case 16:
                    process16Bit(rpProc, bpProc, op);
                    break;
                case 32:
                    process32Bit(rpProc, bpProc, op);
                    break;
                default:
                    processGeneric(rpProc, bpProc, op);
                    break;
            }
        }
        return result;
    }

    private static void process8Bit(ImageProcessor rp, ImageProcessor bp, Operation op) {
        byte[] rPixels = (byte[]) rp.getPixels();
        byte[] bPixels = (byte[]) bp.getPixels();

        for (int i = 0; i < rPixels.length; i++) {
            int rv = rPixels[i] & 0xFF;
            int bv = bPixels[i] & 0xFF;
            int result;
            switch (op) {
                case SUBTRACT: result = Math.max(rv - bv, 0); break;
                case ADD:      result = Math.min(rv + bv, 255); break;
                case AND:      result = rv & bv; break;
                default:       result = rv;
            }
            rPixels[i] = (byte) result;
        }
    }

    private static void process16Bit(ImageProcessor rp, ImageProcessor bp, Operation op) {
        short[] rPixels = (short[]) rp.getPixels();
        short[] bPixels = (short[]) bp.getPixels();

        for (int i = 0; i < rPixels.length; i++) {
            int rv = rPixels[i] & 0xFFFF;
            int bv = bPixels[i] & 0xFFFF;
            int result;
            switch (op) {
                case SUBTRACT: result = Math.max(rv - bv, 0); break;
                case ADD:      result = Math.min(rv + bv, 65535); break;
                case AND:      result = rv & bv; break;
                default:       result = rv;
            }
            rPixels[i] = (short) result;
        }
    }

    private static void process32Bit(ImageProcessor rp, ImageProcessor bp, Operation op) {
        float[] rPixels = (float[]) rp.getPixels();
        float[] bPixels = (float[]) bp.getPixels();

        for (int i = 0; i < rPixels.length; i++) {
            float rv = rPixels[i];
            float bv = bPixels[i];
            switch (op) {
                case SUBTRACT: rPixels[i] = Math.max(rv - bv, 0f); break;
                case ADD:      rPixels[i] = rv + bv; break;
                case AND:      rPixels[i] = (float) ((int) rv & (int) bv); break;
                default:       break;
            }
        }
    }

    private static void processGeneric(ImageProcessor rp, ImageProcessor bp, Operation op) {
        int width = rp.getWidth();
        int height = rp.getHeight();

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float rv = rp.getf(x, y);
                float bv = bp.getf(x, y);
                switch (op) {
                    case SUBTRACT: rp.setf(x, y, Math.max(rv - bv, 0f)); break;
                    case ADD:      rp.setf(x, y, rv + bv); break;
                    case AND:      rp.setf(x, y, (float) ((int) rv & (int) bv)); break;
                    default:       break;
                }
            }
        }
    }
}
