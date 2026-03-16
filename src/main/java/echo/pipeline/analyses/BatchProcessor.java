package echo.pipeline.analyses;

import echo.pipeline.echo.EchoDataset;
import ij.IJ;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Multi-experiment batch processing utility.
 *
 * <p>Discovers Echo datasets under a root directory and runs a set of
 * analyses across all of them, either sequentially or in parallel.
 * This is NOT an {@link Analysis} implementation -- it orchestrates
 * analyses across multiple datasets.
 *
 * <p>Usage:
 * <pre>
 *   Analysis[] analyses = { new VisualisationAnalysis(false, false) };
 *   BatchProcessor.processAll("/path/to/experiments", analyses, false);
 * </pre>
 */
public class BatchProcessor {

    private BatchProcessor() { /* utility class */ }

    /**
     * Discover all Echo datasets under a root directory.
     *
     * @param rootDirectory root directory to search recursively
     * @return list of discovered datasets (may be empty, never null)
     */
    public static List<EchoDataset> discoverAll(String rootDirectory) {
        return EchoDataset.discoverAll(rootDirectory);
    }

    /**
     * Process all discovered datasets sequentially with the given analyses.
     *
     * <p>For each dataset, all analyses are run in order. If {@code stopOnError}
     * is false, exceptions from individual datasets are caught and logged,
     * and processing continues with the next dataset.
     *
     * @param rootDirectory root directory to search for datasets
     * @param analyses      analyses to run on each dataset
     * @param stopOnError   if true, abort on the first error; if false, continue
     *                      and collect errors
     */
    public static void processAll(String rootDirectory, Analysis[] analyses,
                                   boolean stopOnError) {
        List<EchoDataset> datasets = discoverAll(rootDirectory);
        if (datasets.isEmpty()) {
            IJ.log("No datasets found under: " + rootDirectory);
            return;
        }

        int total = datasets.size();
        List<String> errors = new ArrayList<>();

        IJ.log("Batch processing " + total + " dataset(s) with "
                + analyses.length + " analysis step(s).");

        for (int i = 0; i < total; i++) {
            EchoDataset dataset = datasets.get(i);
            String name = dataset.getName();
            String dir = dataset.getDirectory();

            IJ.log("Processing dataset " + (i + 1) + "/" + total + ": " + name);
            IJ.showProgress(i, total);

            for (Analysis analysis : analyses) {
                try {
                    analysis.execute(dir);
                } catch (Exception e) {
                    String errorMsg = "ERROR in dataset '" + name + "': " + e.getMessage();
                    IJ.log(errorMsg);
                    errors.add(errorMsg);

                    if (stopOnError) {
                        IJ.log("Batch processing stopped on error (stopOnError=true).");
                        reportErrors(errors);
                        IJ.showProgress(1.0);
                        return;
                    }
                    // Continue to next analysis or dataset
                    break; // Skip remaining analyses for this dataset
                }
            }
        }

        IJ.showProgress(1.0);
        reportErrors(errors);

        IJ.log("Batch processing complete. " + total + " dataset(s) processed"
                + (errors.isEmpty() ? " successfully." : " with " + errors.size() + " error(s)."));
    }

    /**
     * Process all discovered datasets in parallel with the given analyses.
     *
     * <p>Each dataset is submitted as a task to a fixed-size thread pool.
     * Within each task, analyses are run sequentially. Errors are caught
     * per-dataset and collected for reporting at the end.
     *
     * @param rootDirectory root directory to search for datasets
     * @param analyses      analyses to run on each dataset
     * @param threads       number of parallel threads
     */
    public static void processAllParallel(String rootDirectory, Analysis[] analyses,
                                           int threads) {
        List<EchoDataset> datasets = discoverAll(rootDirectory);
        if (datasets.isEmpty()) {
            IJ.log("No datasets found under: " + rootDirectory);
            return;
        }

        int total = datasets.size();
        int poolSize = Math.max(1, Math.min(threads, total));
        List<String> errors = new ArrayList<>();

        IJ.log("Batch processing " + total + " dataset(s) in parallel ("
                + poolSize + " threads) with " + analyses.length + " analysis step(s).");

        ExecutorService executor = Executors.newFixedThreadPool(poolSize);
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < total; i++) {
            final int index = i;
            final EchoDataset dataset = datasets.get(i);

            futures.add(executor.submit(() -> {
                String name = dataset.getName();
                String dir = dataset.getDirectory();

                IJ.log("Processing dataset " + (index + 1) + "/" + total + ": " + name);

                for (Analysis analysis : analyses) {
                    try {
                        analysis.execute(dir);
                    } catch (Exception e) {
                        String errorMsg = "ERROR in dataset '" + name + "': " + e.getMessage();
                        IJ.log(errorMsg);
                        synchronized (errors) {
                            errors.add(errorMsg);
                        }
                        break; // Skip remaining analyses for this dataset
                    }
                }

                // Update progress (approximate, as tasks complete out of order)
                IJ.showProgress(index + 1, total);
            }));
        }

        // Wait for all tasks to complete
        executor.shutdown();
        try {
            if (!executor.awaitTermination(24, TimeUnit.HOURS)) {
                IJ.log("WARNING: Batch processing timed out after 24 hours.");
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            IJ.log("WARNING: Batch processing interrupted.");
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }

        // Check for any exceptions thrown by futures
        for (Future<?> future : futures) {
            try {
                future.get(); // Rethrows any uncaught exceptions
            } catch (Exception e) {
                String errorMsg = "Unexpected error: " + e.getMessage();
                if (!errors.contains(errorMsg)) {
                    errors.add(errorMsg);
                }
            }
        }

        IJ.showProgress(1.0);
        reportErrors(errors);

        IJ.log("Parallel batch processing complete. " + total + " dataset(s) processed"
                + (errors.isEmpty() ? " successfully." : " with " + errors.size() + " error(s)."));
    }

    /**
     * Log all collected errors as a summary at the end of batch processing.
     */
    private static void reportErrors(List<String> errors) {
        if (errors.isEmpty()) return;

        IJ.log("--- Batch Processing Errors ---");
        for (int i = 0; i < errors.size(); i++) {
            IJ.log("  " + (i + 1) + ". " + errors.get(i));
        }
        IJ.log("--- End Errors (" + errors.size() + " total) ---");
    }
}
