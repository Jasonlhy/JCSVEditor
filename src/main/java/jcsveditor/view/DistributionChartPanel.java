package jcsveditor.view;

import jcsveditor.analytics.ColumnProfile;

import javax.swing.JPanel;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.List;
import java.util.Locale;

/**
 * Lightweight Swing chart component rendering Data Wrangler-style numeric histograms
 * and categorical top-value frequency bar charts.
 */
public final class DistributionChartPanel extends JPanel {
    private static final Color BAR_COLOR = new Color(59, 130, 214);
    private static final Color BAR_TRACK_COLOR = new Color(128, 128, 128, 36);

    private ColumnProfile profile;

    public DistributionChartPanel() {
        setOpaque(false);
        setPreferredSize(new Dimension(260, 170));
    }

    public void setProfile(ColumnProfile profile) {
        this.profile = profile;
        int topRows = profile == null ? 0 : profile.topValues().size();
        int histHeight = (profile != null && !profile.histogram().isEmpty()) ? 78 : 0;
        int topHeight = Math.max(1, topRows) * 22 + 28;
        setPreferredSize(new Dimension(260, histHeight + topHeight));
        revalidate();
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (profile == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int width = getWidth();
            int y = 4;

            Color fg = UIManager.getColor("Label.foreground");
            Color muted = UIManager.getColor("Label.disabledForeground");
            if (fg == null) {
                fg = Color.DARK_GRAY;
            }
            if (muted == null) {
                muted = Color.GRAY;
            }

            List<ColumnProfile.HistogramBin> bins = profile.histogram();
            if (!bins.isEmpty()) {
                g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
                g2.setColor(fg);
                g2.drawString("Distribution", 4, y + 12);
                y += 18;

                int chartHeight = 42;
                int maxCount = bins.stream().mapToInt(ColumnProfile.HistogramBin::count).max().orElse(1);
                int plotWidth = Math.max(40, width - 8);
                int barGap = 2;
                int barWidth = Math.max(4, (plotWidth - barGap * (bins.size() - 1)) / bins.size());

                for (int i = 0; i < bins.size(); i++) {
                    int count = bins.get(i).count();
                    int barH = maxCount > 0 ? (int) Math.round((double) count / maxCount * chartHeight) : 0;
                    int bx = 4 + i * (barWidth + barGap);
                    int by = y + (chartHeight - barH);
                    g2.setColor(BAR_TRACK_COLOR);
                    g2.fillRoundRect(bx, y, barWidth, chartHeight, 3, 3);
                    if (barH > 0) {
                        g2.setColor(BAR_COLOR);
                        g2.fillRoundRect(bx, by, barWidth, barH, 3, 3);
                    }
                }
                y += chartHeight + 13;

                g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));
                g2.setColor(muted);
                String minLbl = formatCompactNumber(profile.numericMin());
                String maxLbl = formatCompactNumber(profile.numericMax());
                g2.drawString(minLbl, 4, y);
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(maxLbl, Math.max(4, width - 4 - fm.stringWidth(maxLbl)), y);
                y += 12;
            }

            // Top values frequency bars
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            g2.setColor(fg);
            g2.drawString("Top Values", 4, y + 12);
            y += 18;

            List<ColumnProfile.ValueCount> topValues = profile.topValues();
            if (topValues.isEmpty()) {
                g2.setFont(new Font(Font.SANS_SERIF, Font.ITALIC, 11));
                g2.setColor(muted);
                g2.drawString("No non-empty values", 4, y + 12);
                return;
            }

            int maxFreq = topValues.get(0).count();
            int barTrackWidth = Math.max(40, width - 8);
            g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            FontMetrics fm = g2.getFontMetrics();

            for (ColumnProfile.ValueCount vc : topValues) {
                int barFill = maxFreq > 0 ? (int) Math.round((double) vc.count() / maxFreq * barTrackWidth) : 0;
                g2.setColor(BAR_TRACK_COLOR);
                g2.fillRoundRect(4, y, barTrackWidth, 18, 4, 4);
                g2.setColor(new Color(59, 130, 214, 90));
                g2.fillRoundRect(4, y, Math.max(3, barFill), 18, 4, 4);

                String countText = String.format(Locale.ROOT, "%d (%.0f%%)", vc.count(), vc.ratio() * 100.0);
                int countWidth = fm.stringWidth(countText);
                int maxLabelWidth = Math.max(24, barTrackWidth - countWidth - 16);
                String displayVal = truncate(vc.value().replace('\n', ' '), fm, maxLabelWidth);

                g2.setColor(fg);
                g2.drawString(displayVal, 8, y + 13);
                g2.setColor(muted);
                g2.drawString(countText, width - 8 - countWidth, y + 13);
                y += 22;
            }
        } finally {
            g2.dispose();
        }
    }

    private static String truncate(String text, FontMetrics fm, int maxWidth) {
        if (fm.stringWidth(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        int limit = Math.max(0, maxWidth - fm.stringWidth(ellipsis));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (fm.stringWidth(sb.toString() + c) > limit) {
                break;
            }
            sb.append(c);
        }
        return sb + ellipsis;
    }

    private static String formatCompactNumber(Double d) {
        if (d == null) {
            return "";
        }
        if (Math.abs(d - Math.rint(d)) < 1e-9 && Math.abs(d) < 1e12) {
            return String.format(Locale.ROOT, "%.0f", d);
        }
        return String.format(Locale.ROOT, "%.2f", d);
    }
}
