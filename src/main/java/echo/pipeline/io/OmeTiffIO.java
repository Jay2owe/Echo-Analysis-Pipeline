package echo.pipeline.io;

import ij.IJ;
import ij.ImagePlus;
import ij.process.ImageProcessor;

import loci.common.services.ServiceFactory;
import loci.formats.MetadataTools;
import loci.formats.meta.IMetadata;
import loci.formats.out.OMETiffWriter;
import loci.formats.services.OMEXMLService;

import ome.xml.model.enums.DimensionOrder;
import ome.xml.model.enums.PixelType;
import ome.xml.model.primitives.Color;
import ome.xml.model.primitives.PositiveInteger;
import ome.units.UNITS;
import ome.units.quantity.Length;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * OME-TIFF export using Bio-Formats.
 *
 * <p>Writes multi-channel OME-TIFF files with proper OME-XML metadata
 * including channel names, channel colors, and physical pixel sizes.
 * Uses LZW compression for efficient storage.
 *
 * <p>Adapted from IHF plugin OME-TIFF export code. Requires the
 * Bio-Formats library (bundled with Fiji).
 */
public class OmeTiffIO {

    private OmeTiffIO() { /* utility class */ }

    /** Mapping from common color names to RGBA Color objects. */
    private static final Map<String, Color> COLOR_MAP = new HashMap<>();
    static {
        COLOR_MAP.put("red",     new Color(255, 0, 0, 255));
        COLOR_MAP.put("green",   new Color(0, 255, 0, 255));
        COLOR_MAP.put("blue",    new Color(0, 0, 255, 255));
        COLOR_MAP.put("cyan",    new Color(0, 255, 255, 255));
        COLOR_MAP.put("magenta", new Color(255, 0, 255, 255));
        COLOR_MAP.put("yellow",  new Color(255, 255, 0, 255));
        COLOR_MAP.put("white",   new Color(255, 255, 255, 255));
        COLOR_MAP.put("gray",    new Color(128, 128, 128, 255));
        COLOR_MAP.put("grays",   new Color(255, 255, 255, 255));
        COLOR_MAP.put("orange",  new Color(255, 165, 0, 255));
    }

    /**
     * Write a multi-channel OME-TIFF file with metadata.
     *
     * <p>Each channel is provided as a separate single-plane ImagePlus.
     * All channels must have the same width, height, and bit depth
     * (8-bit or 16-bit grayscale).
     *
     * @param channels         array of single-channel ImagePlus objects
     * @param channelNames     display names for each channel (e.g. "DAPI", "GFP")
     * @param channelColors    color names for each channel (e.g. "Blue", "Green");
     *                         mapped to OME Color objects via the built-in color map
     * @param path             output file path (should end in .ome.tif)
     * @param micronsPerPixelX physical pixel size in X (microns)
     * @param micronsPerPixelY physical pixel size in Y (microns)
     */
    public static void write(ImagePlus[] channels, String[] channelNames,
                              String[] channelColors, String path,
                              double micronsPerPixelX, double micronsPerPixelY) {
        if (channels == null || channels.length == 0) {
            IJ.log("ERROR: No channels provided for OME-TIFF export.");
            return;
        }

        // Validate all channels have consistent dimensions
        int width = channels[0].getWidth();
        int height = channels[0].getHeight();
        int bitDepth = channels[0].getBitDepth();
        int nChannels = channels.length;

        for (int c = 1; c < nChannels; c++) {
            if (channels[c] == null) {
                IJ.log("ERROR: Channel " + c + " is null.");
                return;
            }
            if (channels[c].getWidth() != width || channels[c].getHeight() != height) {
                IJ.log("ERROR: Channel " + c + " dimensions ("
                        + channels[c].getWidth() + "x" + channels[c].getHeight()
                        + ") do not match channel 0 (" + width + "x" + height + ").");
                return;
            }
        }

        // Ensure parent directory exists
        File parentDir = new File(path).getParentFile();
        if (parentDir != null && !parentDir.exists()) {
            parentDir.mkdirs();
        }

        OMETiffWriter writer = null;
        try {
            // Set up Bio-Formats OME-XML metadata service
            ServiceFactory factory = new ServiceFactory();
            OMEXMLService service = factory.getInstance(OMEXMLService.class);
            IMetadata metadata = service.createOMEXMLMetadata();

            // Populate core metadata
            MetadataTools.populateMetadata(metadata, 0, "EchoPipeline", false,
                    DimensionOrder.XYCZT.toString(),
                    bitDepth == 8 ? PixelType.UINT8.toString() : PixelType.UINT16.toString(),
                    width, height, 1, nChannels, 1, 1);

            // Set physical pixel sizes
            if (micronsPerPixelX > 0) {
                Length pixelSizeX = new Length(micronsPerPixelX, UNITS.MICROMETER);
                metadata.setPixelsPhysicalSizeX(pixelSizeX, 0);
            }
            if (micronsPerPixelY > 0) {
                Length pixelSizeY = new Length(micronsPerPixelY, UNITS.MICROMETER);
                metadata.setPixelsPhysicalSizeY(pixelSizeY, 0);
            }

            // Set channel metadata
            for (int c = 0; c < nChannels; c++) {
                // Channel name
                if (channelNames != null && c < channelNames.length && channelNames[c] != null) {
                    metadata.setChannelName(channelNames[c], 0, c);
                }

                // Channel color
                if (channelColors != null && c < channelColors.length && channelColors[c] != null) {
                    Color color = nameToColor(channelColors[c]);
                    if (color != null) {
                        metadata.setChannelColor(color, 0, c);
                    }
                }

                // Samples per pixel (1 for grayscale channels)
                metadata.setChannelSamplesPerPixel(new PositiveInteger(1), 0, c);
            }

            // Set up writer
            writer = new OMETiffWriter();
            writer.setMetadataRetrieve(metadata);
            writer.setCompression("LZW");
            writer.setId(path);

            // Write each channel as a separate plane
            for (int c = 0; c < nChannels; c++) {
                ImageProcessor ip = channels[c].getProcessor();
                byte[] pixels;

                if (bitDepth == 8) {
                    pixels = (byte[]) ip.getPixels();
                } else {
                    // 16-bit: convert short[] to byte[] in big-endian order
                    short[] shorts = (short[]) ip.getPixels();
                    pixels = new byte[shorts.length * 2];
                    for (int i = 0; i < shorts.length; i++) {
                        pixels[i * 2] = (byte) ((shorts[i] >> 8) & 0xFF);
                        pixels[i * 2 + 1] = (byte) (shorts[i] & 0xFF);
                    }
                }

                writer.saveBytes(c, pixels);
            }

            IJ.log("OME-TIFF saved: " + path
                    + " (" + nChannels + " channels, " + width + "x" + height
                    + ", " + bitDepth + "-bit)");

        } catch (Exception e) {
            IJ.log("ERROR: Failed to write OME-TIFF: " + path);
            IJ.log("  " + e.getClass().getSimpleName() + ": " + e.getMessage());
            e.printStackTrace();
        } finally {
            if (writer != null) {
                try {
                    writer.close();
                } catch (Exception e) {
                    IJ.log("WARNING: Error closing OME-TIFF writer: " + e.getMessage());
                }
            }
        }
    }

    /**
     * Map a color name or hex string to an OME {@link Color} object.
     *
     * <p>Supports named colors (case-insensitive): Red, Green, Blue, Cyan,
     * Magenta, Yellow, White, Gray/Grays, Orange.
     *
     * <p>Also supports hex strings in {@code #RRGGBB} or {@code #AARRGGBB} format.
     *
     * @param name color name or hex string
     * @return the corresponding OME Color, or null if unrecognised
     */
    static Color nameToColor(String name) {
        if (name == null || name.isEmpty()) return null;

        // Try named color lookup (case-insensitive)
        Color mapped = COLOR_MAP.get(name.toLowerCase().trim());
        if (mapped != null) return mapped;

        // Try hex parsing
        String hex = name.trim();
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }

        try {
            int r, g, b, a = 255;
            if (hex.length() == 6) {
                // #RRGGBB
                r = Integer.parseInt(hex.substring(0, 2), 16);
                g = Integer.parseInt(hex.substring(2, 4), 16);
                b = Integer.parseInt(hex.substring(4, 6), 16);
            } else if (hex.length() == 8) {
                // #AARRGGBB
                a = Integer.parseInt(hex.substring(0, 2), 16);
                r = Integer.parseInt(hex.substring(2, 4), 16);
                g = Integer.parseInt(hex.substring(4, 6), 16);
                b = Integer.parseInt(hex.substring(6, 8), 16);
            } else {
                return null;
            }
            return new Color(r, g, b, a);
        } catch (NumberFormatException e) {
            IJ.log("WARNING: Unrecognised color: " + name);
            return null;
        }
    }
}
