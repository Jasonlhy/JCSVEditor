package jcsveditor.view;

import javax.swing.ImageIcon;
import java.net.URL;

/**
 * Loads bundled UI icons from the classpath ({@code /icons/}).
 */
public final class IconLoader {
    private static final String ICON_DIR = "/icons/";

    private IconLoader() {
    }

    /**
     * Loads an icon by filename from {@code /icons/}. Returns an empty {@link ImageIcon} if missing.
     */
    public static ImageIcon load(String fileName) {
        URL resource = IconLoader.class.getResource(ICON_DIR + fileName);
        return resource != null ? new ImageIcon(resource) : new ImageIcon();
    }
}
