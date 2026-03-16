package echo.pipeline;

import echo.pipeline.io.CsvExporter;
import echo.pipeline.io.ImageExporter;
import echo.pipeline.io.TileLoader;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Tests for I/O classes in echo.pipeline.io.
 */
public class IOTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    private File tempDir;

    @Before
    public void setUp() {
        tempDir = tempFolder.getRoot();
    }

    // -- CsvExporter tests --

    @Test
    public void testCsvWriteAndRead() {
        String csvPath = new File(tempDir, "test.csv").getAbsolutePath();

        String[] headers = {"Name", "Value", "Category"};
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"alpha", "100", "A"});
        rows.add(new String[]{"beta", "200", "B"});
        rows.add(new String[]{"gamma", "300", "C"});

        CsvExporter.writeTable(csvPath, headers, rows);

        // Verify the file was created
        assertTrue("CSV file should exist", new File(csvPath).exists());

        // Read it back
        List<String[]> readBack = CsvExporter.readTable(csvPath);
        assertNotNull("Read-back should not be null", readBack);
        assertEquals("Should have 4 rows (1 header + 3 data)", 4, readBack.size());

        // Check header
        assertArrayEquals("Headers should match", headers, readBack.get(0));

        // Check data rows
        assertArrayEquals("Row 1 should match",
                new String[]{"alpha", "100", "A"}, readBack.get(1));
        assertArrayEquals("Row 2 should match",
                new String[]{"beta", "200", "B"}, readBack.get(2));
        assertArrayEquals("Row 3 should match",
                new String[]{"gamma", "300", "C"}, readBack.get(3));
    }

    @Test
    public void testCsvAppendRows() throws IOException {
        // Write first CSV (destination)
        String destPath = new File(tempDir, "dest.csv").getAbsolutePath();
        String[] headers = {"Name", "Value"};
        List<String[]> rows1 = new ArrayList<>();
        rows1.add(new String[]{"alpha", "100"});
        CsvExporter.writeTable(destPath, headers, rows1);

        // Write second CSV (source)
        String sourcePath = new File(tempDir, "source.csv").getAbsolutePath();
        List<String[]> rows2 = new ArrayList<>();
        rows2.add(new String[]{"beta", "200"});
        rows2.add(new String[]{"gamma", "300"});
        CsvExporter.writeTable(sourcePath, headers, rows2);

        // Append source to destination
        CsvExporter.appendRows(sourcePath, destPath);

        // Read back the combined file
        List<String[]> combined = CsvExporter.readTable(destPath);
        assertNotNull("Combined result should not be null", combined);

        // Should have: 1 header + 1 original row + 2 appended rows = 4
        assertEquals("Should have 4 rows total", 4, combined.size());
        assertArrayEquals("Headers should be intact", headers, combined.get(0));
        assertArrayEquals("Original row should be intact",
                new String[]{"alpha", "100"}, combined.get(1));
        assertArrayEquals("First appended row",
                new String[]{"beta", "200"}, combined.get(2));
        assertArrayEquals("Second appended row",
                new String[]{"gamma", "300"}, combined.get(3));
    }

    @Test
    public void testCsvQuoting() {
        String csvPath = new File(tempDir, "quoted.csv").getAbsolutePath();

        String[] headers = {"Field1", "Field2"};
        List<String[]> rows = new ArrayList<>();
        // Field with comma
        rows.add(new String[]{"hello, world", "normal"});
        // Field with double quote
        rows.add(new String[]{"say \"hello\"", "test"});

        CsvExporter.writeTable(csvPath, headers, rows);

        // Read back and verify round-trip
        List<String[]> readBack = CsvExporter.readTable(csvPath);
        assertNotNull("Read-back should not be null", readBack);
        assertEquals("Should have 3 rows", 3, readBack.size());

        assertEquals("Comma field should round-trip correctly",
                "hello, world", readBack.get(1)[0]);
        assertEquals("Normal field should round-trip correctly",
                "normal", readBack.get(1)[1]);
        assertEquals("Quote field should round-trip correctly",
                "say \"hello\"", readBack.get(2)[0]);
        assertEquals("Test field should round-trip correctly",
                "test", readBack.get(2)[1]);
    }

    // -- ImageExporter tests --

    @Test
    public void testImageExporterCreateOutputDirs() {
        String baseDir = new File(tempDir, "output").getAbsolutePath();

        ImageExporter.createOutputDirectories(baseDir, "IMAGE");

        assertTrue("Images/ should exist",
                new File(baseDir, "Images").isDirectory());
        assertTrue("Tiles/ should exist",
                new File(baseDir, "Tiles").isDirectory());
        assertTrue("ROIs/ should exist",
                new File(baseDir, "ROIs").isDirectory());
        assertTrue("Data Analysis/ should exist",
                new File(baseDir, "Data Analysis").isDirectory());
    }

    // -- TileLoader tests --

    @Test
    public void testTileLoaderListFiles() throws IOException {
        // Create some tile files in temp dir
        File tileDir = tempFolder.newFolder("tiles");

        // Create files in non-sorted order
        new File(tileDir, "Tile000003.tif").createNewFile();
        new File(tileDir, "Tile000001.tif").createNewFile();
        new File(tileDir, "Tile000002.tif").createNewFile();
        // Add a non-tile file that should be excluded
        new File(tileDir, "other.txt").createNewFile();

        String[] tiles = TileLoader.listTileFiles(tileDir.getAbsolutePath());

        assertNotNull("Tile list should not be null", tiles);
        assertEquals("Should find 3 tile files", 3, tiles.length);

        // Verify sorted order
        assertEquals("First tile", "Tile000001.tif", tiles[0]);
        assertEquals("Second tile", "Tile000002.tif", tiles[1]);
        assertEquals("Third tile", "Tile000003.tif", tiles[2]);
    }
}
