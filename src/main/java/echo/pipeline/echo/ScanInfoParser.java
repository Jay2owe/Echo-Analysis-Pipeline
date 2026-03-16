package echo.pipeline.echo;

import ij.IJ;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Parses Echo Revolutions ScanInfo.xml files using DOM + XPath.
 *
 * <p>The XML structure uses {@code <Group Name="...">} elements each
 * containing a {@code <Settings>} block of {@code <Setting Parameter="...">value</Setting>}
 * entries. Channel-specific parameters use a naming convention like
 * {@code Channel_1_ExposureMsec}, {@code Channel_2_Gain}, etc.
 *
 * <p>Usage:
 * <pre>
 *   ScanInfo info = ScanInfoParser.parse("/path/to/ScanInfo.xml");
 * </pre>
 */
public class ScanInfoParser {

    /** Standard filename for the scan metadata. */
    public static final String FILENAME = "ScanInfo.xml";

    private ScanInfoParser() {} // utility class

    /**
     * Parse a ScanInfo.xml file and return a populated {@link ScanInfo}.
     *
     * @param filePath absolute path to ScanInfo.xml
     * @return parsed ScanInfo, or {@code null} if the file cannot be read
     */
    public static ScanInfo parse(String filePath) {
        File file = new File(filePath);
        if (!file.exists() || !file.isFile()) {
            IJ.log("WARNING: ScanInfo.xml not found: " + filePath);
            return null;
        }

        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            // Disable external entities for security
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(file);
            doc.getDocumentElement().normalize();

            XPath xpath = XPathFactory.newInstance().newXPath();

            ScanInfo info = new ScanInfo();

            parseInfoGroup(doc, xpath, info);
            parseCalibrationGroup(doc, xpath, info);
            parseScanGroup(doc, xpath, info);
            parseChannelsGroup(doc, xpath, info);
            parseExperimentGroup(doc, xpath, info);

            return info;

        } catch (Exception e) {
            IJ.log("ERROR: Failed to parse ScanInfo.xml: " + e.getMessage());
            return null;
        }
    }

    /**
     * Parse a ScanInfo.xml file located in the given directory.
     *
     * @param directory directory containing ScanInfo.xml
     * @return parsed ScanInfo, or {@code null} if not found or unreadable
     */
    public static ScanInfo parseFromDirectory(String directory) {
        String path = directory.endsWith(File.separator)
                ? directory + FILENAME
                : directory + File.separator + FILENAME;
        return parse(path);
    }

    // ---- Group parsers ----

    /**
     * Parse the "Info" group: Sample ID, Case ID, Percent Complete.
     */
    private static void parseInfoGroup(Document doc, XPath xpath, ScanInfo info) {
        info.setSampleId(getSetting(doc, xpath, "Info", "Sample ID", ""));
        info.setCaseId(getSetting(doc, xpath, "Info", "Case ID", ""));
        info.setPercentComplete(getSettingDouble(doc, xpath, "Info", "Percent Complete", 0.0));
    }

    /**
     * Parse the "Calibration" group: objective, magnification, NA, pixel size.
     */
    private static void parseCalibrationGroup(Document doc, XPath xpath, ScanInfo info) {
        info.setObjectiveName(getSetting(doc, xpath, "Calibration", "ObjectiveName", ""));
        info.setMagnification(getSettingDouble(doc, xpath, "Calibration", "ObjectiveMag", 1.0));
        info.setNumericalAperture(getSettingDouble(doc, xpath, "Calibration", "LensNA", 0.0));
        info.setMicronsPerPixelX(getSettingDouble(doc, xpath, "Calibration", "MicronsPerPixelX", 1.0));
        info.setMicronsPerPixelY(getSettingDouble(doc, xpath, "Calibration", "MicronsPerPixelY", 1.0));
    }

    /**
     * Parse the "Scan" group: mosaic dimensions.
     */
    private static void parseScanGroup(Document doc, XPath xpath, ScanInfo info) {
        info.setImageWidth(getSettingInt(doc, xpath, "Scan", "Mosaic Width (pixels)", 0));
        info.setImageHeight(getSettingInt(doc, xpath, "Scan", "Mosaic Height (pixels)", 0));
    }

    /**
     * Parse the "Channels" group: per-channel names, colors, exposure, gain, gamma,
     * lamp value, and main index.
     *
     * <p>Channel count is determined by scanning for {@code Channel_N_Name} parameters
     * starting from N=1 until no more are found.
     */
    private static void parseChannelsGroup(Document doc, XPath xpath, ScanInfo info) {
        // Determine channel count by probing Channel_N_Name
        int count = 0;
        for (int i = 1; i <= 20; i++) { // reasonable upper bound
            String name = getSetting(doc, xpath, "Channels", "Channel_" + i + "_Name", null);
            if (name == null) break;
            count = i;
        }

        info.setChannelCount(count);

        if (count == 0) {
            IJ.log("WARNING: No channels found in ScanInfo.xml");
            return;
        }

        String[] names = new String[count];
        String[] colors = new String[count];
        double[] exposures = new double[count];
        double[] gains = new double[count];
        double[] lampValues = new double[count];
        double[] gammaPercents = new double[count];
        int[] mainIndices = new int[count];

        for (int i = 0; i < count; i++) {
            int ch = i + 1; // 1-based in XML
            names[i] = getSetting(doc, xpath, "Channels", "Channel_" + ch + "_Name", "Channel " + ch);
            colors[i] = getSetting(doc, xpath, "Channels", "Channel_" + ch + "_Color", "#FFFFFFFF");
            exposures[i] = getSettingDouble(doc, xpath, "Channels", "Channel_" + ch + "_ExposureMsec", 0.0);
            gains[i] = getSettingDouble(doc, xpath, "Channels", "Channel_" + ch + "_Gain", 1.0);
            lampValues[i] = getSettingDouble(doc, xpath, "Channels", "Channel_" + ch + "_LampValue", 0.0);
            // Note: GammaPercent uses a slightly different naming convention (no underscore before "GammaPercent")
            gammaPercents[i] = getSettingDouble(doc, xpath, "Channels", "Channel_" + ch + "GammaPercent", 50.0);
            mainIndices[i] = getSettingInt(doc, xpath, "Channels", "Channel_" + ch + "_MainIndex", 0);
        }

        info.setChannelNames(names);
        info.setChannelColors(colors);
        info.setExposureTimes(exposures);
        info.setGains(gains);
        info.setLampValues(lampValues);
        info.setGammaPercents(gammaPercents);
        info.setChannelMainIndices(mainIndices);
    }

    /**
     * Parse the "Experiment" group: z-stack settings.
     */
    private static void parseExperimentGroup(Document doc, XPath xpath, ScanInfo info) {
        info.setZStackEnabled("True".equalsIgnoreCase(
                getSetting(doc, xpath, "Experiment", "ZStackEnabled", "False")));
        info.setZStackSpacingMicrons(
                getSettingDouble(doc, xpath, "Experiment", "ZStackSpacingMicrons", 0.0));
        info.setZStackRangeMicrons(
                getSettingDouble(doc, xpath, "Experiment", "ZStackRangeMicrons", 0.0));
        info.setZStackPlanes((int) getSettingDouble(doc, xpath, "Experiment", "ZStackPlanes", 0.0));
    }

    // ---- XPath helpers ----

    /**
     * Retrieve the text content of a {@code <Setting Parameter="param">} element
     * within a {@code <Group Name="group">}.
     *
     * <p>XPath: {@code //Group[@Name='group']/Settings/Setting[@Parameter='param']}
     *
     * @param doc          parsed XML document
     * @param xpath        XPath evaluator
     * @param groupName    value of the Group's Name attribute
     * @param paramName    value of the Setting's Parameter attribute
     * @param defaultValue value to return if the element is not found
     * @return the text content of the matching Setting, or defaultValue
     */
    private static String getSetting(Document doc, XPath xpath,
                                     String groupName, String paramName,
                                     String defaultValue) {
        try {
            String expression = "//Group[@Name='" + groupName
                    + "']/Settings/Setting[@Parameter='" + paramName + "']";
            Node node = (Node) xpath.evaluate(expression, doc, XPathConstants.NODE);
            if (node != null) {
                String text = node.getTextContent();
                if (text != null && !text.trim().isEmpty()) {
                    return text.trim();
                }
            }
        } catch (Exception e) {
            IJ.log("WARNING: XPath error reading " + groupName + "/" + paramName + ": " + e.getMessage());
        }
        return defaultValue;
    }

    /**
     * Retrieve a Setting value as a double.
     */
    private static double getSettingDouble(Document doc, XPath xpath,
                                           String groupName, String paramName,
                                           double defaultValue) {
        String text = getSetting(doc, xpath, groupName, paramName, null);
        if (text == null) return defaultValue;
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            IJ.log("WARNING: Non-numeric value for " + groupName + "/" + paramName + ": " + text);
            return defaultValue;
        }
    }

    /**
     * Retrieve a Setting value as an integer.
     */
    private static int getSettingInt(Document doc, XPath xpath,
                                     String groupName, String paramName,
                                     int defaultValue) {
        String text = getSetting(doc, xpath, groupName, paramName, null);
        if (text == null) return defaultValue;
        try {
            // Handle values like "2448" as well as "2448.0"
            return (int) Double.parseDouble(text);
        } catch (NumberFormatException e) {
            IJ.log("WARNING: Non-integer value for " + groupName + "/" + paramName + ": " + text);
            return defaultValue;
        }
    }
}
