package echo.pipeline.echo;

/**
 * Data class holding metadata parsed from an Echo Revolutions ScanInfo.xml file.
 *
 * <p>All per-channel arrays are 0-indexed and have length {@link #channelCount}.
 * Color strings use the Echo format {@code #AARRGGBB} (alpha + RGB hex).
 */
public class ScanInfo {

    // ----- Channel information -----
    private int channelCount;
    private String[] channelNames;
    private String[] channelColors;
    private double[] exposureTimes;   // milliseconds
    private double[] gains;
    private double[] lampValues;      // not always present; 0.0 if missing
    private double[] gammaPercents;
    private int[] channelMainIndices; // the MainIndex value from ScanInfo (used for file naming)

    // ----- Objective / optics -----
    private String objectiveName;
    private double magnification;
    private double numericalAperture;

    // ----- Pixel calibration -----
    private double micronsPerPixelX;
    private double micronsPerPixelY;

    // ----- Image / mosaic dimensions -----
    private int imageWidth;   // Mosaic Width (pixels)
    private int imageHeight;  // Mosaic Height (pixels)

    // ----- Scan metadata -----
    private double percentComplete;
    private String sampleId;
    private String caseId;

    // ----- Z-stack metadata -----
    private boolean zStackEnabled;
    private double zStackSpacingMicrons;
    private double zStackRangeMicrons;
    private int zStackPlanes;

    // ---- Constructors ----

    /** Default constructor -- all fields at zero/null defaults. */
    public ScanInfo() {
        channelCount = 0;
        channelNames = new String[0];
        channelColors = new String[0];
        exposureTimes = new double[0];
        gains = new double[0];
        lampValues = new double[0];
        gammaPercents = new double[0];
        channelMainIndices = new int[0];
        objectiveName = "";
        sampleId = "";
        caseId = "";
    }

    // ---- Getters ----

    public int getChannelCount() { return channelCount; }

    /**
     * Get the name of the channel at the given 0-based index.
     *
     * @param index 0-based channel index
     * @return channel name, or "Channel N" if out of range
     */
    public String getChannelName(int index) {
        if (index >= 0 && index < channelNames.length) {
            return channelNames[index];
        }
        return "Channel " + (index + 1);
    }

    /**
     * Get the hex color string for the channel at the given 0-based index.
     * Returns standard {@code #RRGGBB} format (alpha stripped from Echo's
     * native {@code #AARRGGBB} format).
     *
     * @param index 0-based channel index
     * @return hex color string in #RRGGBB format, or "#FFFFFF" if out of range
     */
    public String getChannelColor(int index) {
        if (index >= 0 && index < channelColors.length) {
            return stripAlpha(channelColors[index]);
        }
        return "#FFFFFF";
    }

    /**
     * Get the raw color string as stored in ScanInfo.xml, including alpha.
     * Echo uses {@code #AARRGGBB} format (e.g. {@code #FF0000FF} for blue).
     *
     * @param index 0-based channel index
     * @return raw hex color string, or "#FFFFFFFF" if out of range
     */
    public String getChannelColorRaw(int index) {
        if (index >= 0 && index < channelColors.length) {
            return channelColors[index];
        }
        return "#FFFFFFFF";
    }

    /**
     * Strip alpha prefix from Echo's {@code #AARRGGBB} format to standard {@code #RRGGBB}.
     */
    private static String stripAlpha(String color) {
        if (color != null && color.length() == 9 && color.startsWith("#")) {
            return "#" + color.substring(3);
        }
        return color;
    }

    public double getExposureTime(int index) {
        return (index >= 0 && index < exposureTimes.length) ? exposureTimes[index] : 0.0;
    }

    public double getGain(int index) {
        return (index >= 0 && index < gains.length) ? gains[index] : 0.0;
    }

    public double getLampValue(int index) {
        return (index >= 0 && index < lampValues.length) ? lampValues[index] : 0.0;
    }

    public double getGammaPercent(int index) {
        return (index >= 0 && index < gammaPercents.length) ? gammaPercents[index] : 50.0;
    }

    public int getChannelMainIndex(int index) {
        return (index >= 0 && index < channelMainIndices.length) ? channelMainIndices[index] : 0;
    }

    public String[] getChannelNames()       { return channelNames; }
    public String[] getChannelColors()       { return channelColors; }
    public double[] getExposureTimes()       { return exposureTimes; }
    public double[] getGains()               { return gains; }
    public double[] getLampValues()           { return lampValues; }
    public double[] getGammaPercents()        { return gammaPercents; }
    public int[] getChannelMainIndices()      { return channelMainIndices; }

    public String getObjectiveName()         { return objectiveName; }
    public double getMagnification()         { return magnification; }
    public double getNumericalAperture()     { return numericalAperture; }

    public double getMicronsPerPixelX()      { return micronsPerPixelX; }
    public double getMicronsPerPixelY()      { return micronsPerPixelY; }

    public int getImageWidth()               { return imageWidth; }
    public int getImageHeight()              { return imageHeight; }

    public double getPercentComplete()       { return percentComplete; }
    public String getSampleId()              { return sampleId; }
    public String getCaseId()                { return caseId; }

    public boolean isZStackEnabled()         { return zStackEnabled; }
    public double getZStackSpacingMicrons()  { return zStackSpacingMicrons; }
    public double getZStackRangeMicrons()    { return zStackRangeMicrons; }
    public int getZStackPlanes()             { return zStackPlanes; }

    // ---- Setters (package-private, used by ScanInfoParser) ----

    void setChannelCount(int channelCount)                 { this.channelCount = channelCount; }
    void setChannelNames(String[] channelNames)            { this.channelNames = channelNames; }
    void setChannelColors(String[] channelColors)          { this.channelColors = channelColors; }
    void setExposureTimes(double[] exposureTimes)          { this.exposureTimes = exposureTimes; }
    void setGains(double[] gains)                          { this.gains = gains; }
    void setLampValues(double[] lampValues)                { this.lampValues = lampValues; }
    void setGammaPercents(double[] gammaPercents)          { this.gammaPercents = gammaPercents; }
    void setChannelMainIndices(int[] channelMainIndices)   { this.channelMainIndices = channelMainIndices; }

    void setObjectiveName(String objectiveName)            { this.objectiveName = objectiveName; }
    void setMagnification(double magnification)            { this.magnification = magnification; }
    void setNumericalAperture(double numericalAperture)    { this.numericalAperture = numericalAperture; }

    void setMicronsPerPixelX(double micronsPerPixelX)      { this.micronsPerPixelX = micronsPerPixelX; }
    void setMicronsPerPixelY(double micronsPerPixelY)      { this.micronsPerPixelY = micronsPerPixelY; }

    void setImageWidth(int imageWidth)                     { this.imageWidth = imageWidth; }
    void setImageHeight(int imageHeight)                   { this.imageHeight = imageHeight; }

    void setPercentComplete(double percentComplete)        { this.percentComplete = percentComplete; }
    void setSampleId(String sampleId)                      { this.sampleId = sampleId; }
    void setCaseId(String caseId)                          { this.caseId = caseId; }

    void setZStackEnabled(boolean zStackEnabled)           { this.zStackEnabled = zStackEnabled; }
    void setZStackSpacingMicrons(double spacing)           { this.zStackSpacingMicrons = spacing; }
    void setZStackRangeMicrons(double range)               { this.zStackRangeMicrons = range; }
    void setZStackPlanes(int planes)                       { this.zStackPlanes = planes; }

    // ---- toString ----

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("ScanInfo{");
        sb.append("channels=").append(channelCount);
        sb.append(", names=[");
        for (int i = 0; i < channelNames.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(channelNames[i]);
        }
        sb.append("]");
        sb.append(", objective=").append(objectiveName);
        sb.append(", mag=").append(magnification).append("x");
        sb.append(", NA=").append(numericalAperture);
        sb.append(", px=").append(micronsPerPixelX).append("x").append(micronsPerPixelY).append("um");
        sb.append(", size=").append(imageWidth).append("x").append(imageHeight);
        sb.append(", sample=").append(sampleId);
        if (zStackEnabled) {
            sb.append(", zStack=").append(zStackPlanes).append("planes");
        }
        sb.append("}");
        return sb.toString();
    }
}
