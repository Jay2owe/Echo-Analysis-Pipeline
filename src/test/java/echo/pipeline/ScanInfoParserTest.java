package echo.pipeline;

import echo.pipeline.echo.ScanInfo;
import echo.pipeline.echo.ScanInfoParser;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

/**
 * Tests for {@link ScanInfoParser} and {@link ScanInfo}.
 *
 * <p>Uses a TemporaryFolder rule to create disposable ScanInfo.xml files
 * that exercise the DOM/XPath parsing logic.
 */
public class ScanInfoParserTest {

    @Rule
    public TemporaryFolder tempDir = new TemporaryFolder();

    private File scanDir;

    @Before
    public void setUp() throws Exception {
        scanDir = tempDir.newFolder("dataset");
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Write a UTF-8 XML string to ScanInfo.xml inside the given directory.
     */
    private File writeScanInfoXml(File directory, String xmlContent) throws Exception {
        File file = new File(directory, "ScanInfo.xml");
        try (Writer w = new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.UTF_8)) {
            w.write(xmlContent);
        }
        return file;
    }

    // ------------------------------------------------------------------ tests

    /**
     * Parse a minimal ScanInfo.xml with 2 channels and verify every field
     * that the parser extracts.
     *
     * <p>The XML uses the actual group names the parser expects:
     * "Info", "Calibration", "Channels", "Scan", "Experiment".
     */
    @Test
    public void testParseBasicScanInfo() throws Exception {
        String xml =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
            "<Groups>\n" +
            "  <Group Name=\"Info\">\n" +
            "    <Settings>\n" +
            "      <Setting Parameter=\"Sample ID\">SAMPLE-001</Setting>\n" +
            "      <Setting Parameter=\"Case ID\">CASE-A</Setting>\n" +
            "      <Setting Parameter=\"Percent Complete\">100.0</Setting>\n" +
            "    </Settings>\n" +
            "  </Group>\n" +
            "  <Group Name=\"Calibration\">\n" +
            "    <Settings>\n" +
            "      <Setting Parameter=\"ObjectiveName\">20x/0.45 LWD CC</Setting>\n" +
            "      <Setting Parameter=\"ObjectiveMag\">20</Setting>\n" +
            "      <Setting Parameter=\"LensNA\">0.45</Setting>\n" +
            "      <Setting Parameter=\"MicronsPerPixelX\">0.1772</Setting>\n" +
            "      <Setting Parameter=\"MicronsPerPixelY\">0.1769</Setting>\n" +
            "    </Settings>\n" +
            "  </Group>\n" +
            "  <Group Name=\"Scan\">\n" +
            "    <Settings>\n" +
            "      <Setting Parameter=\"Mosaic Width (pixels)\">4896</Setting>\n" +
            "      <Setting Parameter=\"Mosaic Height (pixels)\">4096</Setting>\n" +
            "    </Settings>\n" +
            "  </Group>\n" +
            "  <Group Name=\"Channels\">\n" +
            "    <Settings>\n" +
            "      <Setting Parameter=\"Channel_1_Name\">DAPI</Setting>\n" +
            "      <Setting Parameter=\"Channel_1_Color\">#FF0000FF</Setting>\n" +
            "      <Setting Parameter=\"Channel_1_ExposureMsec\">200</Setting>\n" +
            "      <Setting Parameter=\"Channel_1_Gain\">1.0</Setting>\n" +
            "      <Setting Parameter=\"Channel_1_LampValue\">50</Setting>\n" +
            "      <Setting Parameter=\"Channel_1_MainIndex\">0</Setting>\n" +
            "      <Setting Parameter=\"Channel_2_Name\">GFP</Setting>\n" +
            "      <Setting Parameter=\"Channel_2_Color\">#FF00FF00</Setting>\n" +
            "      <Setting Parameter=\"Channel_2_ExposureMsec\">500</Setting>\n" +
            "      <Setting Parameter=\"Channel_2_Gain\">5.0</Setting>\n" +
            "      <Setting Parameter=\"Channel_2_LampValue\">80</Setting>\n" +
            "      <Setting Parameter=\"Channel_2_MainIndex\">1</Setting>\n" +
            "    </Settings>\n" +
            "  </Group>\n" +
            "  <Group Name=\"Experiment\">\n" +
            "    <Settings>\n" +
            "      <Setting Parameter=\"ZStackEnabled\">False</Setting>\n" +
            "      <Setting Parameter=\"ZStackSpacingMicrons\">0</Setting>\n" +
            "      <Setting Parameter=\"ZStackRangeMicrons\">0</Setting>\n" +
            "      <Setting Parameter=\"ZStackPlanes\">0</Setting>\n" +
            "    </Settings>\n" +
            "  </Group>\n" +
            "</Groups>";

        File xmlFile = writeScanInfoXml(scanDir, xml);
        ScanInfo info = ScanInfoParser.parse(xmlFile.getAbsolutePath());

        assertNotNull("ScanInfo should not be null for valid XML", info);

        // Info group
        assertEquals("SAMPLE-001", info.getSampleId());
        assertEquals("CASE-A", info.getCaseId());
        assertEquals(100.0, info.getPercentComplete(), 0.001);

        // Calibration group
        assertEquals("20x/0.45 LWD CC", info.getObjectiveName());
        assertEquals(20.0, info.getMagnification(), 0.001);
        assertEquals(0.45, info.getNumericalAperture(), 0.001);
        assertEquals(0.1772, info.getMicronsPerPixelX(), 0.0001);
        assertEquals(0.1769, info.getMicronsPerPixelY(), 0.0001);

        // Scan group
        assertEquals(4896, info.getImageWidth());
        assertEquals(4096, info.getImageHeight());

        // Channels group
        assertEquals(2, info.getChannelCount());
        assertEquals("DAPI", info.getChannelName(0));
        assertEquals("GFP", info.getChannelName(1));

        // Raw colors include alpha prefix
        assertEquals("#FF0000FF", info.getChannelColorRaw(0));
        assertEquals("#FF00FF00", info.getChannelColorRaw(1));

        // Stripped colors (getChannelColor removes alpha)
        assertEquals("#0000FF", info.getChannelColor(0));
        assertEquals("#00FF00", info.getChannelColor(1));

        assertEquals(200.0, info.getExposureTime(0), 0.001);
        assertEquals(500.0, info.getExposureTime(1), 0.001);
        assertEquals(1.0, info.getGain(0), 0.001);
        assertEquals(5.0, info.getGain(1), 0.001);
        assertEquals(50.0, info.getLampValue(0), 0.001);
        assertEquals(80.0, info.getLampValue(1), 0.001);
        assertEquals(0, info.getChannelMainIndex(0));
        assertEquals(1, info.getChannelMainIndex(1));

        // Experiment group
        assertFalse("Z-stack should not be enabled", info.isZStackEnabled());
        assertEquals(0.0, info.getZStackSpacingMicrons(), 0.001);
        assertEquals(0.0, info.getZStackRangeMicrons(), 0.001);
        assertEquals(0, info.getZStackPlanes());
    }

    /**
     * Verify that channel count is correctly detected by probing
     * Channel_N_Name parameters. A 3-channel file should yield count=3.
     */
    @Test
    public void testParseChannelCount() throws Exception {
        String xml =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
            "<Groups>\n" +
            "  <Group Name=\"Channels\">\n" +
            "    <Settings>\n" +
            "      <Setting Parameter=\"Channel_1_Name\">DAPI</Setting>\n" +
            "      <Setting Parameter=\"Channel_2_Name\">GFP</Setting>\n" +
            "      <Setting Parameter=\"Channel_3_Name\">mCherry</Setting>\n" +
            "    </Settings>\n" +
            "  </Group>\n" +
            "</Groups>";

        File xmlFile = writeScanInfoXml(scanDir, xml);
        ScanInfo info = ScanInfoParser.parse(xmlFile.getAbsolutePath());

        assertNotNull("ScanInfo should not be null", info);
        assertEquals("Should detect 3 channels", 3, info.getChannelCount());
        assertEquals("DAPI", info.getChannelName(0));
        assertEquals("GFP", info.getChannelName(1));
        assertEquals("mCherry", info.getChannelName(2));
    }

    /**
     * When the XML file does not exist, parse() should return null
     * rather than throwing an exception.
     */
    @Test
    public void testMissingScanInfo() {
        String nonExistentPath = new File(scanDir, "ScanInfo.xml").getAbsolutePath();
        ScanInfo info = ScanInfoParser.parse(nonExistentPath);
        assertNull("Missing file should return null", info);
    }

    /**
     * When the XML file is malformed, parse() should return null
     * (graceful error handling) rather than propagating an exception.
     */
    @Test
    public void testMalformedXml() throws Exception {
        String badXml = "<?xml version=\"1.0\"?>\n<Groups><broken><not-closed>";
        File xmlFile = writeScanInfoXml(scanDir, badXml);

        ScanInfo info = ScanInfoParser.parse(xmlFile.getAbsolutePath());
        assertNull("Malformed XML should return null", info);
    }

    /**
     * parseFromDirectory should locate ScanInfo.xml by name inside
     * the given directory path.
     */
    @Test
    public void testParseFromDirectory() throws Exception {
        String xml =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
            "<Groups>\n" +
            "  <Group Name=\"Channels\">\n" +
            "    <Settings>\n" +
            "      <Setting Parameter=\"Channel_1_Name\">BF</Setting>\n" +
            "    </Settings>\n" +
            "  </Group>\n" +
            "</Groups>";

        writeScanInfoXml(scanDir, xml);
        ScanInfo info = ScanInfoParser.parseFromDirectory(scanDir.getAbsolutePath());

        assertNotNull("parseFromDirectory should find ScanInfo.xml", info);
        assertEquals(1, info.getChannelCount());
        assertEquals("BF", info.getChannelName(0));
    }

    /**
     * ScanInfo should return safe defaults when accessing channel indices
     * that are out of range.
     */
    @Test
    public void testOutOfRangeChannelAccess() throws Exception {
        String xml =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
            "<Groups>\n" +
            "  <Group Name=\"Channels\">\n" +
            "    <Settings>\n" +
            "      <Setting Parameter=\"Channel_1_Name\">DAPI</Setting>\n" +
            "    </Settings>\n" +
            "  </Group>\n" +
            "</Groups>";

        File xmlFile = writeScanInfoXml(scanDir, xml);
        ScanInfo info = ScanInfoParser.parse(xmlFile.getAbsolutePath());
        assertNotNull(info);
        assertEquals(1, info.getChannelCount());

        // Accessing index 5 (out of range) should return safe defaults
        assertEquals("Channel 6", info.getChannelName(5));
        assertEquals("#FFFFFF", info.getChannelColor(5));
        assertEquals(0.0, info.getExposureTime(5), 0.001);
        assertEquals(0.0, info.getGain(5), 0.001);
        assertEquals(0.0, info.getLampValue(5), 0.001);
    }

    /**
     * Verify that z-stack metadata is parsed correctly when enabled.
     */
    @Test
    public void testZStackMetadata() throws Exception {
        String xml =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
            "<Groups>\n" +
            "  <Group Name=\"Channels\">\n" +
            "    <Settings>\n" +
            "      <Setting Parameter=\"Channel_1_Name\">DAPI</Setting>\n" +
            "    </Settings>\n" +
            "  </Group>\n" +
            "  <Group Name=\"Experiment\">\n" +
            "    <Settings>\n" +
            "      <Setting Parameter=\"ZStackEnabled\">True</Setting>\n" +
            "      <Setting Parameter=\"ZStackSpacingMicrons\">2.5</Setting>\n" +
            "      <Setting Parameter=\"ZStackRangeMicrons\">25.0</Setting>\n" +
            "      <Setting Parameter=\"ZStackPlanes\">11</Setting>\n" +
            "    </Settings>\n" +
            "  </Group>\n" +
            "</Groups>";

        File xmlFile = writeScanInfoXml(scanDir, xml);
        ScanInfo info = ScanInfoParser.parse(xmlFile.getAbsolutePath());

        assertNotNull(info);
        assertTrue("Z-stack should be enabled", info.isZStackEnabled());
        assertEquals(2.5, info.getZStackSpacingMicrons(), 0.001);
        assertEquals(25.0, info.getZStackRangeMicrons(), 0.001);
        assertEquals(11, info.getZStackPlanes());
    }
}
