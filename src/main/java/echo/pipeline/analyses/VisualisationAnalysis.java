package echo.pipeline.analyses;

import echo.pipeline.echo.*;
import echo.pipeline.image.*;
import echo.pipeline.io.ImageExporter;
import echo.pipeline.io.TileLoader;
import echo.pipeline.report.ProvenanceTracker;
import ij.IJ;
import ij.ImagePlus;
import ij.ImageStack;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Main visualisation processing pipeline for Echo Revolutions datasets.
 *
 * <p>Handles all four dataset types (IMAGE, TILE, IMAGE_STACK, TILE_STACK)
 * with channel processing, background subtraction, contrast enhancement,
 * stitching, merging, and export.
 *
 * <p>Processing flow:
 * <ol>
 *   <li>Discover dataset and load configuration</li>
 *   <li>Create output directories</li>
 *   <li>For each channel: load tiles, Z-project (if stack), stitch (if tiled),
 *       apply LUT, background subtraction, contrast enhancement</li>
 *   <li>Create merge composites</li>
 *   <li>Export all images</li>
 *   <li>Record provenance</li>
 * </ol>
 */
public class VisualisationAnalysis implements Analysis {

    private final boolean verbose;
    private final boolean qcReport;

    /**
     * @param verbose  whether to print verbose log output
     * @param qcReport whether to generate a quality report
     */
    public VisualisationAnalysis(boolean verbose, boolean qcReport) {
        this.verbose = verbose;
        this.qcReport = qcReport;
    }

    @Override
    public boolean verbose() {
        return verbose;
    }

    @Override
    public boolean qualityReport() {
        return qcReport;
    }

    @Override
    public void execute(String directory) {
        IJ.log("=== Visualisation Pipeline ===");
        IJ.log("Directory: " + directory);
        long startTime = System.currentTimeMillis();

        // ---- Step 1: Discover dataset ----
        EchoDataset dataset = EchoDataset.discover(directory);
        if (dataset == null) {
            IJ.log("ERROR: Could not discover dataset in: " + directory);
            return;
        }
        IJ.log("Dataset: " + dataset.getName() + " [" + dataset.getType() + "]");
        if (verbose) {
            IJ.log("  " + dataset);
        }

        ScanInfo scanInfo = dataset.getScanInfo();
        PositionData posData = dataset.getPositionData();
        DatasetType type = dataset.getType();

        // ---- Step 2: Load configuration ----
        EchoConfig config = EchoConfigIO.load(directory);
        if (config == null) {
            IJ.log("ERROR: No configuration found. Run Create Configuration first.");
            return;
        }
        int nChannels = config.getChannelCount();
        IJ.log("Configuration loaded: " + nChannels + " channel(s)");

        // ---- Step 3: Create output directories ----
        String outputDir = directory + File.separator + "Images";
        ImageExporter.createOutputDirectories(directory, type.name());

        // ---- Step 4: Initialize provenance ----
        ProvenanceTracker provenance = new ProvenanceTracker();
        provenance.recordMicroscopeInfo(scanInfo);
        provenance.recordConfig(config);

        // ---- Step 5: Compute adaptive parallelism ----
        int tileWidth = scanInfo.getImageWidth() > 0 ? scanInfo.getImageWidth() : 2048;
        int tileHeight = scanInfo.getImageHeight() > 0 ? scanInfo.getImageHeight() : 2048;
        long memPerImage = AdaptiveParallelism.estimateImageMemory(
                tileWidth, tileHeight, 16, 1);
        int threads = AdaptiveParallelism.computeSafeThreads(memPerImage);
        if (verbose) {
            AdaptiveParallelism.logMemoryStatus("Pipeline start");
            IJ.log("  Using " + threads + " parallel thread(s)");
        }

        // ---- Step 6: Process based on dataset type ----
        switch (type) {
            case TILE:
            case TILE_STACK:
                processTiled(directory, outputDir, dataset, config, provenance, threads);
                break;
            case IMAGE:
            case IMAGE_STACK:
                processImages(directory, outputDir, dataset, config, provenance, threads);
                break;
        }

        // ---- Step 7: Save provenance ----
        try {
            provenance.saveToFile(directory + File.separator + ".echo");
            IJ.log("Provenance saved");
        } catch (IOException e) {
            IJ.log("WARNING: Failed to save provenance: " + e.getMessage());
        }

        long elapsed = (System.currentTimeMillis() - startTime) / 1000;
        IJ.log("=== Visualisation Complete (" + elapsed + "s) ===");
    }

    // =========================================================================
    //  TILED / TILE_STACK processing
    // =========================================================================

    /**
     * Process a tiled (mosaic) dataset, with or without z-stacks.
     */
    private void processTiled(String directory, String outputDir,
                              EchoDataset dataset, EchoConfig config,
                              ProvenanceTracker provenance, int threads) {
        ScanInfo scanInfo = dataset.getScanInfo();
        PositionData posData = dataset.getPositionData();
        DatasetType type = dataset.getType();
        int nChannels = config.getChannelCount();

        // Grid dimensions
        int gridRows = posData != null ? posData.getNumRows() : 1;
        int gridCols = posData != null ? posData.getNumCols() : 1;
        int numTiles = gridRows * gridCols;
        int zSliceCount = (type == DatasetType.TILE_STACK && posData != null)
                ? posData.getZSliceCount() : 1;
        int overlapPercent = config.tileOverlapPercent;

        IJ.log("Tiled dataset: " + gridRows + "x" + gridCols
                + " grid, " + zSliceCount + " z-slice(s), "
                + nChannels + " channel(s)");

        // Process each channel
        ImagePlus[] processedChannels = new ImagePlus[nChannels];
        ImagePlus backgroundImage = null;

        // Determine background channel index
        int bgChannelIdx = findBackgroundChannelIndex(config);

        // Total work units for progress
        int totalWork = nChannels + 1; // channels + merging
        int workDone = 0;

        for (int ch = 0; ch < nChannels; ch++) {
            IJ.showProgress(workDone, totalWork);
            IJ.log("Processing channel " + (ch + 1) + "/" + nChannels
                    + ": " + config.channelNames[ch]);

            ImagePlus stitched;

            if (type == DatasetType.TILE_STACK) {
                // Load all z-slices for each tile, build stack per tile,
                // Z-project each tile, then stitch the projected tiles
                stitched = processZStackTiles(directory, ch, numTiles,
                        zSliceCount, gridCols, gridRows, overlapPercent, threads);
            } else {
                // Single z-plane: load tiles and stitch directly
                String[] tileFiles = TileLoader.findTileFiles(
                        directory, ch, 0, numTiles);
                ImagePlus[] tiles = TileLoader.loadTilesParallel(
                        directory, tileFiles, threads);

                // Check for null tiles
                if (hasNullTiles(tiles)) {
                    IJ.log("WARNING: Some tiles failed to load for channel "
                            + config.channelNames[ch]);
                }

                String pattern = buildTilePattern(ch, 0, numTiles, 1);
                stitched = TileStitcher.stitchViaPlugin(
                        directory, pattern, gridCols, gridRows, overlapPercent);
                closeTiles(tiles);
            }

            if (stitched == null) {
                IJ.log("ERROR: Stitching failed for channel " + config.channelNames[ch]);
                processedChannels[ch] = null;
                workDone++;
                continue;
            }

            // Apply LUT
            ChannelMerger.applyLUT(stitched, config.channelColors[ch]);

            // Store background channel image for later subtraction
            if (ch == bgChannelIdx) {
                backgroundImage = stitched.duplicate();
            }

            processedChannels[ch] = stitched;
            workDone++;

            provenance.recordStep("Stitch Channel",
                    stepParams("channel", config.channelNames[ch],
                            "grid", gridRows + "x" + gridCols,
                            "overlap", overlapPercent + "%"));
        }

        // Background subtraction
        if (backgroundImage != null && config.subtractedChannels != null) {
            applyBackgroundSubtraction(processedChannels, config, backgroundImage, provenance);
        }

        // Contrast enhancement
        applyContrast(processedChannels, config, provenance);

        // Export individual channels
        for (int ch = 0; ch < nChannels; ch++) {
            if (processedChannels[ch] != null) {
                ImageExporter.exportChannel(processedChannels[ch], outputDir,
                        ch + 1, config.channelNames[ch],
                        config.saveTiffs, config.savePngs, config.convert8bit);
            }
        }

        // Create and export merges
        createAndExportMerges(processedChannels, config, outputDir, provenance);

        IJ.showProgress(totalWork, totalWork);

        // Clean up
        if (backgroundImage != null) backgroundImage.close();
        closeImages(processedChannels);
    }

    /**
     * For TILE_STACK: load all z-slices for each tile, build a stack per tile,
     * Z-project each tile to a single plane, then stitch the projected tiles.
     */
    private ImagePlus processZStackTiles(String directory, int channel,
                                          int numTiles, int zSliceCount,
                                          int gridCols, int gridRows,
                                          int overlapPercent, int threads) {
        // For each tile: load all z-slices, build stack, max-project
        ImagePlus[] projectedTiles = new ImagePlus[numTiles];

        for (int t = 0; t < numTiles; t++) {
            ImagePlus[] zSlices = new ImagePlus[zSliceCount];
            for (int z = 0; z < zSliceCount; z++) {
                String[] files = TileLoader.findTileFiles(
                        directory, channel, z, numTiles, zSliceCount);
                if (t < files.length) {
                    zSlices[z] = TileLoader.loadSingleTile(directory, files[t]);
                }
            }

            // Remove any null slices
            List<ImagePlus> validSlices = new ArrayList<>();
            for (ImagePlus slice : zSlices) {
                if (slice != null) validSlices.add(slice);
            }

            if (validSlices.isEmpty()) {
                IJ.log("WARNING: No valid z-slices for tile " + t
                        + " channel " + channel);
                projectedTiles[t] = null;
                continue;
            }

            // Z-project
            ImagePlus projected = ZProjection.maxProject(
                    validSlices.toArray(new ImagePlus[0]));
            projectedTiles[t] = projected;

            // Close z-slices
            for (ImagePlus slice : validSlices) {
                slice.close();
            }

            if (verbose && t % 10 == 0) {
                IJ.log("  Projected tile " + (t + 1) + "/" + numTiles);
            }
        }

        // Save projected tiles to a temp directory for stitching
        String tempDir = directory + File.separator + ".echo" + File.separator + "temp_ch" + channel;
        new File(tempDir).mkdirs();

        String tilePattern = "proj_{iii}.tif";
        for (int t = 0; t < numTiles; t++) {
            if (projectedTiles[t] != null) {
                String filename = String.format("proj_%03d.tif", t);
                IJ.saveAs(projectedTiles[t], "Tiff",
                        tempDir + File.separator + filename);
            }
        }

        // Stitch the projected tiles
        ImagePlus stitched = TileStitcher.stitchViaPlugin(
                tempDir, tilePattern, gridCols, gridRows, overlapPercent);

        // Clean up projected tiles and temp files
        for (ImagePlus tile : projectedTiles) {
            if (tile != null) tile.close();
        }
        deleteDirectory(new File(tempDir));

        return stitched;
    }

    // =========================================================================
    //  IMAGE / IMAGE_STACK processing
    // =========================================================================

    /**
     * Process a single-field or single-field z-stack dataset with multiple
     * positions (regions).
     */
    private void processImages(String directory, String outputDir,
                               EchoDataset dataset, EchoConfig config,
                               ProvenanceTracker provenance, int threads) {
        ScanInfo scanInfo = dataset.getScanInfo();
        PositionData posData = dataset.getPositionData();
        DatasetType type = dataset.getType();
        int nChannels = config.getChannelCount();

        // Determine number of positions (regions)
        int numPositions = 1;
        int numTilesPerPosition = 1;
        int zSliceCount = 1;

        if (posData != null) {
            // For IMAGE types, each "position" in the positions file represents
            // a distinct region. Tiles per position = rows * cols (typically 1x1).
            numTilesPerPosition = posData.getTileCount();
            zSliceCount = posData.getZSliceCount();

            // Calculate number of distinct imaging positions
            // For IMAGE type: total tiles / (channels * z-slices)
            int totalTiles = posData.getPositions().size();
            int tilesPerChannel = totalTiles / Math.max(1, posData.getNumChannels());
            numPositions = tilesPerChannel / Math.max(1, zSliceCount);
            if (numPositions < 1) numPositions = 1;
        }

        if (type == DatasetType.IMAGE_STACK) {
            zSliceCount = posData != null ? posData.getZSliceCount() :
                    (scanInfo.isZStackEnabled() ? scanInfo.getZStackPlanes() : 1);
        }

        IJ.log("Image dataset: " + numPositions + " position(s), "
                + zSliceCount + " z-slice(s), " + nChannels + " channel(s)");

        int totalWork = numPositions * (nChannels + 1);
        int workDone = 0;

        for (int pos = 0; pos < numPositions; pos++) {
            // Create region subdirectory
            String regionName = pos + "_Region" + pos;
            String regionDir = outputDir + File.separator + regionName;
            new File(regionDir).mkdirs();

            IJ.log("Processing position " + (pos + 1) + "/" + numPositions
                    + ": " + regionName);

            ImagePlus[] processedChannels = new ImagePlus[nChannels];
            ImagePlus backgroundImage = null;
            int bgChannelIdx = findBackgroundChannelIndex(config);

            for (int ch = 0; ch < nChannels; ch++) {
                IJ.showProgress(workDone, totalWork);

                if (verbose) {
                    IJ.log("  Channel " + (ch + 1) + ": " + config.channelNames[ch]);
                }

                ImagePlus channelImage;

                if (type == DatasetType.IMAGE_STACK) {
                    // Load all z-slices for this position/channel, build stack, project
                    ImagePlus[] zSlices = new ImagePlus[zSliceCount];
                    for (int z = 0; z < zSliceCount; z++) {
                        String[] files = TileLoader.findTileFiles(
                                directory, ch, z, numTilesPerPosition, zSliceCount);
                        int tileIdx = pos;
                        if (tileIdx < files.length) {
                            zSlices[z] = TileLoader.loadSingleTile(directory, files[tileIdx]);
                        }
                    }

                    // Filter nulls
                    List<ImagePlus> validSlices = new ArrayList<>();
                    for (ImagePlus s : zSlices) {
                        if (s != null) validSlices.add(s);
                    }

                    if (validSlices.isEmpty()) {
                        IJ.log("WARNING: No valid z-slices for position " + pos
                                + " channel " + config.channelNames[ch]);
                        processedChannels[ch] = null;
                        workDone++;
                        continue;
                    }

                    channelImage = ZProjection.maxProject(
                            validSlices.toArray(new ImagePlus[0]));

                    for (ImagePlus s : validSlices) s.close();
                } else {
                    // IMAGE: load single tile for this position/channel
                    String[] files = TileLoader.findTileFiles(
                            directory, ch, 0, numTilesPerPosition);
                    int tileIdx = pos;
                    if (tileIdx < files.length) {
                        channelImage = TileLoader.loadSingleTile(directory, files[tileIdx]);
                    } else {
                        IJ.log("WARNING: No tile file for position " + pos
                                + " channel " + config.channelNames[ch]);
                        processedChannels[ch] = null;
                        workDone++;
                        continue;
                    }
                }

                if (channelImage == null) {
                    processedChannels[ch] = null;
                    workDone++;
                    continue;
                }

                // Flip vertically (standard for Echo microscope images)
                channelImage.getProcessor().flipVertical();

                // Apply LUT
                ChannelMerger.applyLUT(channelImage, config.channelColors[ch]);

                // Store background channel
                if (ch == bgChannelIdx) {
                    backgroundImage = channelImage.duplicate();
                }

                processedChannels[ch] = channelImage;
                workDone++;
            }

            // Background subtraction
            if (backgroundImage != null && config.subtractedChannels != null) {
                applyBackgroundSubtraction(processedChannels, config, backgroundImage, provenance);
            }

            // Contrast enhancement
            applyContrast(processedChannels, config, provenance);

            // Export individual channels
            for (int ch = 0; ch < nChannels; ch++) {
                if (processedChannels[ch] != null) {
                    ImageExporter.exportChannel(processedChannels[ch], regionDir,
                            ch + 1, config.channelNames[ch],
                            config.saveTiffs, config.savePngs, config.convert8bit);
                }
            }

            // Create and export merges
            createAndExportMerges(processedChannels, config, regionDir, provenance);

            workDone++; // merge step

            // Write Dimensions.txt
            writeDimensionsFile(regionDir, processedChannels, scanInfo);

            // Clean up
            if (backgroundImage != null) {
                backgroundImage.close();
                backgroundImage = null;
            }
            closeImages(processedChannels);

            provenance.recordStep("Process Region",
                    stepParams("position", String.valueOf(pos),
                            "region", regionName));
        }

        IJ.showProgress(totalWork, totalWork);
    }

    // =========================================================================
    //  Shared processing helpers
    // =========================================================================

    /**
     * Apply background subtraction to channels that are configured for it.
     */
    private void applyBackgroundSubtraction(ImagePlus[] channels, EchoConfig config,
                                             ImagePlus backgroundImage,
                                             ProvenanceTracker provenance) {
        if (config.backgroundChannel == null || "None".equals(config.backgroundChannel)) {
            return;
        }
        if (config.subtractedChannels == null || config.subtractedChannels.length == 0) {
            return;
        }

        Set<String> subtractSet = new HashSet<>(Arrays.asList(config.subtractedChannels));

        for (int ch = 0; ch < channels.length; ch++) {
            if (channels[ch] == null) continue;
            if (!subtractSet.contains(config.channelNames[ch])) continue;

            if (verbose) {
                IJ.log("  Background subtraction: " + config.channelNames[ch]
                        + " - " + config.backgroundChannel);
            }

            try {
                ImagePlus corrected = BackgroundCorrector.subtractChannel(
                        channels[ch], backgroundImage);
                channels[ch].close();
                channels[ch] = corrected;
            } catch (IllegalArgumentException e) {
                IJ.log("WARNING: Background subtraction failed for "
                        + config.channelNames[ch] + ": " + e.getMessage());
            }
        }

        provenance.recordStep("Background Subtraction",
                stepParams("backgroundChannel", config.backgroundChannel,
                        "subtractedChannels", String.join(",", config.subtractedChannels)));
    }

    /**
     * Apply contrast enhancement to all channels based on their processing method.
     */
    private void applyContrast(ImagePlus[] channels, EchoConfig config,
                                ProvenanceTracker provenance) {
        for (int ch = 0; ch < channels.length; ch++) {
            if (channels[ch] == null) continue;

            int method = (ch < config.processingMethods.length)
                    ? config.processingMethods[ch] : 0;

            switch (method) {
                case 0: // None
                    break;
                case 1: // Manual
                    ContrastProcessor.enhanceManual(channels[ch]);
                    provenance.recordStep("Contrast",
                            stepParams("channel", config.channelNames[ch],
                                    "method", "Manual"));
                    break;
                case 2: // Automatic
                    double saturation = (ch < config.automaticContrast.length)
                            ? config.automaticContrast[ch] : 0.35;
                    ContrastProcessor.enhanceAutomatic(channels[ch], saturation);
                    provenance.recordStep("Contrast",
                            stepParams("channel", config.channelNames[ch],
                                    "method", "Automatic",
                                    "saturation", String.valueOf(saturation)));
                    break;
                case 3: // Custom Min-Max
                    String minMaxStr = (ch < config.customMinMax.length)
                            ? config.customMinMax[ch] : "0";
                    if (!"0".equals(minMaxStr) && minMaxStr.contains("-")) {
                        try {
                            String[] parts = minMaxStr.split("-");
                            double min = Double.parseDouble(parts[0].trim());
                            double max = Double.parseDouble(parts[1].trim());
                            ContrastProcessor.setMinMax(channels[ch], min, max);
                            provenance.recordStep("Contrast",
                                    stepParams("channel", config.channelNames[ch],
                                            "method", "CustomMinMax",
                                            "range", minMaxStr));
                        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
                            IJ.log("WARNING: Invalid min-max range for "
                                    + config.channelNames[ch] + ": " + minMaxStr);
                        }
                    }
                    break;
            }
        }
    }

    /**
     * Create full and custom merge composites and export them.
     */
    private void createAndExportMerges(ImagePlus[] channels, EchoConfig config,
                                        String outputDir, ProvenanceTracker provenance) {
        // Filter out null channels for merging
        List<ImagePlus> validChannels = new ArrayList<>();
        List<String> validColors = new ArrayList<>();
        List<Integer> validIndices = new ArrayList<>();

        for (int i = 0; i < channels.length; i++) {
            if (channels[i] != null && i < config.channelColors.length) {
                validChannels.add(channels[i]);
                validColors.add(config.channelColors[i]);
                validIndices.add(i + 1); // 1-based
            }
        }

        if (validChannels.isEmpty()) {
            IJ.log("WARNING: No valid channels for merging");
            return;
        }

        ImagePlus[] mergeChannels = validChannels.toArray(new ImagePlus[0]);
        String[] mergeColors = validColors.toArray(new String[0]);

        // Full merge
        if (config.createMerge) {
            try {
                ImagePlus fullMerge = ChannelMerger.mergeAll(mergeChannels, mergeColors);
                if (fullMerge != null) {
                    ImageExporter.exportMerge(fullMerge, outputDir, "Merge",
                            config.saveTiffs, config.savePngs, config.convert8bit);
                    fullMerge.close();
                    IJ.log("  Full merge exported");

                    provenance.recordStep("Full Merge",
                            stepParams("channels", String.valueOf(mergeChannels.length)));
                } else {
                    IJ.log("WARNING: Full merge returned null");
                }
            } catch (Exception e) {
                IJ.log("WARNING: Full merge failed: " + e.getMessage());
            }
        }

        // Custom merges from spec
        if (config.mergeChannels != null && !config.mergeChannels.trim().isEmpty()) {
            try {
                List<int[]> mergeSpecs = ChannelMerger.parseMergeSpecs(config.mergeChannels);
                for (int[] spec : mergeSpecs) {
                    try {
                        // Build spec name string (e.g., "2-4")
                        StringBuilder specName = new StringBuilder();
                        for (int i = 0; i < spec.length; i++) {
                            if (i > 0) specName.append("-");
                            specName.append(spec[i]);
                        }

                        ImagePlus customMerge = ChannelMerger.mergeSubset(
                                channels, config.channelColors, spec);
                        if (customMerge != null) {
                            String mergeName = "Merge_" + specName;
                            ImageExporter.exportMerge(customMerge, outputDir, mergeName,
                                    config.saveTiffs, config.savePngs, config.convert8bit);
                            customMerge.close();
                            IJ.log("  Custom merge exported: " + mergeName);

                            provenance.recordStep("Custom Merge",
                                    stepParams("spec", specName.toString()));
                        }
                    } catch (Exception e) {
                        IJ.log("WARNING: Custom merge failed for spec: "
                                + Arrays.toString(spec) + " - " + e.getMessage());
                    }
                }
            } catch (Exception e) {
                IJ.log("WARNING: Failed to parse merge specs '"
                        + config.mergeChannels + "': " + e.getMessage());
            }
        }
    }

    /**
     * Write a Dimensions.txt file recording image dimensions in pixels and microns.
     */
    private void writeDimensionsFile(String regionDir, ImagePlus[] channels,
                                      ScanInfo scanInfo) {
        // Find first non-null channel to get dimensions
        ImagePlus ref = null;
        for (ImagePlus ch : channels) {
            if (ch != null) {
                ref = ch;
                break;
            }
        }
        if (ref == null) return;

        int widthPx = ref.getWidth();
        int heightPx = ref.getHeight();
        double widthUm = widthPx * scanInfo.getMicronsPerPixelX();
        double heightUm = heightPx * scanInfo.getMicronsPerPixelY();

        File dimFile = new File(regionDir, "Dimensions.txt");
        try (PrintWriter pw = new PrintWriter(
                new BufferedWriter(new OutputStreamWriter(
                        new FileOutputStream(dimFile), StandardCharsets.UTF_8)))) {
            pw.println("Width (pixels): " + widthPx);
            pw.println("Height (pixels): " + heightPx);
            pw.printf("Width (microns): %.2f%n", widthUm);
            pw.printf("Height (microns): %.2f%n", heightUm);
            pw.printf("Scale: %.4f um/pixel%n", scanInfo.getMicronsPerPixelX());
        } catch (IOException e) {
            IJ.log("WARNING: Failed to write Dimensions.txt: " + e.getMessage());
        }
    }

    // =========================================================================
    //  Utility methods
    // =========================================================================

    /**
     * Find the 0-based index of the background channel by name.
     * Returns -1 if background is "None" or not found.
     */
    private static int findBackgroundChannelIndex(EchoConfig config) {
        if (config.backgroundChannel == null
                || "None".equals(config.backgroundChannel)) {
            return -1;
        }
        for (int i = 0; i < config.channelNames.length; i++) {
            if (config.backgroundChannel.equals(config.channelNames[i])) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Build the tile filename pattern for the stitcher.
     * Pattern uses {iii} placeholders for the tile index.
     */
    private static String buildTilePattern(int channel, int zSlice,
                                            int numTiles, int zSliceCount) {
        // Compute the offset for this channel/z-slice
        int offset = (channel * zSliceCount * numTiles) + (zSlice * numTiles) + 1;
        // The stitcher uses 0-based indexing with the pattern, but our tiles
        // are 1-based. We construct the pattern to produce correct filenames.
        return String.format("Tile%06d.tif", offset)
                .replace(String.format("%06d", offset), "{iiiiii}");
    }

    /**
     * Check if any tiles in the array are null.
     */
    private static boolean hasNullTiles(ImagePlus[] tiles) {
        for (ImagePlus t : tiles) {
            if (t == null) return true;
        }
        return false;
    }

    /**
     * Close an array of ImagePlus objects.
     */
    private static void closeImages(ImagePlus[] images) {
        if (images == null) return;
        for (ImagePlus imp : images) {
            if (imp != null) {
                try {
                    imp.close();
                } catch (Exception ignored) {
                    // best effort
                }
            }
        }
    }

    /**
     * Close an array of tiles that were loaded for stitching.
     */
    private static void closeTiles(ImagePlus[] tiles) {
        closeImages(tiles);
    }

    /**
     * Recursively delete a directory and its contents.
     */
    private static void deleteDirectory(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) {
                    deleteDirectory(f);
                } else {
                    f.delete();
                }
            }
        }
        dir.delete();
    }

    /**
     * Convenience method to create a parameter map from key-value pairs.
     */
    private static Map<String, String> stepParams(String... keyValues) {
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            params.put(keyValues[i], keyValues[i + 1]);
        }
        return params;
    }
}
