package echo.pipeline.cli;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Data class holding parsed CLI / batch-mode configuration.
 *
 * <p>Populated by {@link CLIArgumentParser} from an ImageJ macro options string.
 */
public class CLIConfig {

    /** Path to the Echo dataset directory. */
    public String directory;

    /** Zero-based indices of analyses to run (e.g. 0=Configure, 1=Visualisation). */
    public List<Integer> analysisIndices;

    /** Print verbose log output. */
    public boolean verbose;

    /** Run in headless mode (no interactive dialogs). */
    public boolean headless;

    /** Generate a quality report after processing. */
    public boolean qualityReport;

    /** Default constructor -- empty / false defaults. */
    public CLIConfig() {
        this.directory = "";
        this.analysisIndices = new ArrayList<>();
        this.verbose = false;
        this.headless = false;
        this.qualityReport = false;
    }

    @Override
    public String toString() {
        return "CLIConfig{" +
                "directory='" + directory + '\'' +
                ", analyses=" + analysisIndices +
                ", verbose=" + verbose +
                ", headless=" + headless +
                ", qualityReport=" + qualityReport +
                '}';
    }
}
