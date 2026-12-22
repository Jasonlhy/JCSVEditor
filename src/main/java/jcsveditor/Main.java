package jcsveditor;

import jcsveditor.view.MainFrame;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.nio.file.Path;

/**
 * Application entry point for JCSVEditor.
 * Optional command-line arguments are opened immediately as initial tabs.
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // Fall back to default Swing look and feel
            }

            MainFrame frame = new MainFrame();
            frame.setVisible(true);

            for (String arg : args) {
                frame.openFile(Path.of(arg));
            }
        });
    }
}
