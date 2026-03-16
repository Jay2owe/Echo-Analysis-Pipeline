package echo.pipeline.analyses;

/**
 * Common interface for all Echo pipeline analysis modules.
 * Each analysis is a self-contained processing step that operates
 * on a directory containing Echo Revolutions microscope data.
 */
public interface Analysis {

    /**
     * Execute this analysis on the given directory.
     *
     * @param directory path to the Echo dataset directory containing ScanInfo.xml
     */
    void execute(String directory);

    /** Whether to run in headless mode (no interactive dialogs). */
    default boolean headless() { return false; }

    /** Whether to use aggressive memory management (explicit GC between images). */
    default boolean aggressiveMemory() { return false; }

    /** Whether to print verbose log output. */
    default boolean verbose() { return false; }

    /** Number of parallel threads for image processing. */
    default int parallelThreads() { return 1; }

    /** Whether to generate a quality report. */
    default boolean qualityReport() { return false; }

    /** Overwrite behaviour: "auto" re-processes, "skip" keeps existing output. */
    default String overwriteBehaviour() { return "auto"; }
}
