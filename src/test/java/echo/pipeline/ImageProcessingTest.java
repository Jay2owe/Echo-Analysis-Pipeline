package echo.pipeline;

import echo.pipeline.image.AdaptiveParallelism;
import echo.pipeline.image.BackgroundCorrector;
import echo.pipeline.image.ChannelMerger;
import echo.pipeline.image.ContrastProcessor;
import echo.pipeline.image.ImageCalcOps;
import echo.pipeline.image.ZProjection;

import ij.ImagePlus;
import ij.ImageStack;
import ij.process.ShortProcessor;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

/**
 * Tests for the image processing utility classes in echo.pipeline.image.
 */
public class ImageProcessingTest {

    // -- ZProjection tests --

    @Test
    public void testZProjectionMaxIntensity() {
        ImageStack stack = new ImageStack(64, 64);

        ShortProcessor sp1 = new ShortProcessor(64, 64);
        sp1.set(100);
        stack.addSlice(sp1);

        ShortProcessor sp2 = new ShortProcessor(64, 64);
        sp2.set(200);
        stack.addSlice(sp2);

        ShortProcessor sp3 = new ShortProcessor(64, 64);
        sp3.set(50);
        stack.addSlice(sp3);

        ImagePlus imp = new ImagePlus("test", stack);
        ImagePlus result = ZProjection.maxProject(imp);

        assertNotNull("Max projection result should not be null", result);
        assertEquals("Result should be single slice", 1, result.getStackSize());

        // Check that every pixel in the result is the maximum value (200)
        ShortProcessor rp = (ShortProcessor) result.getProcessor();
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                assertEquals("Pixel (" + x + "," + y + ") should be 200",
                        200, rp.get(x, y));
            }
        }
    }

    @Test
    public void testZProjectionSingleSlice() {
        ShortProcessor sp = new ShortProcessor(32, 32);
        sp.set(150);
        ImagePlus imp = new ImagePlus("single", sp);

        ImagePlus result = ZProjection.maxProject(imp);

        assertNotNull("Single-slice projection should not be null", result);
        assertEquals("Should still be single slice", 1, result.getStackSize());
        assertEquals("Title should be prefixed with MAX_",
                "MAX_single", result.getTitle());

        // Verify pixel values are preserved
        assertEquals(150, result.getProcessor().get(0, 0));
    }

    // -- BackgroundCorrector tests --

    @Test
    public void testBackgroundSubtractChannel() {
        ShortProcessor imgProc = new ShortProcessor(64, 64);
        imgProc.set(500);
        ImagePlus image = new ImagePlus("image", imgProc);

        ShortProcessor bgProc = new ShortProcessor(64, 64);
        bgProc.set(200);
        ImagePlus background = new ImagePlus("bg", bgProc);

        ImagePlus result = BackgroundCorrector.subtractChannel(image, background);

        assertNotNull("Result should not be null", result);
        ShortProcessor rp = (ShortProcessor) result.getProcessor();
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                assertEquals("Pixel should be 500-200=300", 300, rp.get(x, y));
            }
        }
    }

    @Test
    public void testBackgroundSubtractClamp() {
        ShortProcessor imgProc = new ShortProcessor(64, 64);
        imgProc.set(100);
        ImagePlus image = new ImagePlus("image", imgProc);

        ShortProcessor bgProc = new ShortProcessor(64, 64);
        bgProc.set(200);
        ImagePlus background = new ImagePlus("bg", bgProc);

        ImagePlus result = BackgroundCorrector.subtractChannel(image, background);

        assertNotNull("Result should not be null", result);
        ShortProcessor rp = (ShortProcessor) result.getProcessor();
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                assertEquals("Pixel should be clamped to 0", 0, rp.get(x, y));
            }
        }
    }

    // -- ContrastProcessor tests --

    @Test
    public void testContrastSetMinMax() {
        ShortProcessor sp = new ShortProcessor(64, 64);
        sp.set(500);
        ImagePlus imp = new ImagePlus("contrast", sp);

        ContrastProcessor.setMinMax(imp, 100.0, 1000.0);

        assertEquals("Display range min should be 100",
                100.0, imp.getDisplayRangeMin(), 0.01);
        assertEquals("Display range max should be 1000",
                1000.0, imp.getDisplayRangeMax(), 0.01);
    }

    // -- ImageCalcOps tests --

    @Test
    public void testImageCalcSubtract() {
        ShortProcessor sp1 = new ShortProcessor(64, 64);
        sp1.set(500);
        ImagePlus a = new ImagePlus("a", sp1);

        ShortProcessor sp2 = new ShortProcessor(64, 64);
        sp2.set(200);
        ImagePlus b = new ImagePlus("b", sp2);

        ImagePlus result = ImageCalcOps.subtract(a, b);

        assertNotNull("Subtract result should not be null", result);
        ShortProcessor rp = (ShortProcessor) result.getProcessor();
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                assertEquals("Pixel should be 500-200=300", 300, rp.get(x, y));
            }
        }
    }

    @Test
    public void testImageCalcAdd() {
        ShortProcessor sp1 = new ShortProcessor(64, 64);
        sp1.set(100);
        ImagePlus a = new ImagePlus("a", sp1);

        ShortProcessor sp2 = new ShortProcessor(64, 64);
        sp2.set(200);
        ImagePlus b = new ImagePlus("b", sp2);

        ImagePlus result = ImageCalcOps.add(a, b);

        assertNotNull("Add result should not be null", result);
        ShortProcessor rp = (ShortProcessor) result.getProcessor();
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                assertEquals("Pixel should be 100+200=300", 300, rp.get(x, y));
            }
        }
    }

    // -- ChannelMerger tests --

    @Test
    public void testChannelMergeParseMergeSpecs() {
        List<int[]> specs = ChannelMerger.parseMergeSpecs("2-4,3-4,1-2-3");

        assertNotNull("Parsed specs should not be null", specs);
        assertEquals("Should have 3 merge specs", 3, specs.size());

        assertArrayEquals("First spec should be [2,4]",
                new int[]{2, 4}, specs.get(0));
        assertArrayEquals("Second spec should be [3,4]",
                new int[]{3, 4}, specs.get(1));
        assertArrayEquals("Third spec should be [1,2,3]",
                new int[]{1, 2, 3}, specs.get(2));
    }

    // -- AdaptiveParallelism tests --

    @Test
    public void testAdaptiveParallelism() {
        long memPerImage = AdaptiveParallelism.estimateImageMemory(2048, 2048, 16, 20);
        int threads = AdaptiveParallelism.computeSafeThreads(memPerImage);

        int maxProcs = Runtime.getRuntime().availableProcessors();

        assertTrue("Thread count should be at least 1", threads >= 1);
        assertTrue("Thread count should be at most availableProcessors (" + maxProcs + ")",
                threads <= maxProcs);
    }
}
