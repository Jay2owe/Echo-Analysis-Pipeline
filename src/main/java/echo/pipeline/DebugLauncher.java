package echo.pipeline;

import ij.ImageJ;

/**
 * Debug launcher for running the plugin from an IDE.
 * Starts ImageJ and invokes the Echo Pipeline plugin.
 */
public class DebugLauncher {
    public static void main(String[] args) {
        ImageJ ij = new ImageJ();
        ij.setVisible(true);
        new EchoPipeline().run("");
    }
}
