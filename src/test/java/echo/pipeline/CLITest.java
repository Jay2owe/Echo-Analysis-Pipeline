package echo.pipeline;

import echo.pipeline.cli.CLIArgumentParser;
import echo.pipeline.cli.CLIConfig;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

/**
 * Tests for {@link CLIArgumentParser} and {@link CLIConfig}.
 */
public class CLITest {

    @Test
    public void testParseBasicOptions() {
        String options = "dir=[C:\\test\\path] analyses=0,1,2 verbose quality_report";
        CLIConfig config = CLIArgumentParser.parse(options);

        assertEquals("C:\\test\\path", config.directory);
        assertEquals(Arrays.asList(0, 1, 2), config.analysisIndices);
        assertTrue("verbose should be true", config.verbose);
        assertTrue("qualityReport should be true", config.qualityReport);
        assertFalse("headless should be false", config.headless);
    }

    @Test
    public void testParseMinimalOptions() {
        String options = "dir=[/some/path]";
        CLIConfig config = CLIArgumentParser.parse(options);

        assertEquals("/some/path", config.directory);
        assertTrue("analysisIndices should be empty", config.analysisIndices.isEmpty());
        assertFalse("verbose should be false", config.verbose);
        assertFalse("headless should be false", config.headless);
        assertFalse("qualityReport should be false", config.qualityReport);
    }

    @Test
    public void testParseMissingDir() {
        String options = "analyses=0,1";
        CLIConfig config = CLIArgumentParser.parse(options);

        // directory defaults to empty string when not provided
        assertTrue("directory should be null or empty",
                config.directory == null || config.directory.isEmpty());
        assertEquals(Arrays.asList(0, 1), config.analysisIndices);
    }

    @Test
    public void testParseWithSpacesInPath() {
        String options = "dir=[C:\\My Documents\\test data]";
        CLIConfig config = CLIArgumentParser.parse(options);

        assertEquals("C:\\My Documents\\test data", config.directory);
    }

    @Test
    public void testParseEmptyString() {
        CLIConfig config = CLIArgumentParser.parse("");

        // Should return a valid config with defaults, not throw
        assertNotNull(config);
        assertTrue("directory should be null or empty",
                config.directory == null || config.directory.isEmpty());
        assertTrue("analysisIndices should be empty", config.analysisIndices.isEmpty());
        assertFalse(config.verbose);
        assertFalse(config.headless);
        assertFalse(config.qualityReport);
    }

    @Test
    public void testParseNullString() {
        CLIConfig config = CLIArgumentParser.parse(null);

        assertNotNull(config);
        assertTrue("directory should be null or empty",
                config.directory == null || config.directory.isEmpty());
    }
}
