package echo.pipeline;

import echo.pipeline.echo.EchoConfig;
import echo.pipeline.echo.EchoConfigIO;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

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
 * Tests for {@link EchoConfig} and {@link EchoConfigIO}.
 *
 * <p>Covers default construction, JSON round-trip serialization,
 * save/load to disk, and legacy preferences import.
 */
public class EchoConfigTest {

    @Rule
    public TemporaryFolder tempDir = new TemporaryFolder();

    private File datasetDir;

    @Before
    public void setUp() throws Exception {
        datasetDir = tempDir.newFolder("dataset");
    }

    // ------------------------------------------------------------------ tests

    /**
     * A default-constructed EchoConfig should have sensible, safe defaults
     * that will not cause NullPointerExceptions or invalid behaviour.
     */
    @Test
    public void testDefaultConfig() {
        EchoConfig cfg = new EchoConfig();

        // Channel arrays should be empty, not null
        assertNotNull("channelNames should not be null", cfg.channelNames);
        assertNotNull("channelColors should not be null", cfg.channelColors);
        assertNotNull("processingMethods should not be null", cfg.processingMethods);
        assertNotNull("automaticContrast should not be null", cfg.automaticContrast);
        assertNotNull("customMinMax should not be null", cfg.customMinMax);
        assertNotNull("subtractedChannels should not be null", cfg.subtractedChannels);

        assertEquals("Default channel count should be 0", 0, cfg.getChannelCount());
        assertEquals(0, cfg.channelNames.length);
        assertEquals(0, cfg.channelColors.length);

        // Scalar defaults
        assertEquals("None", cfg.backgroundChannel);
        assertFalse("createMerge should default to false", cfg.createMerge);
        assertEquals("", cfg.mergeChannels);
        assertTrue("saveTiffs should default to true", cfg.saveTiffs);
        assertFalse("savePngs should default to false", cfg.savePngs);
        assertFalse("convert8bit should default to false", cfg.convert8bit);

        // Stitching defaults
        assertEquals(3, cfg.tileOverlapPercent);
        assertEquals(0.30, cfg.stitchingRegressionThreshold, 0.001);
    }

    /**
     * Save a config to disk via EchoConfigIO.save(), reload it with
     * EchoConfigIO.load(), and verify all fields survive the round trip.
     */
    @Test
    public void testSaveAndLoad() {
        EchoConfig original = new EchoConfig();
        original.channelNames = new String[]{"DAPI", "GFP", "mCherry"};
        original.channelColors = new String[]{"Blue", "Green", "Red"};
        original.processingMethods = new int[]{2, 3, 0};
        original.automaticContrast = new double[]{0.35, 0.0, 0.35};
        original.customMinMax = new String[]{"0", "50-12000", "0"};
        original.backgroundChannel = "None";
        original.subtractedChannels = new String[]{"GFP"};
        original.createMerge = true;
        original.mergeChannels = "1-2,2-3";
        original.saveTiffs = true;
        original.savePngs = true;
        original.convert8bit = true;
        original.tileOverlapPercent = 5;
        original.stitchingRegressionThreshold = 0.25;

        // Save
        EchoConfigIO.save(original, datasetDir.getAbsolutePath());

        // Verify the config directory was created
        assertTrue("Config file should exist after save",
            EchoConfigIO.exists(datasetDir.getAbsolutePath()));

        // Load
        EchoConfig loaded = EchoConfigIO.load(datasetDir.getAbsolutePath());
        assertNotNull("Loaded config should not be null", loaded);

        // Verify all fields
        assertArrayEquals(original.channelNames, loaded.channelNames);
        assertArrayEquals(original.channelColors, loaded.channelColors);
        assertArrayEquals(original.processingMethods, loaded.processingMethods);
        assertArrayEquals(original.automaticContrast, loaded.automaticContrast, 0.001);
        assertArrayEquals(original.customMinMax, loaded.customMinMax);
        assertEquals(original.backgroundChannel, loaded.backgroundChannel);
        assertArrayEquals(original.subtractedChannels, loaded.subtractedChannels);
        assertEquals(original.createMerge, loaded.createMerge);
        assertEquals(original.mergeChannels, loaded.mergeChannels);
        assertEquals(original.saveTiffs, loaded.saveTiffs);
        assertEquals(original.savePngs, loaded.savePngs);
        assertEquals(original.convert8bit, loaded.convert8bit);
        assertEquals(original.tileOverlapPercent, loaded.tileOverlapPercent);
        assertEquals(original.stitchingRegressionThreshold,
            loaded.stitchingRegressionThreshold, 0.001);
        assertEquals(3, loaded.getChannelCount());
    }

    /**
     * Create a legacy Echo_Image_Preferences.txt in a temp directory,
     * import it via EchoConfigIO, and verify all fields parse correctly.
     */
    @Test
    public void testImportLegacyPreferences() throws Exception {
        String legacyContent =
            "<Channel Names> DAPI,hAPP,mCherry,Luc </Channel Names>\n" +
            "<Channel Colors> Blue,Green,Red,Magenta </Channel Colors>\n" +
            "<Processing> 1 </Processing>\n" +
            "<Processing Methods> 2,3,0,3 </Processing Methods>\n" +
            "<Automatic Contrast> 0.35,0.35,0,0.35 </Automatic Contrast>\n" +
            "<Custom Min-Max> 0,12000-50000,0,1300-42000 </Custom Min-Max>\n" +
            "<Background Channel> None </Background Channel>\n" +
            "<Subtracted Channels> mCherry,Luc </Subtracted Channels>\n" +
            "<Create Merge> 1 </Create Merge>\n" +
            "<Merge Channels> 2-4,3-4,2-3 </Merge Channels>\n" +
            "<Save Tifs> 1 </Save Tifs>\n" +
            "<Save PNGs> 0 </Save PNGs>\n" +
            "<Convert 8-bit> 1 </Convert 8-bit>\n";

        // Write the legacy file with the expected naming convention
        File legacyFile = new File(datasetDir, "Echo_Image_Preferences.txt");
        try (Writer w = new OutputStreamWriter(
                new FileOutputStream(legacyFile), StandardCharsets.UTF_8)) {
            w.write(legacyContent);
        }

        EchoConfig cfg = EchoConfigIO.importLegacyPreferences(datasetDir.getAbsolutePath());
        assertNotNull("Legacy import should return a config", cfg);

        // Channel names
        assertEquals(4, cfg.getChannelCount());
        assertArrayEquals(new String[]{"DAPI", "hAPP", "mCherry", "Luc"}, cfg.channelNames);

        // Channel colors
        assertArrayEquals(new String[]{"Blue", "Green", "Red", "Magenta"}, cfg.channelColors);

        // Processing methods (the specific <Processing Methods> tag takes precedence)
        assertArrayEquals(new int[]{2, 3, 0, 3}, cfg.processingMethods);

        // Automatic contrast
        assertArrayEquals(new double[]{0.35, 0.35, 0.0, 0.35}, cfg.automaticContrast, 0.001);

        // Custom min-max
        assertArrayEquals(new String[]{"0", "12000-50000", "0", "1300-42000"}, cfg.customMinMax);

        // Background
        assertEquals("None", cfg.backgroundChannel);

        // Subtracted channels
        assertArrayEquals(new String[]{"mCherry", "Luc"}, cfg.subtractedChannels);

        // Merge
        assertTrue("Create merge should be true", cfg.createMerge);
        assertEquals("2-4,3-4,2-3", cfg.mergeChannels);

        // Export options
        assertTrue("Save TIFFs should be true", cfg.saveTiffs);
        assertFalse("Save PNGs should be false", cfg.savePngs);
        assertTrue("Convert 8-bit should be true", cfg.convert8bit);
    }

    /**
     * Serialize an EchoConfig to a JSON string with Gson, deserialize it back,
     * and verify the round-trip preserves all fields.
     */
    @Test
    public void testConfigJsonRoundTrip() {
        Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

        EchoConfig original = new EchoConfig();
        original.channelNames = new String[]{"DAPI", "GFP"};
        original.channelColors = new String[]{"Blue", "Green"};
        original.processingMethods = new int[]{2, 0};
        original.automaticContrast = new double[]{0.35, 0.0};
        original.customMinMax = new String[]{"0", "0"};
        original.backgroundChannel = "DAPI";
        original.subtractedChannels = new String[]{"GFP"};
        original.createMerge = true;
        original.mergeChannels = "1-2";
        original.saveTiffs = false;
        original.savePngs = true;
        original.convert8bit = true;
        original.tileOverlapPercent = 10;
        original.stitchingRegressionThreshold = 0.50;

        // Serialize to JSON string
        String json = gson.toJson(original);
        assertNotNull("JSON string should not be null", json);
        assertTrue("JSON should contain channelNames", json.contains("channelNames"));
        assertTrue("JSON should contain DAPI", json.contains("DAPI"));

        // Deserialize back
        EchoConfig restored = gson.fromJson(json, EchoConfig.class);
        assertNotNull("Deserialized config should not be null", restored);

        // Verify all fields
        assertArrayEquals(original.channelNames, restored.channelNames);
        assertArrayEquals(original.channelColors, restored.channelColors);
        assertArrayEquals(original.processingMethods, restored.processingMethods);
        assertArrayEquals(original.automaticContrast, restored.automaticContrast, 0.001);
        assertArrayEquals(original.customMinMax, restored.customMinMax);
        assertEquals(original.backgroundChannel, restored.backgroundChannel);
        assertArrayEquals(original.subtractedChannels, restored.subtractedChannels);
        assertEquals(original.createMerge, restored.createMerge);
        assertEquals(original.mergeChannels, restored.mergeChannels);
        assertEquals(original.saveTiffs, restored.saveTiffs);
        assertEquals(original.savePngs, restored.savePngs);
        assertEquals(original.convert8bit, restored.convert8bit);
        assertEquals(original.tileOverlapPercent, restored.tileOverlapPercent);
        assertEquals(original.stitchingRegressionThreshold,
            restored.stitchingRegressionThreshold, 0.001);
        assertEquals(original.getChannelCount(), restored.getChannelCount());
    }

    /**
     * Loading from a directory with no config file should return null.
     */
    @Test
    public void testLoadNonExistentConfig() {
        EchoConfig cfg = EchoConfigIO.load(datasetDir.getAbsolutePath());
        assertNull("Load from empty dir should return null", cfg);
        assertFalse("exists() should return false for empty dir",
            EchoConfigIO.exists(datasetDir.getAbsolutePath()));
    }

    /**
     * Importing legacy preferences from a directory with no legacy file
     * should return null.
     */
    @Test
    public void testImportLegacyNoFile() {
        EchoConfig cfg = EchoConfigIO.importLegacyPreferences(datasetDir.getAbsolutePath());
        assertNull("Import from dir with no legacy file should return null", cfg);
    }

    /**
     * Verify the hex-to-LUT mapping utility in EchoConfig.
     */
    @Test
    public void testMapHexToLut() {
        assertEquals("Blue", EchoConfig.mapHexToLut("#0000FF"));
        assertEquals("Blue", EchoConfig.mapHexToLut("#0000ff"));
        assertEquals("Green", EchoConfig.mapHexToLut("#00FF00"));
        assertEquals("Red", EchoConfig.mapHexToLut("#FF0000"));
        assertEquals("Magenta", EchoConfig.mapHexToLut("#FF00FF"));
        assertEquals("Cyan", EchoConfig.mapHexToLut("#00FFFF"));
        assertEquals("Yellow", EchoConfig.mapHexToLut("#FFFF00"));
        assertEquals("Grays", EchoConfig.mapHexToLut("#FFFFFF"));
        assertEquals("Grays", EchoConfig.mapHexToLut(null));
        assertEquals("Grays", EchoConfig.mapHexToLut(""));
    }

    /**
     * parseLegacyContent with only a Processing tag (no Processing Methods)
     * should apply the single method to all channels.
     */
    @Test
    public void testLegacySingleProcessingFallback() {
        String content =
            "<Channel Names> DAPI,GFP </Channel Names>\n" +
            "<Processing> 2 </Processing>\n";

        EchoConfig cfg = EchoConfigIO.parseLegacyContent(content);
        assertNotNull(cfg);
        assertEquals(2, cfg.getChannelCount());
        // Both channels should get method=2
        assertArrayEquals(new int[]{2, 2}, cfg.processingMethods);
    }
}
