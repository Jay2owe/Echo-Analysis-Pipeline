package echo.pipeline.image;

import ij.IJ;

/**
 * Memory-aware thread count calculation for parallel image processing.
 *
 * <p>Estimates safe parallelism based on available heap memory and the
 * expected per-image memory footprint. This prevents OutOfMemoryError when
 * processing large microscopy datasets.
 *
 * <p>Usage:
 * <pre>
 *   long memPerImage = AdaptiveParallelism.estimateImageMemory(2048, 2048, 16, 20);
 *   int threads = AdaptiveParallelism.computeSafeThreads(memPerImage);
 * </pre>
 */
public class AdaptiveParallelism {

    /** Minimum number of threads to use, even under memory pressure. */
    private static final int MIN_THREADS = 1;

    /** Fraction of free memory to consider usable (leave headroom for GC, etc). */
    private static final double USABLE_FRACTION = 0.70;

    /** Overhead multiplier per image to account for ImageJ internal structures. */
    private static final double OVERHEAD_FACTOR = 1.5;

    private AdaptiveParallelism() {} // utility class

    /**
     * Compute the safe number of threads based on available heap memory.
     *
     * <p>The calculation:
     * <ol>
     *   <li>Determine usable free memory (70% of actual free memory).</li>
     *   <li>Divide by estimated per-image cost (with 1.5x overhead).</li>
     *   <li>Clamp to [1, availableProcessors].</li>
     * </ol>
     *
     * @param estimatedImageBytes estimated memory per image in bytes
     * @return the safe number of threads (at least 1)
     */
    public static int computeSafeThreads(long estimatedImageBytes) {
        if (estimatedImageBytes <= 0) {
            return Runtime.getRuntime().availableProcessors();
        }

        Runtime rt = Runtime.getRuntime();
        long maxMemory = rt.maxMemory();
        long totalMemory = rt.totalMemory();
        long freeInHeap = rt.freeMemory();

        // Available = free in current heap + room to grow
        long available = freeInHeap + (maxMemory - totalMemory);
        long usable = (long) (available * USABLE_FRACTION);

        long perImageCost = (long) (estimatedImageBytes * OVERHEAD_FACTOR);
        if (perImageCost <= 0) {
            return Runtime.getRuntime().availableProcessors();
        }

        int safeThreads = (int) (usable / perImageCost);

        // Clamp to [1, availableProcessors]
        int maxThreads = rt.availableProcessors();
        safeThreads = Math.max(MIN_THREADS, Math.min(safeThreads, maxThreads));

        return safeThreads;
    }

    /**
     * Estimate the memory footprint of an image in bytes.
     *
     * @param width    image width in pixels
     * @param height   image height in pixels
     * @param bitDepth bits per pixel (8, 16, 32, or 24 for RGB)
     * @param slices   number of Z-slices
     * @return estimated memory in bytes
     * @throws IllegalArgumentException if any parameter is non-positive
     */
    public static long estimateImageMemory(int width, int height, int bitDepth, int slices) {
        if (width <= 0 || height <= 0 || bitDepth <= 0 || slices <= 0) {
            throw new IllegalArgumentException(
                    "All parameters must be positive: width=" + width
                    + " height=" + height + " bitDepth=" + bitDepth + " slices=" + slices);
        }

        long bytesPerPixel;
        switch (bitDepth) {
            case 8:  bytesPerPixel = 1; break;
            case 16: bytesPerPixel = 2; break;
            case 24: bytesPerPixel = 3; break; // RGB
            case 32: bytesPerPixel = 4; break;
            default: bytesPerPixel = bitDepth / 8; break;
        }

        return (long) width * height * bytesPerPixel * slices;
    }

    /**
     * Log the current heap memory status to the ImageJ log window.
     *
     * @param context a label describing when/why this snapshot is taken
     */
    public static void logMemoryStatus(String context) {
        Runtime rt = Runtime.getRuntime();
        long maxMB = rt.maxMemory() / (1024 * 1024);
        long totalMB = rt.totalMemory() / (1024 * 1024);
        long freeMB = rt.freeMemory() / (1024 * 1024);
        long usedMB = totalMB - freeMB;
        long availableMB = freeMB + (rt.maxMemory() - rt.totalMemory()) / (1024 * 1024);

        IJ.log(String.format("[Memory: %s] Used: %d MB | Free: %d MB | Max: %d MB | Available: %d MB",
                context != null ? context : "snapshot",
                usedMB, freeMB, maxMB, availableMB));
    }
}
