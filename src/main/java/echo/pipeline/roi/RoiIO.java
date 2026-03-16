package echo.pipeline.roi;

import ij.gui.Roi;
import ij.io.RoiDecoder;
import ij.io.RoiEncoder;

import java.io.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * ROI file I/O without using the global RoiManager.
 *
 * <p>All methods are static and thread-safe -- they operate only on
 * the provided file paths and return new data structures. No global
 * state (such as {@code ij.plugin.frame.RoiManager}) is touched.
 */
public class RoiIO {

    private RoiIO() {} // utility class

    /**
     * Load all ROIs from a .zip file.
     *
     * @param zipPath absolute path to the .zip file containing ROIs
     * @return array of decoded ROIs (never null; may be empty)
     * @throws IOException if the file cannot be read or contains no valid ROIs
     */
    public static Roi[] loadRoisFromZip(String zipPath) throws IOException {
        List<Roi> rois = new ArrayList<>();

        try (ZipInputStream zis = new ZipInputStream(
                new BufferedInputStream(new FileInputStream(zipPath)))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.endsWith(".roi")) {
                    byte[] bytes = readAllBytes(zis);
                    RoiDecoder decoder = new RoiDecoder(bytes, name);
                    Roi roi = decoder.getRoi();
                    if (roi != null) {
                        // Preserve the ROI name from the zip entry (minus .roi extension)
                        if (roi.getName() == null || roi.getName().isEmpty()) {
                            String roiName = name;
                            if (roiName.endsWith(".roi")) {
                                roiName = roiName.substring(0, roiName.length() - 4);
                            }
                            roi.setName(roiName);
                        }
                        rois.add(roi);
                    }
                }
                zis.closeEntry();
            }
        }

        return rois.toArray(new Roi[0]);
    }

    /**
     * Save an array of ROIs to a .zip file.
     *
     * @param rois    array of ROIs to save
     * @param zipPath absolute path for the output .zip file
     * @throws IOException if the file cannot be written
     */
    public static void saveRoisToZip(Roi[] rois, String zipPath) throws IOException {
        if (rois == null || rois.length == 0) {
            throw new IllegalArgumentException("No ROIs to save");
        }

        try (ZipOutputStream zos = new ZipOutputStream(
                new BufferedOutputStream(new FileOutputStream(zipPath)))) {
            for (int i = 0; i < rois.length; i++) {
                Roi roi = rois[i];
                String name = roi.getName();
                if (name == null || name.isEmpty()) {
                    name = String.format("%04d-%04d-%04d",
                            i, roi.getBounds().x, roi.getBounds().y);
                }
                if (!name.endsWith(".roi")) {
                    name = name + ".roi";
                }

                RoiEncoder encoder = new RoiEncoder(roi, name);
                byte[] bytes = encoder.getBytes();

                zos.putNextEntry(new ZipEntry(name));
                zos.write(bytes);
                zos.closeEntry();
            }
        }
    }

    /**
     * List all .zip ROI set files in the given directory's ROIs/ subfolder,
     * sorted alphabetically.
     *
     * @param directory base directory containing an "ROIs" subfolder
     * @return sorted array of .zip file names (without path), or empty array
     *         if the ROIs/ folder does not exist
     */
    public static String[] listRoiSets(String directory) {
        File roiDir = new File(directory, "ROIs");
        if (!roiDir.isDirectory()) {
            return new String[0];
        }

        String[] zipFiles = roiDir.list((dir, name) ->
                name.toLowerCase().endsWith(".zip"));

        if (zipFiles == null || zipFiles.length == 0) {
            return new String[0];
        }

        Arrays.sort(zipFiles);
        return zipFiles;
    }

    /**
     * Convenience method: load ROIs from {@code directory/ROIs/roiSetName.zip}.
     *
     * @param directory  base directory containing an "ROIs" subfolder
     * @param roiSetName name of the ROI set (without .zip extension)
     * @return array of decoded ROIs
     * @throws IOException if the file cannot be read
     */
    public static Roi[] loadRoiSet(String directory, String roiSetName) throws IOException {
        String zipPath = new File(
                new File(directory, "ROIs"),
                roiSetName + ".zip"
        ).getAbsolutePath();
        return loadRoisFromZip(zipPath);
    }

    /**
     * Read all remaining bytes from a stream without closing it.
     * Compatible with Java 8 (no InputStream.readAllBytes).
     */
    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream(4096);
        byte[] buffer = new byte[4096];
        int bytesRead;
        while ((bytesRead = in.read(buffer)) != -1) {
            baos.write(buffer, 0, bytesRead);
        }
        return baos.toByteArray();
    }
}
