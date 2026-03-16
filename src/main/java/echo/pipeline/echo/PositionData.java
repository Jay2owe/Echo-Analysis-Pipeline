package echo.pipeline.echo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Data class holding parsed tile position information from an Echo Revolutions
 * XYZPositions.txt file.
 *
 * <p>Grid dimensions use 0-based row/column indices internally.
 * {@link #numRows} and {@link #numCols} represent the total count
 * (i.e. max index + 1).
 */
public class PositionData {

    private int numChannels;
    private int numRows;
    private int numCols;
    private int zMin;
    private int zMax;
    private int imageWidthPixels;
    private int imageHeightPixels;
    private double imageWidthMicrons;
    private double imageHeightMicrons;
    private final List<TilePosition> positions;

    /** Create an empty PositionData. */
    public PositionData() {
        positions = new ArrayList<>();
    }

    // ---- Getters ----

    public int getNumChannels()        { return numChannels; }
    public int getNumRows()            { return numRows; }
    public int getNumCols()            { return numCols; }
    public int getZMin()               { return zMin; }
    public int getZMax()               { return zMax; }
    public int getImageWidthPixels()   { return imageWidthPixels; }
    public int getImageHeightPixels()  { return imageHeightPixels; }
    public double getImageWidthMicrons()  { return imageWidthMicrons; }
    public double getImageHeightMicrons() { return imageHeightMicrons; }

    /** Total number of z-stack slices (zMax - zMin + 1), or 1 if no z-stack. */
    public int getZSliceCount() {
        int range = zMax - zMin;
        return range > 0 ? range + 1 : 1;
    }

    /** Whether this dataset is tiled (more than 1 row or 1 column). */
    public boolean isTiled() {
        return numRows > 1 || numCols > 1;
    }

    /** Whether this dataset has a z-stack (zMax > zMin). */
    public boolean hasZStack() {
        return zMax > zMin;
    }

    /** Total tile count per channel per z-slice (numRows * numCols). */
    public int getTileCount() {
        return numRows * numCols;
    }

    /**
     * Return an unmodifiable view of all tile positions.
     */
    public List<TilePosition> getPositions() {
        return Collections.unmodifiableList(positions);
    }

    /**
     * Get positions for a specific channel (by channel main-index value from XYZPositions).
     *
     * @param channelIndex the Ch value from the positions file
     * @return list of matching positions
     */
    public List<TilePosition> getPositionsForChannel(int channelIndex) {
        List<TilePosition> result = new ArrayList<>();
        for (TilePosition pos : positions) {
            if (pos.channel == channelIndex) {
                result.add(pos);
            }
        }
        return result;
    }

    /**
     * Get positions for a specific z-slice.
     *
     * @param zSlice the Zs value
     * @return list of matching positions
     */
    public List<TilePosition> getPositionsForZSlice(int zSlice) {
        List<TilePosition> result = new ArrayList<>();
        for (TilePosition pos : positions) {
            if (pos.zSlice == zSlice) {
                result.add(pos);
            }
        }
        return result;
    }

    /**
     * Get the set of distinct channel indices (Ch values) present in the data.
     *
     * @return sorted list of unique channel indices
     */
    public List<Integer> getDistinctChannelIndices() {
        List<Integer> channels = new ArrayList<>();
        for (TilePosition pos : positions) {
            if (!channels.contains(pos.channel)) {
                channels.add(pos.channel);
            }
        }
        Collections.sort(channels);
        return channels;
    }

    // ---- Setters (package-private, used by PositionParser) ----

    void setNumChannels(int numChannels)                { this.numChannels = numChannels; }
    void setNumRows(int numRows)                        { this.numRows = numRows; }
    void setNumCols(int numCols)                        { this.numCols = numCols; }
    void setZMin(int zMin)                              { this.zMin = zMin; }
    void setZMax(int zMax)                              { this.zMax = zMax; }
    void setImageWidthPixels(int imageWidthPixels)      { this.imageWidthPixels = imageWidthPixels; }
    void setImageHeightPixels(int imageHeightPixels)    { this.imageHeightPixels = imageHeightPixels; }
    void setImageWidthMicrons(double imageWidthMicrons) { this.imageWidthMicrons = imageWidthMicrons; }
    void setImageHeightMicrons(double imageHeightMicrons) { this.imageHeightMicrons = imageHeightMicrons; }

    void addPosition(TilePosition pos) {
        positions.add(pos);
    }

    // ---- toString ----

    @Override
    public String toString() {
        return "PositionData{" +
                "channels=" + numChannels +
                ", grid=" + numRows + "x" + numCols +
                ", z=" + zMin + ".." + zMax +
                ", tileSize=" + imageWidthPixels + "x" + imageHeightPixels + "px" +
                ", positions=" + positions.size() +
                '}';
    }

    // ---- Inner class ----

    /**
     * Represents a single tile position entry from XYZPositions.txt.
     * Fields correspond directly to columns in the file.
     */
    public static class TilePosition {

        /** Sequential position number (1-based from file). */
        public final int no;

        /** Stage X coordinate in microns. */
        public final double x;

        /** Stage Y coordinate in microns. */
        public final double y;

        /** Stage Z coordinate (focus) in microns. */
        public final double z;

        /** Row index (0-based). */
        public final int row;

        /** Column index (0-based). */
        public final int col;

        /** Channel index (matches MainIndex in ScanInfo.xml). */
        public final int channel;

        /** Z-slice index (0-based). */
        public final int zSlice;

        public TilePosition(int no, double x, double y, double z,
                            int row, int col, int channel, int zSlice) {
            this.no = no;
            this.x = x;
            this.y = y;
            this.z = z;
            this.row = row;
            this.col = col;
            this.channel = channel;
            this.zSlice = zSlice;
        }

        @Override
        public String toString() {
            return "Tile{no=" + no +
                    ", pos=(" + x + "," + y + "," + z + ")" +
                    ", grid=(" + row + "," + col + ")" +
                    ", ch=" + channel +
                    ", z=" + zSlice + "}";
        }
    }
}
