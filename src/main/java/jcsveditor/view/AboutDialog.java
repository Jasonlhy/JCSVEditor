package jcsveditor.view;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.border.BevelBorder;
import javax.swing.border.Border;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.Frame;

/**
 * Modal About dialog describing JCSVEditor capabilities.
 */
public final class AboutDialog extends JDialog {

    public AboutDialog(Frame owner) {
        super(owner, "About JCSVEditor", true);

        JLabel iconLabel = new JLabel(IconLoader.load("icon.png"));
        Border b1 = BorderFactory.createBevelBorder(BevelBorder.LOWERED);
        Border b2 = BorderFactory.createEmptyBorder(5, 5, 5, 5);
        iconLabel.setBorder(BorderFactory.createCompoundBorder(b1, b2));

        JPanel iconPanel = new JPanel();
        iconPanel.add(iconLabel);
        getContentPane().add(iconPanel, BorderLayout.WEST);

        JPanel textPanel = new JPanel();
        textPanel.setLayout(new BoxLayout(textPanel, BoxLayout.Y_AXIS));

        JTextArea header = createReadOnlyTextArea(
                "JCSVEditor\nCopyright (c) Jason Liu",
                new Font(Font.SANS_SERIF, Font.BOLD, 13));
        JTextArea description = createReadOnlyTextArea(
                "Data Wrangler-style desktop viewer and editor for:\n"
                        + "- CSV files (read, edit, profile, filter & SQL query)\n"
                        + "- Apache Parquet files (data, metadata, schema, SQL query & CSV export)\n"
                        + "- Plain text files (read & edit)\n\n"
                        + "Requires Java 17 or newer.",
                new Font(Font.SANS_SERIF, Font.PLAIN, 12));

        textPanel.add(header);
        textPanel.add(description);
        getContentPane().add(textPanel, BorderLayout.CENTER);

        JButton okButton = new JButton("OK");
        okButton.addActionListener(e -> setVisible(false));
        JPanel buttonPanel = new JPanel();
        buttonPanel.add(okButton);
        getContentPane().add(buttonPanel, BorderLayout.SOUTH);

        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private JTextArea createReadOnlyTextArea(String text, Font font) {
        JTextArea area = new JTextArea(text);
        area.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        area.setFont(font);
        area.setEditable(false);
        area.setOpaque(false);
        return area;
    }
}
