package echo.pipeline;

import echo.pipeline.echo.EchoConfig;
import echo.pipeline.echo.ScanInfo;
import echo.pipeline.echo.ScanInfoParser;
import echo.pipeline.report.ProvenanceTracker;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

/**
 * Tests for {@link ProvenanceTracker}.
 */
public class ProvenanceTrackerTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    private ProvenanceTracker tracker;

    @Before
    public void setUp() {
        tracker = new ProvenanceTracker();
    }

    @Test
    public void testRecordStep() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("method", "rolling ball");
        params.put("radius", "50");

        tracker.recordStep("Background Subtraction", params);

        assertEquals(1, tracker.getSteps().size());
        ProvenanceTracker.ProcessingStep step = tracker.getSteps().get(0);
        assertEquals("Background Subtraction", step.name);
        assertEquals("rolling ball", step.parameters.get("method"));
        assertEquals("50", step.parameters.get("radius"));
        assertTrue("timestamp should be positive", step.timestamp > 0);
    }

    @Test
    public void testGenerateMethodsParagraph() throws Exception {
        // Create a minimal ScanInfo.xml and parse it to get a real ScanInfo object
        ScanInfo info = createTestScanInfo();
        assertNotNull("ScanInfo should be parsed successfully", info);

        tracker.recordMicroscopeInfo(info);

        // Create a minimal EchoConfig
        EchoConfig config = new EchoConfig();
        config.channelNames = new String[]{"DAPI", "GFP", "RFP"};
        config.channelColors = new String[]{"Blue", "Green", "Red"};
        config.processingMethods = new int[]{2, 1, 0};
        config.automaticContrast = new double[]{0.35, 0.35, 0.35};
        config.customMinMax = new String[]{"0", "0", "0"};
        config.backgroundChannel = "DAPI";
        config.createMerge = true;
        config.saveTiffs = true;
        config.savePngs = false;

        tracker.recordConfig(config);

        String paragraph = tracker.generateMethodsParagraph();

        assertTrue("Should mention Echo Revolutions",
                paragraph.contains("Echo Revolutions"));
        assertTrue("Should contain magnification (20x)",
                paragraph.contains("20x"));
        assertTrue("Should contain channel count",
                paragraph.contains("3-channel"));
        assertTrue("Should contain pixel size",
                paragraph.contains("0.325") || paragraph.contains("um/pixel"));
    }

    @Test
    public void testJsonSerialization() throws Exception {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("threshold", "128");
        tracker.recordStep("Thresholding", params);

        String json = tracker.toJson();

        assertNotNull(json);
        assertFalse("JSON should not be empty", json.isEmpty());
        assertTrue("JSON should contain pipelineVersion key",
                json.contains("\"pipelineVersion\""));
        assertTrue("JSON should contain processingSteps key",
                json.contains("\"processingSteps\""));
        assertTrue("JSON should contain the step name",
                json.contains("Thresholding"));
        assertTrue("JSON should contain the parameter",
                json.contains("\"threshold\""));
    }

    @Test
    public void testSaveToFile() throws Exception {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("key", "value");
        tracker.recordStep("Test Step", params);

        String outputDir = tempFolder.newFolder("provenance-output").getAbsolutePath();
        tracker.saveToFile(outputDir);

        File provenanceFile = new File(outputDir, "provenance.json");
        assertTrue("provenance.json should exist", provenanceFile.exists());

        String content = new String(Files.readAllBytes(provenanceFile.toPath()));
        assertTrue("File should have content", content.length() > 0);
        assertTrue("File should contain pipelineVersion",
                content.contains("\"pipelineVersion\""));
        assertTrue("File should contain the step name",
                content.contains("Test Step"));
    }

    // ---- Helper methods ----

    /**
     * Create a test ScanInfo by writing a minimal ScanInfo.xml to a temp
     * directory and parsing it with {@link ScanInfoParser}.
     */
    private ScanInfo createTestScanInfo() throws IOException {
        File xmlFile = new File(tempFolder.getRoot(), "ScanInfo.xml");
        try (FileWriter writer = new FileWriter(xmlFile)) {
            writer.write("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
            writer.write("<ScanInfo>\n");

            // Info group
            writer.write("  <Group Name=\"Info\">\n");
            writer.write("    <Settings>\n");
            writer.write("      <Setting Parameter=\"Sample ID\">TestSample</Setting>\n");
            writer.write("      <Setting Parameter=\"Case ID\">TestCase</Setting>\n");
            writer.write("      <Setting Parameter=\"Percent Complete\">100</Setting>\n");
            writer.write("    </Settings>\n");
            writer.write("  </Group>\n");

            // Calibration group
            writer.write("  <Group Name=\"Calibration\">\n");
            writer.write("    <Settings>\n");
            writer.write("      <Setting Parameter=\"ObjectiveName\">Plan Apo 20x</Setting>\n");
            writer.write("      <Setting Parameter=\"ObjectiveMag\">20</Setting>\n");
            writer.write("      <Setting Parameter=\"LensNA\">0.45</Setting>\n");
            writer.write("      <Setting Parameter=\"MicronsPerPixelX\">0.325</Setting>\n");
            writer.write("      <Setting Parameter=\"MicronsPerPixelY\">0.325</Setting>\n");
            writer.write("    </Settings>\n");
            writer.write("  </Group>\n");

            // Scan group
            writer.write("  <Group Name=\"Scan\">\n");
            writer.write("    <Settings>\n");
            writer.write("      <Setting Parameter=\"Mosaic Width (pixels)\">2448</Setting>\n");
            writer.write("      <Setting Parameter=\"Mosaic Height (pixels)\">2048</Setting>\n");
            writer.write("    </Settings>\n");
            writer.write("  </Group>\n");

            // Channels group (3 channels)
            writer.write("  <Group Name=\"Channels\">\n");
            writer.write("    <Settings>\n");
            writer.write("      <Setting Parameter=\"Channel_1_Name\">DAPI</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_1_Color\">#FF0000FF</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_1_ExposureMsec\">10</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_1_Gain\">1.0</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_1_MainIndex\">0</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_2_Name\">GFP</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_2_Color\">#FF00FF00</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_2_ExposureMsec\">50</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_2_Gain\">2.0</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_2_MainIndex\">1</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_3_Name\">RFP</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_3_Color\">#FFFF0000</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_3_ExposureMsec\">100</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_3_Gain\">3.0</Setting>\n");
            writer.write("      <Setting Parameter=\"Channel_3_MainIndex\">2</Setting>\n");
            writer.write("    </Settings>\n");
            writer.write("  </Group>\n");

            // Experiment group (no z-stack)
            writer.write("  <Group Name=\"Experiment\">\n");
            writer.write("    <Settings>\n");
            writer.write("      <Setting Parameter=\"ZStackEnabled\">False</Setting>\n");
            writer.write("    </Settings>\n");
            writer.write("  </Group>\n");

            writer.write("</ScanInfo>\n");
        }

        return ScanInfoParser.parse(xmlFile.getAbsolutePath());
    }
}
