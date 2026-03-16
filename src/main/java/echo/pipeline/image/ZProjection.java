package echo.pipeline.image;

import ij.ImagePlus;
import ij.ImageStack;
import ij.plugin.ZProjector;

/**
 * Thread-safe Z-stack maximum intensity projection.
 *
 * <p>All methods return new {@link ImagePlus} instances and never modify the input.
 *
 * <p>Usage:
 * <pre>
 *   ImagePlus mip = ZProjection.maxProject(stack);
 * </pre>
 */
public class ZProjection {

    private ZProjection() {} // utility class

    /**
     * Create a maximum intensity projection of the given Z-stack.
     *
     * <p>If the input has only a single slice the image is duplicated and returned
     * without running the projector.
     *
     * @param stack an ImagePlus containing one or more Z-slices
     * @return a new single-slice ImagePlus with the MIP result
     * @throws IllegalArgumentException if {@code stack} is {@code null}
     */
    public static ImagePlus maxProject(ImagePlus stack) {
        if (stack == null) {
            throw new IllegalArgumentException("Input stack must not be null");
        }

        // Single-slice: nothing to project
        if (stack.getStackSize() <= 1) {
            ImagePlus dup = stack.duplicate();
            dup.setTitle("MAX_" + stack.getTitle());
            return dup;
        }

        ZProjector projector = new ZProjector(stack);
        projector.setMethod(ZProjector.MAX_METHOD);
        projector.doProjection();

        ImagePlus result = projector.getProjection();
        result.setTitle("MAX_" + stack.getTitle());
        return result;
    }

    /**
     * Build a Z-stack from an array of single-slice images, then project.
     *
     * <p>All slices must have the same width, height, and bit depth. If the
     * array contains a single image it is duplicated and returned directly.
     *
     * @param slices array of single-slice ImagePlus objects
     * @return a new single-slice ImagePlus with the MIP result
     * @throws IllegalArgumentException if {@code slices} is null or empty, or
     *         if slice dimensions/types are inconsistent
     */
    public static ImagePlus maxProject(ImagePlus[] slices) {
        if (slices == null || slices.length == 0) {
            throw new IllegalArgumentException("Slices array must not be null or empty");
        }

        if (slices.length == 1) {
            ImagePlus dup = slices[0].duplicate();
            dup.setTitle("MAX_" + slices[0].getTitle());
            return dup;
        }

        // Validate uniform dimensions
        int width = slices[0].getWidth();
        int height = slices[0].getHeight();
        int type = slices[0].getType();

        ImageStack stack = new ImageStack(width, height);
        for (int i = 0; i < slices.length; i++) {
            if (slices[i].getWidth() != width || slices[i].getHeight() != height) {
                throw new IllegalArgumentException(
                        "Slice " + i + " dimensions (" + slices[i].getWidth() + "x"
                        + slices[i].getHeight() + ") do not match first slice ("
                        + width + "x" + height + ")");
            }
            if (slices[i].getType() != type) {
                throw new IllegalArgumentException(
                        "Slice " + i + " type does not match first slice");
            }
            stack.addSlice(slices[i].getProcessor());
        }

        ImagePlus combined = new ImagePlus("TempStack", stack);
        return maxProject(combined);
    }
}
