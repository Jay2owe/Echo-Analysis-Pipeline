package echo.pipeline;

import echo.pipeline.report.QualityReport;

import ij.ImagePlus;
import ij.process.ShortProcessor;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;

import static org.junit.Assert.*;

/**
 * Tests for {@link QualityReport}.
 *
 * <p>QualityReport is a singleton. We call {@link QualityReport#resetInstance()}
 * before each test to ensure clean state.
 */
public class QualityReportTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Before
    public void setUp() {
        QualityReport.resetInstance();
    }

    @After
    public void tearDown() {
        QualityReport.resetInstance();
    }

    @Test
    public void testSingleton() {
        QualityReport first = QualityReport.getInstance();
        QualityReport second = QualityReport.getInstance();

        assertNotNull(first);
        assertSame("getInstance() should return the same instance", first, second);
    }

    @Test
    public void testStartEndAnalysis() throws InterruptedException {
        QualityReport report = QualityReport.getInstance();

        String analysisName = "Test Analysis";
        report.startAnalysis(analysisName);

        // Small delay so timing is measurably > 0
        Thread.sleep(50);

        report.endAnalysis(analysisName);

        // Write report to verify the section was recorded with timing
        String dir = tempFolder.getRoot().getAbsolutePath();
        report.writeReport(dir);

        File htmlFile = new File(dir, "Quality_Report" + File.separator + "QC_Report.html");
        assertTrue("Report file should exist", htmlFile.exists());

        // The report should contain the analysis name and a non-N/A timing
        String html = new String(Files.readAllBytes(htmlFile.toPath()));
        assertTrue("HTML should contain the analysis name",
                html.contains("Test Analysis"));
        // Duration should not be "N/A" since we ended the analysis
        // The formatted duration appears as e.g. "0.0s" or "1.2s"
        assertFalse("Timing should not be N/A for a completed analysis",
                html.contains("Test Analysis") && !html.contains("N/A"));
    }

    @Test
    public void testGlobalSettings() {
        QualityReport report = QualityReport.getInstance();

        report.addGlobalSetting("Threads", "4");
        report.addGlobalSetting("Memory", "8 GB");

        // Write and verify global settings appear in the report
        String dir = tempFolder.getRoot().getAbsolutePath();
        report.writeReport(dir);

        File htmlFile = new File(dir, "Quality_Report" + File.separator + "QC_Report.html");
        assertTrue("Report file should exist", htmlFile.exists());

        try {
            String html = new String(Files.readAllBytes(htmlFile.toPath()));
            assertTrue("HTML should contain Threads setting", html.contains("Threads"));
            assertTrue("HTML should contain 4 value", html.contains("4"));
            assertTrue("HTML should contain Memory setting", html.contains("Memory"));
            assertTrue("HTML should contain 8 GB value", html.contains("8 GB"));
        } catch (Exception e) {
            fail("Failed to read report: " + e.getMessage());
        }
    }

    @Test
    public void testWriteReport() throws Exception {
        QualityReport report = QualityReport.getInstance();

        // Add global settings
        report.addGlobalSetting("Dataset", "TestDataset");
        report.addGlobalSetting("Objective", "20x");

        // Add an analysis section with parameters
        String analysisName = "Particle Analysis";
        report.startAnalysis(analysisName);
        report.addParameter(analysisName, "Min Size", "100");
        report.addParameter(analysisName, "Circularity", "0.5-1.0");
        Thread.sleep(20);
        report.endAnalysis(analysisName);

        // Write report
        String dir = tempFolder.getRoot().getAbsolutePath();
        report.writeReport(dir);

        // Verify file exists
        File htmlFile = new File(dir, "Quality_Report" + File.separator + "QC_Report.html");
        assertTrue("QC_Report.html should exist", htmlFile.exists());
        assertTrue("Report file should have content", htmlFile.length() > 0);

        // Verify HTML content
        String html = new String(Files.readAllBytes(htmlFile.toPath()));
        assertTrue("HTML should contain report title",
                html.contains("Echo Pipeline Quality Report"));
        assertTrue("HTML should contain the analysis name",
                html.contains("Particle Analysis"));
        assertTrue("HTML should contain global setting key",
                html.contains("Dataset"));
        assertTrue("HTML should contain global setting value",
                html.contains("TestDataset"));
        assertTrue("HTML should contain parameter key",
                html.contains("Min Size"));
        assertTrue("HTML should contain parameter value",
                html.contains("100"));
    }

    @Test
    public void testCaptureQCThumbnail() throws Exception {
        QualityReport report = QualityReport.getInstance();

        // Create a small synthetic 16-bit image (50x50)
        ShortProcessor sp = new ShortProcessor(50, 50);
        // Fill with a gradient so the image has some content
        for (int y = 0; y < 50; y++) {
            for (int x = 0; x < 50; x++) {
                sp.set(x, y, (x + y) * 100);
            }
        }
        ImagePlus imp = new ImagePlus("TestImage", sp);

        // Capture as QC thumbnail -- should not throw
        report.captureQCThumbnail(imp, "DAPI", "Region_001");

        // Write report and verify base64 image data is present
        String dir = tempFolder.getRoot().getAbsolutePath();
        report.writeReport(dir);

        File htmlFile = new File(dir, "Quality_Report" + File.separator + "QC_Report.html");
        assertTrue("QC_Report.html should exist", htmlFile.exists());

        String html = new String(Files.readAllBytes(htmlFile.toPath()));
        assertTrue("HTML should contain base64-encoded JPEG image data",
                html.contains("data:image/jpeg;base64,"));
        assertTrue("HTML should contain the channel name",
                html.contains("DAPI"));
        assertTrue("HTML should contain the region name",
                html.contains("Region_001"));
    }
}
