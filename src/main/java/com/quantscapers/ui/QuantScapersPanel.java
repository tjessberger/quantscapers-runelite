package com.quantscapers.ui;

import com.quantscapers.QSColors;
import com.quantscapers.QuantScapersPlugin;
import com.quantscapers.api.HeatmapClient;
import com.quantscapers.api.MarketResearchClient;
import com.quantscapers.api.MarketResearchClient.Tool;
import com.quantscapers.api.PriceQuote;
import com.quantscapers.engine.AnalyzedItem;
import com.quantscapers.engine.AuditResult;
import com.quantscapers.engine.Constants;
import com.quantscapers.engine.TrackedTrade;
import com.quantscapers.ui.util.AgeLabel;
import com.quantscapers.ui.util.GpFormat;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.ScrollPaneConstants;
import javax.swing.Timer;
import javax.swing.border.LineBorder;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.PluginErrorPanel;
import net.runelite.client.util.LinkBrowser;

/**
 * Root panel with a fixed header, website links, and internal navigation.
 * Overview opens on-demand views for website intelligence.
 */
public class QuantScapersPanel extends PluginPanel {

    private final QuantScapersPlugin plugin;

    private final HeaderBar headerBar;
    private final SiteLinksBar siteLinksBar;
    private final PluginTabBar tabBar;
    private final FilterBar filterBar;
    private final TopPicksBox topPicksBox;
    private final MarketPulseBox marketPulseBox;
    private final VaultBox vaultBox;
    private final HeatmapBox heatmapBox;
    private final MarketResearchBox marketResearchBox;
    private final ItemLookupBox itemLookupBox;
    private final JPanel errorBanner;
    private final JPanel wikiDataNotice;
    private final ScrollableListPanel overviewContainer;
    private final ScrollableListPanel heatmapContainer;
    private final ScrollableListPanel marketResearchContainer;
    private final ScrollableListPanel lookupContainer;
    private final ScrollableListPanel marketDetailsContainer;
    private final ScrollableListPanel itemContainer;
    private final JButton marketDetailsButton;
    private final ScrollableListPanel scannerContainer;
    private final ScrollableListPanel watchlistContainer;
    private final JPanel listContainer;
    private final JPanel allLeadsHeader;
    private final PluginErrorPanel overviewState;
    private final PluginErrorPanel scannerState;
    private final PluginErrorPanel watchlistState;
    private final JScrollPane contentScrollPane;

    private final Set<Integer> expandedIds = new HashSet<>();
    private final Set<Integer> auditingIds = new HashSet<>();
    private final java.util.List<ItemCardBox> liveCards = new java.util.ArrayList<>();

    private Map<Integer, AuditResult> lastAuditCache = new HashMap<>();
    private List<AnalyzedItem> lastDisplay = java.util.Collections.emptyList();
    private List<AnalyzedItem> lastTopPicks = java.util.Collections.emptyList();
    private List<AnalyzedItem> lastMarket = java.util.Collections.emptyList();
    private List<TrackedTrade> lastVault = java.util.Collections.emptyList();
    private Map<Integer, PriceQuote> lastVaultLive = new HashMap<>();
    private int lastTotalMatched = 0;
    private boolean gateShown = false;

    private Timer countdownTimer;
    private int countdown = Constants.HEARTBEAT_SECONDS;
    private Integer inspectedItemId;
    private HeatmapClient.Tile inspectedTile;
    private String inspectedName;
    private java.awt.Component inspectionSource;
    private ItemCardBox inspectedCard;
    private boolean inspectionExpanded;

    public QuantScapersPanel(QuantScapersPlugin plugin, HeatmapClient heatmapClient, MarketResearchClient researchClient) {
        super(false);
        this.plugin = plugin;

        setLayout(new BorderLayout(0, 6));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        headerBar = new HeaderBar();
        siteLinksBar = new SiteLinksBar();
        tabBar = new PluginTabBar(this::showTab);
        filterBar = new FilterBar(plugin);
        topPicksBox = new TopPicksBox(plugin);
        topPicksBox.addPropertyChangeListener("auditComplete", e -> refreshAuditsAndRerender());
        marketPulseBox = new MarketPulseBox(this::openInScanner);

        vaultBox = new VaultBox(plugin);
        vaultBox.addPropertyChangeListener("untrack", e -> plugin.untrack((Integer) e.getNewValue()));
        vaultBox.addPropertyChangeListener("auditComplete", e -> refreshAuditsAndRerender());
        heatmapBox = new HeatmapBox(plugin, heatmapClient, () -> showTab(PluginTabBar.Tab.OVERVIEW), this::openHeatmapItem);
        marketResearchBox = new MarketResearchBox(plugin, researchClient, () -> showTab(PluginTabBar.Tab.OVERVIEW), this::openMappedItem);
        itemLookupBox = new ItemLookupBox(plugin, () -> showTab(PluginTabBar.Tab.OVERVIEW), this::openMappedItem);

        errorBanner = buildErrorBanner();
        errorBanner.setVisible(false);
        wikiDataNotice = buildWikiDataNotice();

        overviewContainer = contentPanel();
        heatmapContainer = contentPanel();
        heatmapContainer.add(heatmapBox);
        marketResearchContainer = contentPanel();
        marketResearchContainer.add(marketResearchBox);
        lookupContainer = contentPanel();
        lookupContainer.add(itemLookupBox);
        marketDetailsContainer = contentPanel();
        marketDetailsContainer.add(HeatmapBox.button("‹ Overview", () -> showTab(PluginTabBar.Tab.OVERVIEW)));
        marketDetailsContainer.add(Box.createVerticalStrut(8));
        marketDetailsContainer.add(marketPulseBox.detailsPanel());
        marketDetailsContainer.add(topPicksBox);
        itemContainer = contentPanel();
        scannerContainer = contentPanel();
        watchlistContainer = contentPanel();
        listContainer = contentPanel();
        allLeadsHeader = buildAllLeadsHeader();

        overviewState = statePanel();
        scannerState = statePanel();
        watchlistState = statePanel();
        overviewState.setContent("Market Intelligence", "Loading market data...");
        scannerState.setContent("QUANTSCAPERS", "Loading market data...");
        watchlistState.setContent("WATCHLIST", "Track an item in Scanner to see it here.");

        marketDetailsButton = HeatmapBox.button("Market details",
            () -> showContent(marketDetailsContainer));
        marketDetailsButton.setToolTipText("Market filters, movers, and trade candidates");
        marketDetailsButton.setVisible(false);
        overviewContainer.add(marketPulseBox);
        overviewContainer.add(overviewState);
        overviewContainer.add(marketDetailsButton);
        overviewContainer.add(Box.createVerticalStrut(6));
        overviewContainer.add(HeatmapBox.button("Find an item", this::showLookup));
        overviewContainer.add(Box.createVerticalStrut(8));
        overviewContainer.add(buildTools());

        scannerContainer.add(filterBar);
        scannerContainer.add(Box.createVerticalStrut(4));
        scannerContainer.add(listContainer);
        // BoxLayout positions siblings around their alignment points. FilterBar's
        // default center alignment previously pushed the left-aligned card list
        // halfway across the panel even though both components allowed full width.
        alignLeft(scannerContainer);

        watchlistContainer.add(vaultBox);
        watchlistContainer.add(watchlistState);
        alignLeft(watchlistContainer);

        JPanel north = new JPanel();
        north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
        north.setOpaque(false);
        north.add(headerBar);
        north.add(siteLinksBar);
        north.add(tabBar);
        north.add(wikiDataNotice);
        north.add(errorBanner);
        alignLeft(north);

        contentScrollPane = new JScrollPane(overviewContainer);
        contentScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        contentScrollPane.setBorder(BorderFactory.createEmptyBorder());
        contentScrollPane.getVerticalScrollBar().setUnitIncrement(16);
        contentScrollPane.setOpaque(false);
        contentScrollPane.getViewport().setOpaque(false);

        add(north, BorderLayout.NORTH);
        add(contentScrollPane, BorderLayout.CENTER);
        refreshWikiDataNotice();
    }

    @Override
    public void onActivate() {
        countdown = Constants.HEARTBEAT_SECONDS;
        headerBar.setCountdown(countdown);
        if (countdownTimer == null) {
            countdownTimer = new Timer(1000, e -> tickCountdown());
        }
        countdownTimer.start();
        refreshWikiDataNotice();
        heatmapBox.setActive(contentScrollPane.getViewport().getView() == heatmapContainer);
        marketResearchBox.setActive(contentScrollPane.getViewport().getView() == marketResearchContainer);
        plugin.requestImmediateRefresh();
    }

    @Override
    public void onDeactivate() {
        heatmapBox.setActive(false);
        marketResearchBox.setActive(false);
        if (countdownTimer != null) {
            countdownTimer.stop();
        }
    }

    /** Called by the plugin on shutDown() so the 1s timer doesn't keep firing on an orphaned panel. */
    public void shutdown() {
        onDeactivate();
    }

    private void tickCountdown() {
        countdown = countdown <= 1 ? Constants.HEARTBEAT_SECONDS : countdown - 1;
        headerBar.setCountdown(countdown);
        long now = System.currentTimeMillis();
        for (ItemCardBox card : liveCards) {
            card.refreshAges(now);
        }
        if (inspectedCard != null) inspectedCard.refreshAges(now);
    }

    private void showTab(PluginTabBar.Tab tab) {
        tabBar.setSelected(tab);
        showContent(tab == PluginTabBar.Tab.OVERVIEW ? overviewContainer
            : tab == PluginTabBar.Tab.SCANNER ? scannerContainer : watchlistContainer);
    }

    private void showContent(JPanel content) {
        if (content != heatmapContainer) heatmapBox.setActive(false);
        if (content != marketResearchContainer) marketResearchBox.setActive(false);
        if (contentScrollPane.getViewport().getView() == itemContainer && content != itemContainer) {
            itemContainer.removeAll();
            inspectedTile = null;
            inspectedItemId = null;
            inspectedCard = null;
            inspectedName = null;
            inspectionSource = null;
        }
        contentScrollPane.setViewportView(content);
        refreshWikiDataNotice();
        contentScrollPane.getViewport().setViewPosition(new java.awt.Point(0, 0));
        revalidate();
        repaint();
    }

    private void showHeatmap() {
        showContent(heatmapContainer);
        heatmapBox.setActive(true);
    }

    private void showMarketResearch(Tool tool) {
        showContent(marketResearchContainer);
        marketResearchBox.open(tool);
    }

    private void showLookup() {
        tabBar.setSelected(PluginTabBar.Tab.OVERVIEW);
        itemLookupBox.refresh();
        showContent(lookupContainer);
        itemLookupBox.focusSearch();
    }

    private JPanel buildTools() {
        JLabel title = new JLabel("RESEARCH TOOLS");
        title.setFont(FontManager.getRunescapeBoldFont());
        title.setForeground(QSColors.VIOLET_400);
        JPanel grid = new JPanel(new GridLayout(0, 2, 4, 4));
        grid.setOpaque(false);
        grid.add(toolButton("Heatmap", "Gear price moves", this::showHeatmap));
        grid.add(toolButton("This week", "7-day breadth", () -> showMarketResearch(Tool.WEEK)));
        grid.add(toolButton("Sector rotation", "Sector momentum", () -> showMarketResearch(Tool.ROTATION)));
        grid.add(toolButton("Web indices ↗", "Item baskets",
            () -> LinkBrowser.browse("https://quantscapers.com/market/indices")));
        JPanel tools = new JPanel(new BorderLayout(0, 4));
        tools.setOpaque(false);
        tools.setAlignmentX(LEFT_ALIGNMENT);
        tools.add(title, BorderLayout.NORTH);
        tools.add(grid, BorderLayout.CENTER);
        tools.setMaximumSize(new Dimension(Integer.MAX_VALUE, tools.getPreferredSize().height));
        return tools;
    }

    private static JButton toolButton(String text, String purpose, Runnable action) {
        JButton button = HeatmapBox.button(text, action);
        button.setText("<html><b>" + text + "</b><br><font color='#cbd5e1'>" + purpose.replace("&", "&amp;") + "</font></html>");
        button.setHorizontalAlignment(JButton.LEFT);
        button.getAccessibleContext().setAccessibleName(text);
        button.getAccessibleContext().setAccessibleDescription(purpose);
        return button;
    }

    private void refreshMarketDetailsAvailability() {
        boolean available = marketPulseBox.isVisible();
        marketDetailsButton.setVisible(available);
        if (!available && contentScrollPane.getViewport().getView() == marketDetailsContainer) {
            showTab(PluginTabBar.Tab.OVERVIEW);
        }
    }

    public void refreshHeatmapConsent() {
        heatmapBox.consentChanged();
        if (inspectedTile != null && !plugin.getConfig().enableHeatmapData()) {
            inspectedTile = null;
            renderInspection();
            itemContainer.revalidate();
            itemContainer.repaint();
        }
    }

    public void refreshMarketResearchConsent() {
        marketResearchBox.consentChanged();
    }

    private void openHeatmapItem(HeatmapClient.Tile tile) {
        inspectItem(tile.getId(), null, tile);
    }

    /** Sends an Overview insight into the execution-oriented Scanner without fetching again. */
    private void openInScanner(AnalyzedItem item) {
        openMappedItem(item.getId(), item.getName());
    }

    private void openMappedItem(Integer id, String name) {
        inspectItem(id, name, null);
    }

    private void inspectItem(Integer id, String name, HeatmapClient.Tile tile) {
        inspectedItemId = id;
        inspectedName = name;
        inspectedTile = tile;
        inspectionSource = contentScrollPane.getViewport().getView();
        inspectionExpanded = true;
        tabBar.setSelected(PluginTabBar.Tab.SCANNER);
        renderInspection();
        showContent(itemContainer);
    }

    private void renderInspection() {
        itemContainer.removeAll();
        inspectedCard = null;
        if (inspectionSource == lookupContainer) {
            itemContainer.add(HeatmapBox.button("‹ Find an item", this::showLookup));
        } else if (inspectionSource == marketResearchContainer) {
            itemContainer.add(HeatmapBox.button("‹ Sector rotation", () -> {
                tabBar.setSelected(PluginTabBar.Tab.OVERVIEW);
                showMarketResearch(Tool.ROTATION);
            }));
        } else {
            itemContainer.add(HeatmapBox.button("‹ Scanner", () -> showTab(PluginTabBar.Tab.SCANNER)));
        }
        itemContainer.add(Box.createVerticalStrut(8));

        boolean wikiEnabled = plugin.getConfig().enableWikiMarketData();
        AnalyzedItem item = wikiEnabled && !gateShown && inspectedItemId != null ? lastMarket.stream()
            .filter(candidate -> candidate.getId() == inspectedItemId).findFirst().orElse(null) : null;
        if (item == null) {
            renderMissingInspection(wikiEnabled);
            return;
        }

        if (inspectionSource == lookupContainer) {
            itemContainer.add(HeatmapBox.label(item.getName(), QSColors.VIOLET_400));
            addInstantQuotes(plugin.getLatestQuote(item.getId()));
            itemContainer.add(Box.createVerticalStrut(8));
        }
        String reason = plugin.scannerExclusion(item);
        if (reason != null) {
            itemContainer.add(HeatmapBox.label(reason, QSColors.AMBER_400));
            itemContainer.add(Box.createVerticalStrut(6));
        }
        boolean tracked = lastVault.stream().anyMatch(t -> t.getId() == item.getId());
        inspectedCard = createItemCard(item, inspectionExpanded, tracked, expanded -> inspectionExpanded = expanded);
        itemContainer.add(inspectedCard);
    }

    private void renderMissingInspection(boolean wikiEnabled) {
        if (inspectedTile != null) {
            itemContainer.add(HeatmapBox.label(inspectedTile.getName(), QSColors.SLATE_200));
            itemContainer.add(HeatmapBox.label(HeatmapBox.quoteText(inspectedTile), QSColors.SLATE_400));
            itemContainer.add(Box.createVerticalStrut(6));
        } else if (inspectedName != null) {
            itemContainer.add(HeatmapBox.label(inspectedName, QSColors.SLATE_200));
        }
        if (inspectedItemId == null) {
            itemContainer.add(HeatmapBox.label("This Heatmap tile has no individual GE listing.", QSColors.SLATE_400));
        } else if (!wikiEnabled) {
            itemContainer.add(HeatmapBox.label("Enable Wiki market data to inspect and track individual GE items.", QSColors.SLATE_400));
            itemContainer.add(HeatmapBox.button("Open plugin settings", plugin::openSettings));
        } else {
            renderRawQuote();
        }
    }

    private void renderRawQuote() {
        String name = plugin.getItemNames().get(inspectedItemId);
        if (name == null || gateShown) {
            itemContainer.add(HeatmapBox.label("Waiting for a Wiki snapshot for this item.", QSColors.SLATE_400));
            return;
        }
        addInstantQuotes(plugin.getLatestQuote(inspectedItemId));
        int id = inspectedItemId;
        boolean tracked = lastVault.stream().anyMatch(t -> t.getId() == id);
        itemContainer.add(Box.createVerticalStrut(5));
        itemContainer.add(HeatmapBox.button(tracked ? "★ Untrack" : "☆ Track", () -> plugin.toggleTrack(id, name)));
    }

    private void addInstantQuotes(PriceQuote quote) {
        addQuote("Instant buy", quote == null ? null : quote.getHigh(), quote == null ? null : quote.getHighTime());
        addQuote("Instant sell", quote == null ? null : quote.getLow(), quote == null ? null : quote.getLowTime());
    }

    private void addQuote(String label, Long price, Long time) {
        boolean available = price != null && price > 0;
        itemContainer.add(Box.createVerticalStrut(4));
        itemContainer.add(HeatmapBox.label(label + (available ? " · " + GpFormat.withCommas(price) + " GP" : " · no quote"),
            QSColors.SLATE_200));
        if (available && time != null && time > 0) {
            AgeLabel age = new AgeLabel(" ago");
            age.setUnixSec(time);
            age.refresh(System.currentTimeMillis());
            itemContainer.add(age);
        } else if (available) {
            itemContainer.add(HeatmapBox.label("Quote age unavailable", QSColors.SLATE_400));
        }
    }

    /** Called on the EDT by the plugin after every successful analysis tick. */
    public void render(List<AnalyzedItem> display, List<AnalyzedItem> topPicks, List<AnalyzedItem> market,
                        Map<Integer, AuditResult> auditCache, List<TrackedTrade> vault,
                        Map<Integer, PriceQuote> vaultLive, int totalMatched,
                        int suppressedCount, boolean showSuppressed, boolean syncOk) {
        gateShown = false;
        countdown = Constants.HEARTBEAT_SECONDS;
        headerBar.setCountdown(countdown);
        filterBar.setVisible(true);
        filterBar.syncFromConfig();
        lastDisplay = display;
        lastTopPicks = topPicks;
        lastMarket = market;
        lastAuditCache = auditCache;
        lastVault = vault;
        lastVaultLive = vaultLive;
        lastTotalMatched = totalMatched;
        marketPulseBox.update(market);
        filterBar.setSuppressedInfo(suppressedCount, showSuppressed);
        errorBanner.setVisible(!syncOk);
        refreshWikiDataNotice();
        rerenderFromCache();
    }

    public void showSyncError() {
        errorBanner.setVisible(true);
    }

    /** Called when Wiki market data is disabled; no API request has occurred. */
    public void showWikiDataGate() {
        if (gateShown) {
            return;
        }
        gateShown = true;
        filterBar.setVisible(false);
        marketPulseBox.update(java.util.Collections.emptyList());
        topPicksBox.setVisible(false);
        refreshMarketDetailsAvailability();
        vaultBox.setVisible(false);
        errorBanner.setVisible(false);
        refreshWikiDataNotice();

        overviewState.setContent("Market Intelligence", "Enable Wiki market data in settings to see market direction.");
        overviewState.setVisible(true);
        scannerState.setContent("Wiki market data is off", "Open plugin settings to load market data.");
        listContainer.removeAll();
        listContainer.add(scannerState);
        watchlistState.setContent("Wiki market data is off", "Open plugin settings to refresh tracked prices.");
        watchlistState.setVisible(true);
        tabBar.setWatchlistCount(0);
        if (contentScrollPane.getViewport().getView() == itemContainer) renderInspection();
        if (contentScrollPane.getViewport().getView() == lookupContainer) itemLookupBox.refresh();
        revalidate();
        repaint();
    }

    private void rerenderFromCache() {
        java.awt.Component renderedView = contentScrollPane.getViewport().getView();
        int scroll = contentScrollPane.getViewport().getViewPosition().y;

        filterBar.setLeadsCount(lastTotalMatched);
        topPicksBox.update(lastTopPicks, lastAuditCache);
        vaultBox.update(lastVault, lastVaultLive, lastAuditCache, analyzedById(lastMarket));
        refreshMarketDetailsAvailability();
        overviewState.setVisible(!marketPulseBox.isVisible());
        if (overviewState.isVisible()) {
            overviewState.setContent("No market data yet", "Market Intelligence appears after a successful refresh.");
        }
        watchlistState.setVisible(lastVault.isEmpty());
        if (watchlistState.isVisible()) {
            watchlistState.setContent("WATCHLIST", "Track an item in Scanner to see it here.");
        }
        tabBar.setWatchlistCount(lastVault.size());

        renderScannerList();
        if (renderedView == itemContainer) renderInspection();
        if (renderedView == lookupContainer) itemLookupBox.refresh();
        revalidate();
        repaint();

        if (renderedView == scannerContainer || renderedView == itemContainer || renderedView == watchlistContainer) {
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (contentScrollPane.getViewport().getView() != renderedView) return;
                contentScrollPane.getViewport().setViewPosition(new java.awt.Point(0, Math.min(scroll,
                    Math.max(0, renderedView.getHeight() - contentScrollPane.getViewport().getHeight()))));
            });
        }
    }

    private void renderScannerList() {
        Set<Integer> trackedIds = new HashSet<>();
        for (TrackedTrade t : lastVault) {
            trackedIds.add(t.getId());
        }

        listContainer.removeAll();
        liveCards.clear();
        if (lastDisplay.isEmpty()) {
            scannerState.setContent("No matching items", "Try lower budget, profit, ROI, or fill-time filters.");
            listContainer.add(scannerState);
            return;
        }

        listContainer.add(allLeadsHeader);
        listContainer.add(Box.createVerticalStrut(4));
        for (AnalyzedItem item : lastDisplay) {
            boolean expanded = expandedIds.contains(item.getId());
            boolean tracked = trackedIds.contains(item.getId());
            ItemCardBox card = createItemCard(item, expanded, tracked, isExpanded -> {
                if (isExpanded) expandedIds.add(item.getId());
                else expandedIds.remove(item.getId());
            });
            liveCards.add(card);
            listContainer.add(card);
            listContainer.add(Box.createVerticalStrut(6));
        }
    }

    private ItemCardBox createItemCard(AnalyzedItem item, boolean expanded, boolean tracked,
                                       java.util.function.Consumer<Boolean> onExpand) {
        ItemCardBox card = new ItemCardBox(plugin, item, lastAuditCache.get(item.getId()),
            expanded, auditingIds.contains(item.getId()), tracked, onExpand);
        card.addPropertyChangeListener("auditStarted", e -> {
            auditingIds.add(item.getId());
            rerenderFromCache();
        });
        card.addPropertyChangeListener("auditComplete", e -> {
            auditingIds.remove(item.getId());
            refreshAuditsAndRerender();
        });
        card.addPropertyChangeListener("trackToggled", e -> plugin.toggleTrack(item));
        return card;
    }

    private static Map<Integer, AnalyzedItem> analyzedById(List<AnalyzedItem> market) {
        Map<Integer, AnalyzedItem> byId = new HashMap<>();
        for (AnalyzedItem item : market) {
            byId.put(item.getId(), item);
        }
        return byId;
    }

    private void refreshAuditsAndRerender() {
        lastAuditCache = plugin.getAuditCacheSnapshot();
        if (!gateShown) rerenderFromCache();
    }

    private void refreshWikiDataNotice() {
        java.awt.Component view = contentScrollPane.getViewport().getView();
        wikiDataNotice.setVisible(view != heatmapContainer && view != marketResearchContainer && view != itemContainer
            && view != lookupContainer
            && !plugin.getConfig().enableWikiMarketData());
    }

    private JPanel buildWikiDataNotice() {
        JPanel banner = new JPanel(new BorderLayout(4, 0));
        banner.setBackground(new java.awt.Color(0xf5, 0x9e, 0x0b, 25));
        banner.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));

        JLabel prompt = new JLabel("Wiki prices off");
        prompt.setForeground(QSColors.AMBER_400);
        prompt.setFont(FontManager.getRunescapeSmallFont());

        JPanel actions = new JPanel(new GridLayout(1, 2, 4, 0));
        actions.setOpaque(false);
        actions.add(HeatmapBox.button("Settings", plugin::openSettings));
        actions.add(HeatmapBox.button("Why?", () -> showWhyPopover(actions)));
        banner.add(prompt, BorderLayout.CENTER);
        banner.add(actions, BorderLayout.EAST);
        return banner;
    }

    private void showWhyPopover(JComponent anchor) {
        JLabel content = new JLabel("<html><body style='width:190px'>When you enable this option, "
            + "QuantScapers requests market snapshots from the OSRS Wiki Prices API. The Wiki receives "
            + "your IP address as part of the normal HTTP request.<br><br>QuantScapers does not send "
            + "RuneScape account details, player data, Grand Exchange offers, or telemetry. Requests use "
            + "the project issue tracker as the contact route. We do not ask for your email.</body></html>");
        content.setForeground(QSColors.SLATE_200);
        content.setFont(FontManager.getRunescapeSmallFont());
        content.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(QSColors.BG_DEEP);
        wrapper.setBorder(new LineBorder(QSColors.BORDER_AMBER, 1, true));
        wrapper.add(content, BorderLayout.CENTER);

        JPopupMenu popup = new JPopupMenu();
        popup.setBorder(BorderFactory.createEmptyBorder());
        popup.setBackground(QSColors.BG_DEEP);
        popup.add(wrapper);
        popup.show(anchor, 0, anchor.getHeight() + 2);
    }

    private JPanel buildAllLeadsHeader() {
        JLabel title = new JLabel("MATCHING ITEMS");
        title.setFont(FontManager.getRunescapeBoldFont());
        title.setForeground(QSColors.AMBER_400);
        JLabel subtitle = new JLabel("Items that match your filters");
        subtitle.setFont(FontManager.getRunescapeSmallFont());
        subtitle.setForeground(QSColors.SLATE_500);

        JPanel headerText = new JPanel();
        headerText.setLayout(new BoxLayout(headerText, BoxLayout.Y_AXIS));
        headerText.setOpaque(false);
        headerText.add(title);
        headerText.add(subtitle);

        JPanel accent = new JPanel();
        accent.setBackground(QSColors.AMBER_500);
        accent.setPreferredSize(new Dimension(3, 1));

        JPanel bar = new JPanel(new BorderLayout(6, 0));
        bar.setOpaque(false);
        bar.setAlignmentX(LEFT_ALIGNMENT);
        bar.add(accent, BorderLayout.WEST);
        bar.add(headerText, BorderLayout.CENTER);
        return bar;
    }

    private JPanel buildErrorBanner() {
        JPanel banner = new JPanel(new BorderLayout());
        banner.setBackground(new java.awt.Color(0xef, 0x44, 0x44, 25));
        banner.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        JLabel label = new JLabel("Market data could not load. Retrying soon.");
        label.setForeground(QSColors.RED_400);
        label.setFont(FontManager.getRunescapeSmallFont());
        banner.add(label, BorderLayout.CENTER);
        return banner;
    }

    private static ScrollableListPanel contentPanel() {
        ScrollableListPanel panel = new ScrollableListPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
        panel.setAlignmentX(LEFT_ALIGNMENT);
        return panel;
    }

    private static PluginErrorPanel statePanel() {
        PluginErrorPanel panel = new PluginErrorPanel();
        panel.setAlignmentX(LEFT_ALIGNMENT);
        return panel;
    }

    private static void alignLeft(JPanel panel) {
        for (java.awt.Component component : panel.getComponents()) {
            if (component instanceof JComponent) {
                ((JComponent) component).setAlignmentX(LEFT_ALIGNMENT);
            }
        }
    }

    private static final class ScrollableListPanel extends JPanel implements Scrollable {
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) { return visibleRect.height; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
