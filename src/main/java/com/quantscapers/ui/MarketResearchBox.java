package com.quantscapers.ui;

import com.quantscapers.QSColors;
import com.quantscapers.QuantScapersPlugin;
import com.quantscapers.api.MarketResearchClient;
import com.quantscapers.api.MarketResearchClient.Member;
import com.quantscapers.api.MarketResearchClient.Quadrant;
import com.quantscapers.api.MarketResearchClient.Rotation;
import com.quantscapers.api.MarketResearchClient.Sector;
import com.quantscapers.api.MarketResearchClient.Tool;
import com.quantscapers.api.MarketResearchClient.Week;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.io.IOException;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.border.LineBorder;
import lombok.Value;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.LinkBrowser;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Response;

/** On-demand website intelligence, using Overview's sidebar navigation. */
final class MarketResearchBox extends JPanel {
    private static final long CACHE_MS = 3_600_000;
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("MMM d, HH:mm 'UTC'", Locale.US)
        .withZone(ZoneOffset.UTC);
    private static final List<Quadrant> QUADRANTS = List.of(Quadrant.Improving, Quadrant.Leading,
        Quadrant.Lagging, Quadrant.Weakening);

    private final QuantScapersPlugin plugin;
    private final MarketResearchClient client;
    private final Runnable back;
    private final BiConsumer<Integer, String> inspect;
    private final Map<Tool, Snapshot> cache = new EnumMap<>(Tool.class);
    private Tool tool = Tool.WEEK;
    private Quadrant selected = Quadrant.Leading;
    private Call pending;
    private boolean active;
    private boolean failed;
    private String expandedSector;

    MarketResearchBox(QuantScapersPlugin plugin, MarketResearchClient client, Runnable back, BiConsumer<Integer, String> inspect) {
        this.plugin = plugin;
        this.client = client;
        this.back = back;
        this.inspect = inspect;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        setAlignmentX(LEFT_ALIGNMENT);
    }

    void open(Tool tool) {
        cancel();
        if (this.tool != tool) expandedSector = null;
        this.tool = tool;
        setActive(true);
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
            expandedSector = null;
        }
        if (active) load();
    }

    private boolean enabled() {
        return plugin.getConfig().enableMarketResearchData();
    }

    private void cancel() {
        if (pending == null) return;
        pending.cancel();
        pending = null;
    }

    private void load() {
        if (pending != null || !active) return;
        failed = false;
        if (enabled()) {
            if (expired(tool)) request(tool);
            else if (tool == Tool.ROTATION && expandedSector != null && expired(Tool.WEEK)) request(Tool.WEEK);
        }
        render();
    }

    private boolean expired(Tool target) {
        Snapshot cached = cache.get(target);
        return cached == null || System.currentTimeMillis() - cached.loadedAt >= CACHE_MS;
    }

    private void request(Tool requested) {
        pending = client.request(requested);
        pending.enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException e) { complete(call, requested, null); }

            @Override public void onResponse(Call call, Response response) {
                try (Response closeable = response) {
                    long now = System.currentTimeMillis();
                    Snapshot snapshot = requested == Tool.WEEK ? new Snapshot(client.readWeek(closeable), null, now)
                        : new Snapshot(null, client.readRotation(closeable), now);
                    complete(call, requested, snapshot);
                } catch (IOException e) {
                    complete(call, requested, null);
                }
            }
        });
    }

    private void complete(Call call, Tool requested, Snapshot snapshot) {
        SwingUtilities.invokeLater(() -> {
            if (pending != call) return;
            pending = null;
            if (enabled() && snapshot != null) cache.put(requested, snapshot);
            failed = snapshot == null;
            if (snapshot != null && requested == Tool.ROTATION && expandedSector != null) load();
            else render();
        });
    }

    private void render() {
        removeAll();
        JPanel links = grid(1, 2);
        links.add(HeatmapBox.button("‹ Overview", back));
        Tool displayed = tool;
        links.add(HeatmapBox.button("On the web ↗", () -> LinkBrowser.browse(displayed.page)));
        add(links);
        add(Box.createVerticalStrut(8));
        add(heading(tool.title.toUpperCase(Locale.ROOT), QSColors.VIOLET_400));
        if (enabled()) renderSnapshot(cache.get(tool));
        else {
            add(HeatmapBox.label("Enable Market Intelligence data in settings to load this tool.", QSColors.SLATE_400));
            add(HeatmapBox.button("Open plugin settings", plugin::openSettings));
        }
        revalidate();
        repaint();
    }

    private void renderSnapshot(Snapshot snapshot) {
        if (pending != null) add(HeatmapBox.label("Loading snapshot…", QSColors.SLATE_400));
        if (failed) {
            String message = snapshot == null ? "Data unavailable." : "Refresh failed. Showing the cached snapshot.";
            add(HeatmapBox.label(message, QSColors.AMBER_400));
            add(HeatmapBox.button("Retry", this::load));
        }
        if (snapshot == null) return;
        if (tool == Tool.WEEK) renderWeek(snapshot.week);
        else renderRotation(snapshot.rotation);
    }

    private void renderWeek(Week week) {
        add(HeatmapBox.label("7-day breadth · " + UTC.format(week.getGeneratedAt()), QSColors.SLATE_400));
        if (week.total() == 0) {
            add(HeatmapBox.label("No items passed the website’s market filters.", QSColors.SLATE_400));
            return;
        }
        double fallingShare = week.getFalling() / (double) week.total();
        add(Box.createVerticalStrut(5));
        add(heading(weekVerdict(week.getMedian(), fallingShare), QSColors.SLATE_200));
        add(Box.createVerticalStrut(4));
        JPanel stats = grid(1, 2);
        stats.add(stat(String.format(Locale.ROOT, "%+.1f%%", week.getMedian()), "Median move", QSColors.SLATE_200));
        stats.add(stat(String.format(Locale.ROOT, "%.1f%%", fallingShare * 100), "Items fell", QSColors.RED_400));
        add(stats);
        add(Box.createVerticalStrut(5));
        JPanel breadth = grid(1, 3);
        breadth.add(stat(Integer.toString(week.getRising()), "Rising", QSColors.EMERALD_400));
        breadth.add(stat(Integer.toString(week.getFlat()), "Flat", QSColors.SLATE_400));
        breadth.add(stat(Integer.toString(week.getFalling()), "Falling", QSColors.RED_400));
        add(breadth);
        add(Box.createVerticalStrut(5));
        add(HeatmapBox.label(String.format(Locale.US, "%,d items passed the price and trading filters.", week.total()),
            QSColors.SLATE_400));
    }

    private static String weekVerdict(double median, double fallingShare) {
        if (fallingShare >= 0.7 && median <= -5) return "Prices broadly fell";
        if (fallingShare <= 0.3 && median >= 5) return "Prices broadly rose";
        return "Mixed week";
    }

    private void renderRotation(Rotation rotation) {
        add(HeatmapBox.label(rotation.getAsOf() + " UTC · vs " + rotation.getBenchmark(), QSColors.SLATE_400));
        add(Box.createVerticalStrut(5));
        Map<Quadrant, List<Sector>> sectors = rotation.getSectors().stream().collect(Collectors.groupingBy(Sector::getQuadrant));
        if (!QUADRANTS.contains(selected) && !sectors.containsKey(selected)) selected = Quadrant.Leading;
        JPanel details = new JPanel();
        details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
        details.setOpaque(false);
        details.setAlignmentX(LEFT_ALIGNMENT);
        ButtonGroup selection = new ButtonGroup();
        JPanel quadrants = grid(2, 2);
        for (Quadrant quadrant : QUADRANTS) {
            quadrants.add(quadrantButton(quadrant, sectors.getOrDefault(quadrant, List.of()), selection));
        }
        add(quadrants);
        add(Box.createVerticalStrut(4));
        for (Quadrant status : List.of(Quadrant.WARMING_UP, Quadrant.UNAVAILABLE)) {
            if (sectors.containsKey(status)) add(quadrantButton(status, sectors.get(status), selection));
        }
        add(Box.createVerticalStrut(6));
        add(details);
        showSectorGroup(details, selected, sectors.getOrDefault(selected, List.of()));
        add(Box.createVerticalStrut(5));
        add(HeatmapBox.label("RS-Ratio compares 7- and 28-day strength. RS-Momentum shows how the ratio changed over a week. Both center on 100.",
            QSColors.SLATE_400));
    }

    private JToggleButton quadrantButton(Quadrant quadrant, List<Sector> sectors, ButtonGroup selection) {
        Color color = quadrantColor(quadrant);
        JToggleButton button = new JToggleButton(quadrantLabel(quadrant) + "  " + sectors.size());
        button.setFont(FontManager.getRunescapeSmallFont());
        button.setAlignmentX(LEFT_ALIGNMENT);
        button.setForeground(color);
        button.setBackground(QSColors.BG_DEEP);
        button.addItemListener(e -> button.setBorder(quadrantBorder(button.isSelected() ? color : QSColors.BORDER)));
        button.setBorder(quadrantBorder(QSColors.BORDER));
        selection.add(button);
        button.setSelected(selected == quadrant);
        button.addActionListener(e -> {
            selected = quadrant;
            expandedSector = null;
            cancel();
            load();
        });
        return button;
    }

    private static javax.swing.border.Border quadrantBorder(Color color) {
        return BorderFactory.createCompoundBorder(new LineBorder(color), BorderFactory.createEmptyBorder(6, 3, 6, 3));
    }

    private void showSectorGroup(JPanel details, Quadrant quadrant, List<Sector> sectors) {
        details.removeAll();
        details.add(heading(quadrantLabel(quadrant), quadrantColor(quadrant)));
        if (sectors.isEmpty()) details.add(HeatmapBox.label("No sectors in this group.", QSColors.SLATE_400));
        for (Sector sector : sectors) details.add(sectorCard(sector));
        details.revalidate();
        details.repaint();
    }

    private JPanel sectorCard(Sector sector) {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(QSColors.BG_DEEP);
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.setBorder(BorderFactory.createEmptyBorder(3, 5, 3, 5));
        card.add(HeatmapBox.label(sector.getName(), QSColors.SLATE_200));
        if (sector.getRatio() != null) {
            card.add(HeatmapBox.label(String.format(Locale.ROOT, "Ratio %.2f · Momentum %.2f", sector.getRatio(), sector.getMomentum()),
                quadrantColor(sector.getQuadrant())));
        }
        card.add(HeatmapBox.label(sector.getObserved() + "/" + sector.getItems() + " items observed", QSColors.SLATE_400));
        List<Member> members = client.members(sector);
        if (!members.isEmpty()) {
            boolean expanded = sector.getId().equals(expandedSector);
            card.add(HeatmapBox.button(expanded ? "Hide item moves" : "View item moves", () -> {
                expandedSector = expanded ? null : sector.getId();
                if (expanded) cancel();
                load();
            }));
            if (expanded) showSectorMoves(card, members);
        } else {
            card.add(HeatmapBox.label("See the basket on the web.", QSColors.SLATE_400));
        }
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    private void showSectorMoves(JPanel card, List<Member> members) {
        Snapshot weekly = cache.get(Tool.WEEK);
        if (weekly == null) {
            if (pending == null) card.add(HeatmapBox.label("Weekly item moves unavailable.", QSColors.SLATE_400));
            return;
        }
        Week week = weekly.week;
        Map<Integer, Double> moves = week.getItemMoves();
        List<Member> ranked = members.stream().filter(member -> moves.containsKey(member.getId()))
            .sorted(Comparator.<Member>comparingDouble(member -> Math.abs(moves.get(member.getId()))).reversed()
                .thenComparingInt(Member::getId))
            .collect(Collectors.toList());
        card.add(Box.createVerticalStrut(4));
        card.add(HeatmapBox.label("7-day moves · " + ranked.size() + "/" + members.size() + " priced", QSColors.SLATE_400));
        card.add(HeatmapBox.label(UTC.format(week.getGeneratedAt()), QSColors.SLATE_400));
        for (Member member : ranked.subList(0, Math.min(3, ranked.size()))) {
            double change = moves.get(member.getId());
            String title = String.format(Locale.ROOT, "%+.1f%% · %s", change, member.getName());
            JButton item = HeatmapBox.button(HeatmapBox.wrapped(title), () -> inspect.accept(member.getId(), member.getName()));
            item.setForeground(change > 0 ? QSColors.EMERALD_400 : change < 0 ? QSColors.RED_400 : QSColors.SLATE_200);
            item.getAccessibleContext().setAccessibleName(title);
            card.add(item);
        }
        if (ranked.isEmpty()) card.add(HeatmapBox.label("No usable 7-day item prices.", QSColors.SLATE_400));
    }

    private static String quadrantLabel(Quadrant quadrant) {
        if (quadrant == Quadrant.WARMING_UP) return "Warming up";
        if (quadrant == Quadrant.UNAVAILABLE) return "Unavailable";
        return quadrant.name();
    }

    private static Color quadrantColor(Quadrant quadrant) {
        switch (quadrant) {
            case Leading: return QSColors.EMERALD_400;
            case Improving: return QSColors.VIOLET_400;
            case Weakening: return QSColors.AMBER_400;
            case Lagging: return QSColors.RED_400;
            default: return QSColors.SLATE_400;
        }
    }

    private static JPanel grid(int rows, int columns) {
        JPanel panel = new JPanel(new GridLayout(rows, columns, 4, 4));
        panel.setOpaque(false);
        panel.setAlignmentX(LEFT_ALIGNMENT);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, rows * 34));
        return panel;
    }

    private static JPanel stat(String value, String label, Color color) {
        JPanel panel = new JPanel(new GridLayout(2, 1));
        panel.setBackground(QSColors.BG_DEEP);
        JLabel number = heading(value, color);
        number.setHorizontalAlignment(JLabel.CENTER);
        JLabel caption = new JLabel(label, JLabel.CENTER);
        caption.setFont(FontManager.getRunescapeSmallFont());
        caption.setForeground(QSColors.SLATE_400);
        panel.add(number);
        panel.add(caption);
        return panel;
    }

    private static JLabel heading(String text, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(FontManager.getRunescapeBoldFont());
        label.setForeground(color);
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    @Value
    private static class Snapshot {
        Week week;
        Rotation rotation;
        long loadedAt;
    }
}
