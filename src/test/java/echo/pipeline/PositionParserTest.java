package echo.pipeline;

import echo.pipeline.echo.DatasetType;
import echo.pipeline.echo.PositionData;
import echo.pipeline.echo.PositionParser;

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
 * Tests for {@link PositionParser}, {@link PositionData}, and {@link DatasetType}.
 *
 * <p>Creates temporary XYZPositions.txt files in UTF-8 (the parser falls back
 * to UTF-8 when UTF-16LE does not produce a valid header).
 */
public class PositionParserTest {

    @Rule
    public TemporaryFolder tempDir = new TemporaryFolder();

    private File scanDir;

    @Before
    public void setUp() throws Exception {
        scanDir = tempDir.newFolder("dataset");
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Write a UTF-8 positions file to XYZPositions.txt inside the given directory.
     */
    private File writePositionsFile(File directory, String content) throws Exception {
        File file = new File(directory, "XYZPositions.txt");
        try (Writer w = new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.UTF_8)) {
            w.write(content);
        }
        return file;
    }

    // ------------------------------------------------------------------ tests

    /**
     * Parse a 2-channel, 2x2 grid with no z-stack.
     * Verify channel count, grid dimensions, z range, and total position count.
     */
    @Test
    public void testParseSimplePositions() throws Exception {
        String content =
            "No,X,Y,Z,R,C,Ch,Zs,wMicrons,hMicrons,wPixels,hPixels\n" +
            "0,0.0,0.0,100.0,0,0,0,0,434.0,362.0,2448,2048\n" +
            "1,430.0,0.0,100.0,0,1,0,0,434.0,362.0,2448,2048\n" +
            "2,0.0,360.0,100.0,1,0,0,0,434.0,362.0,2448,2048\n" +
            "3,430.0,360.0,100.0,1,1,0,0,434.0,362.0,2448,2048\n" +
            "4,0.0,0.0,100.0,0,0,1,0,434.0,362.0,2448,2048\n" +
            "5,430.0,0.0,100.0,0,1,1,0,434.0,362.0,2448,2048\n" +
            "6,0.0,360.0,100.0,1,0,1,0,434.0,362.0,2448,2048\n" +
            "7,430.0,360.0,100.0,1,1,1,0,434.0,362.0,2448,2048\n";

        File file = writePositionsFile(scanDir, content);
        PositionData data = PositionParser.parse(file.getAbsolutePath());

        assertNotNull("PositionData should not be null for valid input", data);
        assertEquals("Should detect 2 channels", 2, data.getNumChannels());
        assertEquals("Should detect 2 rows", 2, data.getNumRows());
        assertEquals("Should detect 2 columns", 2, data.getNumCols());
        assertEquals("Z min should be 0", 0, data.getZMin());
        assertEquals("Z max should be 0", 0, data.getZMax());
        assertEquals("Total positions should be 8", 8, data.getPositions().size());

        // Tile dimensions
        assertEquals(2448, data.getImageWidthPixels());
        assertEquals(2048, data.getImageHeightPixels());
        assertEquals(434.0, data.getImageWidthMicrons(), 0.001);
        assertEquals(362.0, data.getImageHeightMicrons(), 0.001);

        // Derived properties
        assertTrue("2x2 grid should be tiled", data.isTiled());
        assertFalse("No z-stack when zMin == zMax", data.hasZStack());
        assertEquals("Tile count per channel per z-slice", 4, data.getTileCount());
        assertEquals("Z-slice count should be 1 when no stack", 1, data.getZSliceCount());

        // Channel-filtered positions
        assertEquals(4, data.getPositionsForChannel(0).size());
        assertEquals(4, data.getPositionsForChannel(1).size());
    }

    /**
     * Parse positions with z-stack slices 0 through 4 and verify
     * zMin, zMax, and z-slice count.
     */
    @Test
    public void testParseZStack() throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("No,X,Y,Z,R,C,Ch,Zs,wMicrons,hMicrons,wPixels,hPixels\n");
        int no = 0;
        for (int zs = 0; zs <= 4; zs++) {
            sb.append(String.format(
                "%d,0.0,0.0,%s,0,0,0,%d,434.0,362.0,2448,2048%n",
                no, String.valueOf(100.0 + zs * 2.5), zs));
            no++;
        }

        File file = writePositionsFile(scanDir, sb.toString());
        PositionData data = PositionParser.parse(file.getAbsolutePath());

        assertNotNull("PositionData should not be null", data);
        assertEquals("Z min should be 0", 0, data.getZMin());
        assertEquals("Z max should be 4", 4, data.getZMax());
        assertEquals("Z-slice count should be 5", 5, data.getZSliceCount());
        assertTrue("Should report hasZStack", data.hasZStack());
        assertFalse("Single tile (1x1) should not be tiled", data.isTiled());
        assertEquals(5, data.getPositions().size());
    }

    /**
     * Verify that DatasetType.classify() returns the correct type for all
     * four combinations of tiled and z-stacked booleans.
     */
    @Test
    public void testDatasetTypeClassification() {
        assertEquals("Not tiled, not stacked = IMAGE",
            DatasetType.IMAGE, DatasetType.classify(false, false));
        assertEquals("Tiled, not stacked = TILE",
            DatasetType.TILE, DatasetType.classify(true, false));
        assertEquals("Not tiled, stacked = IMAGE_STACK",
            DatasetType.IMAGE_STACK, DatasetType.classify(false, true));
        assertEquals("Tiled and stacked = TILE_STACK",
            DatasetType.TILE_STACK, DatasetType.classify(true, true));
    }

    /**
     * An empty file (header only, no data rows) should be handled gracefully
     * by returning null.
     */
    @Test
    public void testEmptyFile() throws Exception {
        // Header only -- no data rows
        String content = "No,X,Y,Z,R,C,Ch,Zs,wMicrons,hMicrons,wPixels,hPixels\n";
        File file = writePositionsFile(scanDir, content);
        PositionData data = PositionParser.parse(file.getAbsolutePath());

        // Parser returns null when there are no valid data rows
        assertNull("Header-only file should return null", data);
    }

    /**
     * A truly empty file (zero bytes) should return null.
     */
    @Test
    public void testCompletelyEmptyFile() throws Exception {
        String content = "";
        File file = writePositionsFile(scanDir, content);
        PositionData data = PositionParser.parse(file.getAbsolutePath());
        assertNull("Zero-byte file should return null", data);
    }

    /**
     * A non-existent file should return null without throwing.
     */
    @Test
    public void testMissingFile() {
        String nonExistentPath = new File(scanDir, "XYZPositions.txt").getAbsolutePath();
        PositionData data = PositionParser.parse(nonExistentPath);
        assertNull("Missing file should return null", data);
    }

    /**
     * parseFromDirectory should locate XYZPositions.txt by name inside
     * the given directory.
     */
    @Test
    public void testParseFromDirectory() throws Exception {
        String content =
            "No,X,Y,Z,R,C,Ch,Zs,wMicrons,hMicrons,wPixels,hPixels\n" +
            "0,0.0,0.0,100.0,0,0,0,0,434.0,362.0,2448,2048\n";

        writePositionsFile(scanDir, content);
        PositionData data = PositionParser.parseFromDirectory(scanDir.getAbsolutePath());

        assertNotNull("parseFromDirectory should find XYZPositions.txt", data);
        assertEquals(1, data.getPositions().size());
    }

    /**
     * Verify that getDistinctChannelIndices returns a sorted list of
     * unique channel values.
     */
    @Test
    public void testDistinctChannelIndices() throws Exception {
        String content =
            "No,X,Y,Z,R,C,Ch,Zs,wMicrons,hMicrons,wPixels,hPixels\n" +
            "0,0.0,0.0,100.0,0,0,2,0,434.0,362.0,2448,2048\n" +
            "1,0.0,0.0,100.0,0,0,0,0,434.0,362.0,2448,2048\n" +
            "2,0.0,0.0,100.0,0,0,1,0,434.0,362.0,2448,2048\n" +
            "3,0.0,0.0,100.0,0,0,2,0,434.0,362.0,2448,2048\n";

        File file = writePositionsFile(scanDir, content);
        PositionData data = PositionParser.parse(file.getAbsolutePath());

        assertNotNull(data);
        assertEquals(3, data.getNumChannels());
        assertEquals(java.util.Arrays.asList(0, 1, 2), data.getDistinctChannelIndices());
    }

    /**
     * DatasetType classification integrates with PositionData helper methods.
     */
    @Test
    public void testDatasetTypeFromPositionData() throws Exception {
        // 2x2 grid with z-stack: should be TILE_STACK
        StringBuilder sb = new StringBuilder();
        sb.append("No,X,Y,Z,R,C,Ch,Zs,wMicrons,hMicrons,wPixels,hPixels\n");
        int no = 0;
        for (int zs = 0; zs <= 2; zs++) {
            for (int r = 0; r < 2; r++) {
                for (int c = 0; c < 2; c++) {
                    sb.append(String.format(
                        "%d,%s,%s,100.0,%d,%d,0,%d,434.0,362.0,2448,2048%n",
                        no, String.valueOf(c * 430.0), String.valueOf(r * 360.0),
                        r, c, zs));
                    no++;
                }
            }
        }

        File file = writePositionsFile(scanDir, sb.toString());
        PositionData data = PositionParser.parse(file.getAbsolutePath());

        assertNotNull(data);
        assertTrue(data.isTiled());
        assertTrue(data.hasZStack());
        assertEquals(DatasetType.TILE_STACK,
            DatasetType.classify(data.isTiled(), data.hasZStack()));
    }
}
