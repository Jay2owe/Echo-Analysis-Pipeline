package echo.pipeline;

import echo.pipeline.analyses.*;
import echo.pipeline.cli.CLIArgumentParser;
import echo.pipeline.cli.CLIConfig;
import echo.pipeline.echo.EchoConfig;
import echo.pipeline.echo.EchoConfigIO;
import echo.pipeline.report.QualityReport;
import echo.pipeline.ui.PipelineDialog;
import ij.IJ;
import ij.Macro;
import ij.io.DirectoryChooser;
import ij.plugin.PlugIn;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Main entry point for the Echo Analysis Pipeline plugin.
 * Registered in Fiji via plugins.config as:
 *   Plugins > Echo Analysis Pipeline
 */
public class EchoPipeline implements PlugIn {

    private static final String[] ANALYSIS_NAMES = {
        "Configure Channels",
        "Visualisation",
        "Draw ROIs",
        "Measure Intensities",
        "Particle Analysis"
    };

    private static final String[] ANALYSIS_DESCRIPTIONS = {
        "Set up channel names, colors, processing methods, and export options",
        "Process, stitch, and export multi-channel images with background subtraction and contrast enhancement",
        "Interactively draw and save ROIs on processed images",
        "Measure fluorescence intensities within saved ROIs (IntDen, CTCF, %Area)",
        "Detect and quantify particles/objects with size filtering and colocalization"
    };

    @Override
    public void run(String arg) {
        // Check for CLI / batch mode
        String macroOptions = Macro.getOptions();
        if (macroOptions != null && !macroOptions.trim().isEmpty()) {
            runCLI(macroOptions);
            return;
        }

        runGUI();
    }

    private void runGUI() {
        // Select directory
        DirectoryChooser dc = new DirectoryChooser("Select Echo Dataset Directory");
        String directory = dc.getDirectory();
        if (directory == null) return;

        boolean continueRunning = true;
        while (continueRunning) {
            // Show analysis selection dialog
            PipelineDialog dialog = new PipelineDialog("Echo Analysis Pipeline");
            dialog.addHeader("Select Analyses");
            dialog.addHelpText("Toggle the analyses you want to run on: " + directory);

            for (int i = 0; i < ANALYSIS_NAMES.length; i++) {
                dialog.addToggle(ANALYSIS_NAMES[i], i == 1); // Visualisation on by default
                dialog.addHelpText(ANALYSIS_DESCRIPTIONS[i]);
            }

            dialog.addHeader("Options");
            dialog.addToggle("Verbose logging", false);
            dialog.addToggle("Quality report", false);

            dialog.showDialog();
            if (dialog.wasCanceled()) return;

            // Collect selections
            boolean[] runAnalysis = new boolean[ANALYSIS_NAMES.length];
            for (int i = 0; i < ANALYSIS_NAMES.length; i++) {
                runAnalysis[i] = dialog.getNextBoolean();
            }
            boolean verbose = dialog.getNextBoolean();
            boolean qcReport = dialog.getNextBoolean();

            // Check for config — auto-detect if missing and a dependent analysis is selected
            File configFile = new File(directory, ".echo" + File.separator + "config.json");
            boolean needsConfig = !configFile.exists() && (runAnalysis[1] || runAnalysis[2] || runAnalysis[3] || runAnalysis[4]);

            if (needsConfig || runAnalysis[0]) {
                IJ.log("=== Configure Channels ===");
                Analysis configAnalysis = createAnalysis(0, verbose, qcReport);
                configAnalysis.execute(directory);
            }

            // Run selected analyses in order
            for (int i = 1; i < ANALYSIS_NAMES.length; i++) {
                if (runAnalysis[i]) {
                    IJ.log("=== " + ANALYSIS_NAMES[i] + " ===");
                    Analysis analysis = createAnalysis(i, verbose, qcReport);
                    analysis.execute(directory);
                }
            }

            // Generate QC report if requested
            if (qcReport) {
                QualityReport.getInstance().writeReport(directory);
            }

            IJ.log("Echo Analysis Pipeline complete.");

            // Ask if the user wants to run more analyses
            continueRunning = IJ.showMessageWithCancel("Echo Pipeline",
                "Analysis complete. Run more analyses on this directory?");
        }
    }

    private void runCLI(String macroOptions) {
        CLIConfig config = CLIArgumentParser.parse(macroOptions);
        if (config.directory == null || config.directory.isEmpty()) {
            IJ.error("Echo Pipeline CLI: dir=[path] is required");
            return;
        }

        IJ.log("Echo Pipeline CLI mode: " + config.directory);

        for (int idx : config.analysisIndices) {
            if (idx >= 0 && idx < ANALYSIS_NAMES.length) {
                IJ.log("=== " + ANALYSIS_NAMES[idx] + " ===");
                Analysis analysis = createAnalysis(idx, config.verbose, config.qualityReport);
                analysis.execute(config.directory);
            }
        }

        if (config.qualityReport) {
            QualityReport.getInstance().writeReport(config.directory);
        }

        IJ.log("Echo Pipeline CLI complete.");
    }

    private Analysis createAnalysis(int index, boolean verbose, boolean qcReport) {
        switch (index) {
            case 0: return new CreateConfigAnalysis(verbose, qcReport);
            case 1: return new VisualisationAnalysis(verbose, qcReport);
            case 2: return new DrawROIsAnalysis(verbose, qcReport);
            case 3: return new MeasureAnalysis(verbose, qcReport);
            case 4: return new ParticleAnalysis(verbose, qcReport);
            default: throw new IllegalArgumentException("Unknown analysis index: " + index);
        }
    }
}
