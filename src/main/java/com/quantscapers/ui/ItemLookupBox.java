package com.quantscapers.ui;

import com.quantscapers.QSColors;
import com.quantscapers.QuantScapersPlugin;
import java.awt.Dimension;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.FontManager;

final class ItemLookupBox extends JPanel {
    private static final int MAX_RESULTS = 12;
    private final QuantScapersPlugin plugin;
    private final BiConsumer<Integer, String> inspect;
    private final JTextField query = new JTextField();
    private final JPanel results = new JPanel();

    ItemLookupBox(QuantScapersPlugin plugin, Runnable back, BiConsumer<Integer, String> inspect) {
        this.plugin = plugin;
        this.inspect = inspect;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        setAlignmentX(LEFT_ALIGNMENT);
        add(HeatmapBox.button("‹ Overview", back));
        add(Box.createVerticalStrut(8));
        JLabel title = new JLabel("FIND AN ITEM");
        title.setFont(FontManager.getRunescapeBoldFont());
        title.setForeground(QSColors.VIOLET_400);
        add(title);
        add(Box.createVerticalStrut(5));

        JLabel label = HeatmapBox.label("Search by GE item name", QSColors.SLATE_400);
        label.setLabelFor(query);
        add(label);
        query.setAlignmentX(LEFT_ALIGNMENT);
        query.setFont(FontManager.getRunescapeSmallFont());
        query.setBackground(QSColors.BG_DEEP);
        query.setForeground(QSColors.SLATE_200);
        query.setCaretColor(QSColors.SLATE_200);
        query.setBorder(BorderFactory.createLineBorder(QSColors.BORDER));
        query.addActionListener(e -> {
            if (results.getComponentCount() > 0 && results.getComponent(0) instanceof JButton) {
                ((JButton) results.getComponent(0)).doClick();
            }
        });
        query.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
        query.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { refresh(); }
            @Override public void removeUpdate(DocumentEvent e) { refresh(); }
            @Override public void changedUpdate(DocumentEvent e) { refresh(); }
        });
        add(query);
        add(Box.createVerticalStrut(6));
        results.setLayout(new BoxLayout(results, BoxLayout.Y_AXIS));
        results.setOpaque(false);
        results.setAlignmentX(LEFT_ALIGNMENT);
        add(results);
    }

    void focusSearch() {
        if (query.isEnabled()) query.requestFocusInWindow();
    }

    void refresh() {
        results.removeAll();
        boolean allowed = plugin.getConfig().enableWikiMarketData();
        Map<Integer, String> names = allowed ? plugin.getItemNames() : Map.of();
        query.setEnabled(!names.isEmpty());
        if (!allowed) {
            results.add(HeatmapBox.label("Enable Wiki market data to look up GE items.", QSColors.SLATE_400));
            results.add(HeatmapBox.button("Open plugin settings", plugin::openSettings));
        } else if (names.isEmpty()) {
            results.add(HeatmapBox.label("Waiting for the Wiki item catalog…", QSColors.SLATE_400));
        } else if (!query.getText().isBlank()) {
            showMatches(names, query.getText().strip().toLowerCase(Locale.ROOT));
        }
        results.revalidate();
        results.repaint();
    }

    private void showMatches(Map<Integer, String> names, String search) {
        List<Map.Entry<Integer, String>> matches = names.entrySet().stream()
            .filter(entry -> entry.getValue().toLowerCase(Locale.ROOT).contains(search))
            .sorted(Comparator.comparingInt((Map.Entry<Integer, String> entry) -> rank(entry.getValue(), search))
                .thenComparing(Map.Entry::getValue, String.CASE_INSENSITIVE_ORDER).thenComparingInt(Map.Entry::getKey))
            .limit(MAX_RESULTS + 1L).collect(Collectors.toList());
        if (matches.isEmpty()) results.add(HeatmapBox.label("No matching GE items.", QSColors.SLATE_400));
        for (Map.Entry<Integer, String> match : matches.subList(0, Math.min(MAX_RESULTS, matches.size()))) {
            JButton item = HeatmapBox.button(HeatmapBox.wrapped(match.getValue()),
                () -> inspect.accept(match.getKey(), match.getValue()));
            item.getAccessibleContext().setAccessibleName(match.getValue());
            results.add(item);
            results.add(Box.createVerticalStrut(3));
        }
        if (matches.size() > MAX_RESULTS) {
            results.add(HeatmapBox.label("Type more of the name to narrow results.", QSColors.SLATE_400));
        }
    }

    private static int rank(String name, String search) {
        String normalized = name.toLowerCase(Locale.ROOT);
        if (normalized.equals(search)) return 0;
        return normalized.startsWith(search) ? 1 : 2;
    }
}
