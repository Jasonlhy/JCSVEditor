package jcsveditor;

import com.formdev.flatlaf.FlatLightLaf;
import jcsveditor.view.MainFrame;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.nio.file.Path;

/**
 * Application entry point for JCSVEditor.
 * Initializes FlatLaf for a modern Data Wrangler-style UI and opens any files passed as CLI arguments.
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                FlatLightLaf.setup();
            } catch (Exception ignored) {
                try {
                    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                } catch (Exception ignoredFallback) {
                    // Fall back to default Swing look and feel
                }
            }

            MainFrame frame = new MainFrame();
            frame.setVisible(true);

            for (String arg : args) {
                frame.openFile(Path.of(arg));
            }
        });
    }
}
