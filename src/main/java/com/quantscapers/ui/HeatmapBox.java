package com.quantscapers.ui;

import com.quantscapers.QSColors;
import com.quantscapers.QuantScapersPlugin;
import com.quantscapers.api.HeatmapClient;
import com.quantscapers.api.HeatmapClient.Tile;
import com.quantscapers.api.HeatmapClient.Window;
import com.quantscapers.ui.util.GpFormat;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.border.LineBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import lombok.Value;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Response;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.LinkBrowser;

/** The website's gear heatmap as compact, keyboard-accessible RuneLite tiles. */
final class HeatmapBox extends JPanel {
    private static final long CACHE_MS = 300_000;
    private static final int COLUMNS = 3;
    private static final int TILE_HEIGHT = 52;
    private static final DateTimeFormatter LOADED = DateTimeFormatter.ofPattern("MMM d, HH:mm 'UTC'", Locale.US)
        .withZone(ZoneOffset.UTC);

    private final QuantScapersPlugin plugin;
    private final HeatmapClient client;
    private final Consumer<Tile> openScanner;
    private final JComboBox<Window> window = new JComboBox<>(Window.values());
    private final JTextField search = new JTextField();
    private final JPanel grid = column();
    private final JPanel details = column();
    private final JLabel status = new JLabel();
    private final JButton refresh = button("Refresh", () -> load());
    private final JButton settings;
    private final Map<Window, Snapshot> cache = new EnumMap<>(Window.class);
    private Call pending;
    private JToggleButton selectedTile;
    private boolean active;
    private boolean failed;

    HeatmapBox(QuantScapersPlugin plugin, HeatmapClient client, Runnable back, Consumer<Tile> openScanner) {
        this.plugin = plugin;
        this.client = client;
        this.openScanner = openScanner;
        settings = button("Open plugin settings", plugin::openSettings);
        details.setOpaque(true);
        details.setBackground(QSColors.BG_DEEP);
        details.setBorder(BorderFactory.createCompoundBorder(new LineBorder(QSColors.BORDER_AMBER),
            BorderFactory.createEmptyBorder(4, 6, 5, 6)));
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        setAlignmentX(LEFT_ALIGNMENT);

        JPanel links = controls();
        links.add(button("‹ Overview", back));
        links.add(button("Web heatmap", () -> LinkBrowser.browse(HeatmapClient.PAGE + "?window=" + selectedWindow())));
        add(links);
        add(Box.createVerticalStrut(8));
        JLabel title = new JLabel("MARKET HEATMAP");
        title.setFont(FontManager.getRunescapeBoldFont());
        title.setForeground(QSColors.VIOLET_400);
        title.setAlignmentX(LEFT_ALIGNMENT);
        add(title);
        add(label("Grand Exchange gear and sets", QSColors.SLATE_400));
        add(Box.createVerticalStrut(4));

        JPanel actions = controls();
        window.setFont(FontManager.getRunescapeSmallFont());
        window.setForeground(QSColors.SLATE_200);
        window.setBackground(QSColors.BG_DEEP);
        window.getAccessibleContext().setAccessibleName("Heatmap price change window");
        window.addActionListener(e -> load());
        actions.add(window);
        refresh.setToolTipText("Fetch the selected window when its five-minute cache expires");
        actions.add(refresh);
        add(actions);
        add(Box.createVerticalStrut(4));

        add(label("Search gear", QSColors.SLATE_400));
        search.getAccessibleContext().setAccessibleName("Search Heatmap gear");
        search.setFont(FontManager.getRunescapeSmallFont());
        search.setForeground(QSColors.SLATE_200);
        search.setCaretColor(QSColors.SLATE_200);
        search.setBackground(QSColors.BG_DEEP);
        search.setBorder(new LineBorder(QSColors.BORDER));
        search.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
        search.setAlignmentX(LEFT_ALIGNMENT);
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { render(); }
            @Override public void removeUpdate(DocumentEvent e) { render(); }
            @Override public void changedUpdate(DocumentEvent e) { render(); }
        });
        add(search);
        add(Box.createVerticalStrut(4));
        status.setFont(FontManager.getRunescapeSmallFont());
        status.setForeground(QSColors.SLATE_400);
        status.setAlignmentX(LEFT_ALIGNMENT);
        add(status);
        add(settings);
        add(Box.createVerticalStrut(4));
        JPanel legend = new JPanel(new GridLayout(1, COLUMNS, 3, 0));
        legend.setOpaque(false);
        legend.setAlignmentX(LEFT_ALIGNMENT);
        legend.add(legendLabel("+ Rising", QSColors.EMERALD_400));
        legend.add(legendLabel("− Falling", QSColors.RED_400));
        legend.add(legendLabel("* Limited", QSColors.SLATE_400));
        legend.setMaximumSize(new Dimension(Integer.MAX_VALUE, legend.getPreferredSize().height));
        legend.setToolTipText("Stronger color means a larger price move. An asterisk marks limited data.");
        add(legend);
        add(Box.createVerticalStrut(3));
        add(grid);
        render();
    }

    void setActive(boolean active) {
        this.active = active;
        if (active) load();
        else cancel();
    }

    void consentChanged() {
        if (!enabled()) {
            cancel();
            cache.clear();
        }
        load();
    }

    private boolean enabled() {
        return plugin.getConfig().enableHeatmapData();
    }

    private Window selectedWindow() {
        return (Window) window.getSelectedItem();
    }

    private void cancel() {
        if (pending != null) {
            pending.cancel();
            pending = null;
        }
    }

    private void load() {
        cancel();
        failed = false;
        Window selected = selectedWindow();
        Snapshot snapshot = cache.get(selected);
        if (active && enabled() && (snapshot == null || System.currentTimeMillis() - snapshot.loadedAt >= CACHE_MS)) {
            pending = client.request(selected);
            pending.enqueue(new Callback() {
                @Override public void onFailure(Call call, IOException e) { complete(call, selected, null); }

                @Override public void onResponse(Call call, Response response) {
                    try (Response closeable = response) {
                        complete(call, selected, HeatmapClient.read(closeable, selected));
                    } catch (IOException e) {
                        complete(call, selected, null);
                    }
                }
            });
        }
        render();
    }

    private void complete(Call call, Window selected, List<Tile> tiles) {
        SwingUtilities.invokeLater(() -> {
            if (pending != call) return;
            pending = null;
            if (enabled() && tiles != null) cache.put(selected, new Snapshot(tiles, System.currentTimeMillis()));
            failed = tiles == null;
            render();
        });
    }

    private void render() {
        grid.removeAll();
        details.removeAll();
        selectedTile = null;
        boolean allowed = enabled();
        Snapshot snapshot = allowed ? cache.get(selectedWindow()) : null;
        settings.setVisible(!allowed);
        window.setEnabled(allowed);
        search.setEnabled(allowed);
        refresh.setEnabled(allowed && pending == null);
        status.setText(wrapped(statusText(allowed, snapshot)));
        if (snapshot != null) {
            String query = search.getText().trim().toLowerCase(Locale.ROOT);
            renderTiles(snapshot.tiles.stream().filter(tile -> tile.getName().toLowerCase(Locale.ROOT).contains(query))
                .collect(java.util.stream.Collectors.toList()));
        }
        revalidate();
        repaint();
    }

    private void renderTiles(List<Tile> tiles) {
        if (tiles.isEmpty()) grid.add(label("No matching gear.", QSColors.SLATE_400));
        for (int start = 0; start < tiles.size(); start += COLUMNS) {
            JPanel strip = new JPanel(new GridLayout(1, COLUMNS, 3, 0));
            strip.setOpaque(false);
            strip.setAlignmentX(LEFT_ALIGNMENT);
            strip.setMaximumSize(new Dimension(Integer.MAX_VALUE, TILE_HEIGHT));
            for (int i = start; i < start + COLUMNS; i++) {
                strip.add(i < tiles.size() ? tileButton(tiles.get(i), strip) : column());
            }
            grid.add(strip);
            grid.add(Box.createVerticalStrut(3));
        }
    }

    private String statusText(boolean allowed, Snapshot snapshot) {
        if (!allowed) return "Enable Heatmap data in settings to load snapshots from QuantScapers.com.";
        if (pending != null) return "Loading " + selectedWindow() + " heatmap…";
        if (snapshot == null) return failed ? "Heatmap unavailable. Try Refresh." : "Select Refresh to load the heatmap.";
        String time = LOADED.format(Instant.ofEpochMilli(snapshot.loadedAt));
        return (failed ? "Refresh failed. Cached snapshot: " : "Snapshot loaded ") + time;
    }

    private JToggleButton tileButton(Tile tile, JPanel strip) {
        Color tone = tileTone(tile);
        JToggleButton button = new JToggleButton() {
            @Override
            public void setBounds(int x, int y, int width, int height) {
                int previousWidth = getWidth();
                super.setBounds(x, y, width, height);
                if (width > 0 && width != previousWidth) {
                    setText("<html><center><b>" + tileMove(tile) + "</b><br>"
                        + fitTitle(getFontMetrics(getFont()), tile.getName(), width - 6) + "</center></html>");
                }
            }
        };
        button.setFont(FontManager.getRunescapeSmallFont());
        button.setPreferredSize(new Dimension(50, TILE_HEIGHT));
        // RuneLite's button UI paints the tint as the content-area fill.
        button.setContentAreaFilled(true);
        button.setForeground(QSColors.SLATE_200);
        button.setBackground(tileBackground(tile, tone, selectedWindow()));
        button.setBorder(new LineBorder(QSColors.BORDER));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        String summary = tile.getName() + ": " + quoteText(tile);
        button.setToolTipText("<html>" + escape(summary) + "</html>");
        button.getAccessibleContext().setAccessibleName(summary);
        button.addItemListener(e -> button.setBorder(new LineBorder(button.isSelected() ? QSColors.AMBER_400 : QSColors.BORDER)));
        button.addActionListener(e -> selectTile(button, tile, strip));
        return button;
    }

    private void selectTile(JToggleButton button, Tile tile, JPanel strip) {
        grid.remove(details);
        if (selectedTile != null && selectedTile != button) selectedTile.setSelected(false);
        selectedTile = button.isSelected() ? button : null;
        if (selectedTile != null) {
            details.removeAll();
            details.add(label(tile.getName(), QSColors.SLATE_200));
            details.add(label(quoteText(tile), tileTone(tile)));
            JButton scanner = button("Open in Scanner", () -> openScanner.accept(tile));
            scanner.setToolTipText("Inspect this item and see how it fits your Scanner filters");
            details.add(scanner);
            details.setMaximumSize(new Dimension(Integer.MAX_VALUE, details.getPreferredSize().height));
            grid.add(details, grid.getComponentZOrder(strip) + 1);
            SwingUtilities.invokeLater(() -> details.scrollRectToVisible(new Rectangle(details.getSize())));
        }
        grid.revalidate();
        grid.repaint();
    }

    private static String fitTitle(FontMetrics font, String name, int width) {
        if (font.stringWidth(name) <= width) return escape(name);
        int qualifier = name.lastIndexOf(" (");
        if (qualifier > 0 && name.endsWith(")")) {
            return escape(ellipsize(font, name.substring(0, qualifier), width)) + "<br>"
                + escape(ellipsize(font, name.substring(qualifier + 2, name.length() - 1), width));
        }
        int end = fitPrefix(font, name, width);
        if (end == 0) return "";
        int space = name.lastIndexOf(' ', end);
        if (space > 0) end = space;
        String second = name.substring(end).stripLeading();
        if (font.stringWidth(second) > width) {
            int lastSpace = name.lastIndexOf(' ');
            if (lastSpace > end) {
                end = lastSpace;
                second = name.substring(end + 1);
            }
        }
        return escape(ellipsize(font, name.substring(0, end), width)) + "<br>"
            + escape(ellipsize(font, second, width));
    }

    private static String ellipsize(FontMetrics font, String text, int width) {
        if (font.stringWidth(text) <= width) return text;
        if (font.stringWidth("…") > width) return "";
        int end = fitPrefix(font, text, width - font.stringWidth("…"));
        return text.substring(0, end).stripTrailing() + "…";
    }

    private static int fitPrefix(FontMetrics font, String text, int width) {
        int end = text.length();
        while (end > 0 && font.stringWidth(text.substring(0, end)) > width) {
            end = text.offsetByCodePoints(end, -1);
        }
        return end;
    }

    private static String tileMove(Tile tile) {
        Double change = tile.getChange();
        if (change == null) return "—" + (tile.isHatched() ? "*" : "");
        String move = change > 999 ? "+999%+" : String.format(Locale.ROOT, Math.abs(change) >= 100 ? "%+.0f%%" : "%+.1f%%", change);
        return move + (tile.isHatched() ? "*" : "");
    }

    static String quoteText(Tile tile) {
        String price = tile.getPrice() == null ? "No price" : GpFormat.format(tile.getPrice()) + " GP";
        String change = tile.getChange() == null ? "No change data" : String.format(Locale.ROOT, "%+.2f%%", tile.getChange());
        String flags = flagText(tile);
        return change + " · " + price + (flags.isEmpty() ? "" : " · " + flags);
    }

    private static Color tileTone(Tile tile) {
        Double change = tile.getChange();
        if (tile.isHatched() || change == null || change == 0) return QSColors.SLATE_400;
        return change > 0 ? QSColors.EMERALD_400 : QSColors.RED_400;
    }

    private static Color tileBackground(Tile tile, Color tone, Window window) {
        if (tone == QSColors.SLATE_400) return QSColors.BG_DEEP;
        double strength = 0.22 + Math.min(1, Math.abs(tile.getChange()) / (window == Window.DAY ? 10 : 20)) * 0.24;
        Color base = QSColors.BG_DEEP;
        return new Color((int) (base.getRed() + (tone.getRed() - base.getRed()) * strength),
            (int) (base.getGreen() + (tone.getGreen() - base.getGreen()) * strength),
            (int) (base.getBlue() + (tone.getBlue() - base.getBlue()) * strength));
    }

    private static String flagText(Tile tile) {
        List<String> labels = new java.util.ArrayList<>();
        if (tile.getFlags().contains("stale")) labels.add("Stale quote");
        if (tile.getFlags().contains("thin")) labels.add("Thin trading");
        if (tile.getFlags().contains("no-data")) labels.add("No usable price");
        return labels.isEmpty() && tile.isHatched() ? "Limited data" : String.join(" · ", labels);
    }

    private static JPanel controls() {
        JPanel panel = new JPanel(new GridLayout(1, 2, 3, 0));
        panel.setOpaque(false);
        panel.setAlignmentX(LEFT_ALIGNMENT);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 25));
        return panel;
    }

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setOpaque(false);
        panel.setAlignmentX(LEFT_ALIGNMENT);
        return panel;
    }

    static JButton button(String text, Runnable action) {
        JButton button = new JButton(text);
        button.setFont(FontManager.getRunescapeSmallFont());
        button.setForeground(QSColors.AMBER_400);
        button.setBackground(QSColors.BG_DEEP);
        button.setBorder(BorderFactory.createCompoundBorder(new LineBorder(QSColors.BORDER_AMBER, 1, true),
            BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setAlignmentX(LEFT_ALIGNMENT);
        button.addActionListener(e -> action.run());
        return button;
    }

    static JLabel label(String text, Color color) {
        JLabel label = new JLabel(wrapped(text));
        label.setFont(FontManager.getRunescapeSmallFont());
        label.setForeground(color);
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    private static JLabel legendLabel(String text, Color color) {
        JLabel label = new JLabel(text, JLabel.CENTER);
        label.setFont(FontManager.getRunescapeSmallFont());
        label.setForeground(color);
        return label;
    }

    static String wrapped(String text) {
        return "<html><body style='width:" + UiConstants.CARD_TEXT_WIDTH_PX + "px'>" + escape(text) + "</body></html>";
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Value
    private static class Snapshot {
        List<Tile> tiles;
        long loadedAt;
    }
}
