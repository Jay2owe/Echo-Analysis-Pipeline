package echo.pipeline;

import echo.pipeline.image.ThreadSafeMeasure;
import echo.pipeline.image.ThreadSafeMeasure.MeasurementResult;
import echo.pipeline.roi.RoiIO;
import echo.pipeline.roi.RoiOps;

import ij.ImagePlus;
import ij.process.ShortProcessor;
import ij.gui.OvalRoi;
import ij.gui.Roi;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;

import static org.junit.Assert.*;

/**
 * Tests for ThreadSafeMeasure and ROI operations.
 */
public class MeasurementTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void testBasicMeasurement() {
        // Create a 100x100 16-bit image with uniform value 500
        ShortProcessor sp = new ShortProcessor(100, 100);
        sp.set(500);
        ImagePlus imp = new ImagePlus("uniform", sp);

        // Create a 50x50 rectangular ROI starting at (10, 10)
        Roi roi = new Roi(10, 10, 50, 50);

        MeasurementResult result = ThreadSafeMeasure.measure(imp, roi);

        assertNotNull("Result should not be null", result);

        // Mean should be 500
        assertEquals("Mean should be 500", 500.0, result.mean, 0.01);

        // Area: 50*50 = 2500 pixels (uncalibrated, so pixelWidth=pixelHeight=1)
        assertEquals("Area should be 2500", 2500.0, result.area, 0.01);

        // RawIntDen = sum of pixel values = 500 * 2500 = 1,250,000
        assertEquals("RawIntDen should be 1,250,000",
                1_250_000.0, result.rawIntDen, 0.01);

        // IntDen = Area * Mean = 2500 * 500 = 1,250,000
        assertEquals("IntDen should be 1,250,000",
                1_250_000.0, result.intDen, 0.01);
    }

    @Test
    public void testMeasurementWithBackground() {
        // Create a 100x100 16-bit image with uniform value 500
        ShortProcessor sp = new ShortProcessor(100, 100);
        sp.set(500);
        ImagePlus imp = new ImagePlus("signal", sp);

        // Signal ROI
        Roi signalRoi = new Roi(10, 10, 50, 50);

        // Background ROI: set background region to 100
        // Since the whole image is 500, we need a separate approach.
        // Create an image where signal area = 500 and background area = 100
        ShortProcessor sp2 = new ShortProcessor(100, 100);
        sp2.set(500);
        // Set the background region to 100
        for (int y = 70; y < 90; y++) {
            for (int x = 70; x < 90; x++) {
                sp2.set(x, y, 100);
            }
        }
        ImagePlus imp2 = new ImagePlus("mixed", sp2);

        Roi backgroundRoi = new Roi(70, 70, 20, 20);

        MeasurementResult result = ThreadSafeMeasure.measureWithBackground(
                imp2, signalRoi, backgroundRoi);

        assertNotNull("Result should not be null", result);

        // Signal mean should be 500, area should be 2500
        assertEquals("Signal mean should be 500", 500.0, result.mean, 0.01);
        assertEquals("Signal area should be 2500", 2500.0, result.area, 0.01);

        // IntDen = 2500 * 500 = 1,250,000
        assertEquals("IntDen should be 1,250,000", 1_250_000.0, result.intDen, 0.01);

        // Background mean = 100
        // CTCF = IntDen - (Area * Mean_background) = 1,250,000 - (2500 * 100) = 1,000,000
        assertEquals("CTCF should be 1,000,000", 1_000_000.0, result.ctcf, 0.01);
    }

    @Test
    public void testThresholdedMeasurement() {
        // Create a 100x100 16-bit image
        ShortProcessor sp = new ShortProcessor(100, 100);

        // Fill top half with 100 (below threshold)
        for (int y = 0; y < 50; y++) {
            for (int x = 0; x < 100; x++) {
                sp.set(x, y, 100);
            }
        }
        // Fill bottom half with 500 (above threshold)
        for (int y = 50; y < 100; y++) {
            for (int x = 0; x < 100; x++) {
                sp.set(x, y, 500);
            }
        }

        ImagePlus imp = new ImagePlus("threshold_test", sp);

        // ROI covers the entire image
        Roi roi = new Roi(0, 0, 100, 100);

        // Threshold at 200: only pixels >= 200 should be counted
        MeasurementResult result = ThreadSafeMeasure.measureThresholded(
                imp, roi, 200.0, 65535.0);

        assertNotNull("Result should not be null", result);

        // Total pixels in ROI = 100*100 = 10,000
        // Thresholded pixels (value=500, bottom half) = 100*50 = 5,000
        // percentArea = 5000/10000 * 100 = 50%
        assertEquals("Percent area should be 50%", 50.0, result.percentArea, 0.01);

        // Mean of thresholded pixels = 500
        assertEquals("Mean of thresholded pixels should be 500",
                500.0, result.mean, 0.01);

        // RawIntDen = sum of thresholded pixel values = 500 * 5000 = 2,500,000
        assertEquals("RawIntDen should be 2,500,000",
                2_500_000.0, result.rawIntDen, 0.01);
    }

    @Test
    public void testRoiSaveAndLoad() throws IOException {
        File zipFile = new File(tempFolder.getRoot(), "test_rois.zip");
        String zipPath = zipFile.getAbsolutePath();

        // Create a rectangular ROI
        Roi original = new Roi(25, 30, 100, 80);
        original.setName("TestROI");

        // Save to zip
        RoiIO.saveRoisToZip(new Roi[]{original}, zipPath);
        assertTrue("ROI zip file should exist", zipFile.exists());

        // Load back
        Roi[] loaded = RoiIO.loadRoisFromZip(zipPath);
        assertNotNull("Loaded ROIs should not be null", loaded);
        assertEquals("Should have 1 ROI", 1, loaded.length);

        Roi loadedRoi = loaded[0];
        assertNotNull("Loaded ROI should not be null", loadedRoi);

        // Verify bounds match
        assertEquals("X should match", 25, loadedRoi.getBounds().x);
        assertEquals("Y should match", 30, loadedRoi.getBounds().y);
        assertEquals("Width should match", 100, loadedRoi.getBounds().width);
        assertEquals("Height should match", 80, loadedRoi.getBounds().height);
    }

    @Test
    public void testClearOutsideRoi() {
        // Create a 100x100 image with all pixels = 1000
        ShortProcessor sp = new ShortProcessor(100, 100);
        sp.set(1000);
        ImagePlus imp = new ImagePlus("clear_test", sp);

        // Create a circular ROI centered at (50, 50) with radius ~20
        // OvalRoi(x, y, width, height) - defines the bounding box
        OvalRoi ovalRoi = new OvalRoi(30, 30, 40, 40);

        // Clear outside the ROI
        RoiOps.clearOutsideRoi(imp, ovalRoi);

        ShortProcessor rp = (ShortProcessor) imp.getProcessor();

        // Pixels inside the oval should still be 1000
        // Center of the oval (50, 50) should definitely be inside
        assertEquals("Center pixel should still be 1000",
                1000, rp.get(50, 50));

        // Pixels clearly outside the oval should be 0
        // Corner (0, 0) is well outside
        assertEquals("Corner pixel should be 0", 0, rp.get(0, 0));
        assertEquals("Top-left corner should be 0", 0, rp.get(0, 0));
        assertEquals("Bottom-right corner should be 0", 0, rp.get(99, 99));
        assertEquals("Top-right corner should be 0", 0, rp.get(99, 0));
        assertEquals("Bottom-left corner should be 0", 0, rp.get(0, 99));
    }
}
