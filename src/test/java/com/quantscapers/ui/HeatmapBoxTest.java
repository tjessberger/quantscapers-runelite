package com.quantscapers.ui;

import com.google.gson.Gson;
import com.quantscapers.QuantScapersConfig;
import com.quantscapers.QuantScapersPlugin;
import com.quantscapers.api.HeatmapClient;
import com.quantscapers.api.HeatmapClient.Window;
import com.quantscapers.api.MarketResearchClient;
import com.quantscapers.api.PriceQuote;
import com.quantscapers.engine.AnalyzedItem;
import com.quantscapers.engine.PriceTarget;
import com.quantscapers.engine.TrackedTrade;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.event.ContainerAdapter;
import java.awt.event.ContainerEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.plaf.ButtonUI;
import net.runelite.client.ui.laf.RuneLiteToggleButtonUI;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.Test;
import static org.junit.Assert.*;

public class HeatmapBoxTest {
    @Test
    public void requestsOnlyAfterConsentCachesWindowsAndHandsOffToScanner() throws Exception {
        AtomicBoolean enabled = new AtomicBoolean();
        AtomicBoolean wikiEnabled = new AtomicBoolean();
        AtomicBoolean researchEnabled = new AtomicBoolean();
        AtomicReference<String> scannerSearch = new AtomicReference<>();
        AtomicReference<AnalyzedItem> tracked = new AtomicReference<>();
        AtomicReference<Integer> rawTracked = new AtomicReference<>();
        PriceQuote partialQuote = new PriceQuote();
        partialQuote.setHigh(250L);
        partialQuote.setHighTime(System.currentTimeMillis() / 1000);
        QuantScapersPlugin plugin = new QuantScapersPlugin() {
            private final QuantScapersConfig config = new QuantScapersConfig() {
                @Override public boolean enableHeatmapData() { return enabled.get(); }
                @Override public boolean enableWikiMarketData() { return wikiEnabled.get(); }
                @Override public boolean enableMarketResearchData() { return researchEnabled.get(); }
                @Override public BudgetCap maxBuyPrice() { return BudgetCap.K100; }
                @Override public void setAuditCacheJson(String json) {}
                @Override public void setVaultJson(String json) {}
                @Override public void setVaultCollapsed(boolean collapsed) {}
                @Override public void setSuppressedJson(String json) {}
                @Override public void setCustomPresetsJson(String json) {}
            };
            @Override public QuantScapersConfig getConfig() { return config; }
            @Override public void setSearchTerm(String term) { scannerSearch.set(term); }
            @Override public void toggleTrack(AnalyzedItem item) { tracked.set(item); }
            @Override public void toggleTrack(int id, String name) { rawTracked.set(id); }
            @Override public Map<Integer, String> getItemNames() { return Map.of(2, "Cannonball"); }
            @Override public PriceQuote getLatestQuote(int id) { return id == 2 ? partialQuote : null; }
        };
        List<String> requests = new java.util.concurrent.CopyOnWriteArrayList<>();
        OkHttpClient http = new OkHttpClient.Builder().addInterceptor(chain -> {
            String endpoint = chain.request().url().queryParameter("endpoint");
            if ("history".equals(endpoint)) {
                assertEquals("api.quantscapers.com", chain.request().url().host());
                assertEquals("7d", chain.request().url().queryParameter("window"));
                requests.add(endpoint);
                return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                    .message("OK").body(ResponseBody.create(MediaType.parse("application/json"),
                        "{\"window\":\"7d\",\"generatedAt\":\"2026-12-01T19:00:00Z\",\"movers\":["
                            + "{\"id\":20997,\"startPrice\":1000000000,\"endPrice\":900000000,\"volume\":200,\"changePct\":-10},"
                            + "{\"id\":34717,\"startPrice\":2000000000,\"endPrice\":2300000000,\"volume\":100,\"changePct\":15}]}"))
                    .build();
            }
            if ("rotation".equals(endpoint)) {
                assertEquals("api.quantscapers.com", chain.request().url().host());
                requests.add(endpoint);
                return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                    .message("OK").body(ResponseBody.create(MediaType.parse("application/json"),
                        "{\"asOf\":\"2026-11-30\",\"benchmark\":{\"name\":\"QS Liquid 200\"},\"sectors\":["
                            + "{\"id\":\"megarares\",\"name\":\"Megarares\",\"items\":4,\"observed\":3,\"quadrant\":\"Lagging\",\"ratio\":97.08,\"momentum\":98.21}]}"))
                    .build();
            }
            assertEquals("quantscapers.com", chain.request().url().host());
            String window = chain.request().url().queryParameter("window");
            requests.add(window);
            String csv = "item,item_id,tile_type,price_gp,change_pct,window,volume,hatched,hatch_reason,quote_age_sec\n"
                + "Obligator (uncharged),34717,item,2685000000,-4.17," + window + ",386,true,stale; thin,4000\n"
                + "Toxic blowpipe (empty),12924,item,10000000,3.7," + window + ",500,false,,120\n"
                + "Toxic blowpipe (charged),12926,item,10000000,-2.4," + window + ",500,false,,120\n";
            return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(ResponseBody.create(MediaType.parse("text/csv"), csv)).build();
        }).build();

        AtomicReference<QuantScapersPanel> root = new AtomicReference<>();
        AtomicReference<HeatmapBox> heatmap = new AtomicReference<>();
        CountDownLatch day = new CountDownLatch(1);
        CountDownLatch week = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            root.set(new QuantScapersPanel(plugin, new HeatmapClient(http), new MarketResearchClient(http, new Gson())));
            checkOverview(root.get());
            button(root.get(), "SCANNER").doClick();
            find(root.get(), JTextField.class).get(0).setText("Rune arrows");
            button(root.get(), "OVERVIEW").doClick();
            assertTrue(button(root.get(), "Why?").getParent().getParent().isVisible());
            button(root.get(), "Heatmap").doClick();
            assertFalse(button(root.get(), "Why?").getParent().getParent().isVisible());
            heatmap.set(find(root.get(), HeatmapBox.class).get(0));
            assertTrue(button(heatmap.get(), "Open plugin settings").isVisible());
            assertFalse(button(heatmap.get(), "Refresh").isEnabled());
            assertTrue(requests.isEmpty());
            watchSnapshot(heatmap.get(), day);
            enabled.set(true);
            root.get().refreshHeatmapConsent();
        });
        assertTrue("24h snapshot never rendered", day.await(5, TimeUnit.SECONDS));
        SwingUtilities.invokeAndWait(() -> {
            List<JToggleButton> tiles = find(heatmap.get(), JToggleButton.class);
            assertEquals(3, tiles.size());
            Container strip = tiles.get(0).getParent();
            strip.setSize(150, 52);
            strip.doLayout();
            assertEquals(tiles.get(0).getY(), tiles.get(2).getY());
            assertTrue(tiles.get(2).getX() > tiles.get(0).getX());
            for (JToggleButton tile : tiles) {
                tile.setUI((ButtonUI) RuneLiteToggleButtonUI.createUI(tile));
                BufferedImage rendered = new BufferedImage(tile.getWidth(), tile.getHeight(), BufferedImage.TYPE_INT_ARGB);
                Graphics2D graphics = rendered.createGraphics();
                try {
                    tile.paint(graphics);
                } finally {
                    graphics.dispose();
                }
                assertEquals(tile.getAccessibleContext().getAccessibleName(), tile.getBackground().getRGB(), rendered.getRGB(8, 8));
            }
            String narrowLabel = tiles.get(0).getText();
            strip.setSize(234, 52);
            strip.doLayout();
            assertNotEquals(narrowLabel, tiles.get(0).getText());
            String wideLabel = tiles.get(0).getText();
            assertTrue(wideLabel, wideLabel.contains("Obligator<br>uncharged"));
            assertTrue(tiles.get(1).getText().contains("<br>empty"));
            assertTrue(tiles.get(2).getText().contains("<br>charged"));
            tile(heatmap.get()).doClick();
            assertTrue(find(heatmap.get(), JLabel.class).stream().anyMatch(l -> l.getText().contains("2.69B GP")
                && l.getText().contains("Stale quote · Thin trading")));
            assertEquals("Rune arrows", scannerSearch.get());
            button(heatmap.get(), "Refresh").doClick();
            watchSnapshot(heatmap.get(), week);
            find(heatmap.get(), JComboBox.class).get(0).setSelectedItem(Window.WEEK);
        });
        assertTrue("7d snapshot never rendered", week.await(5, TimeUnit.SECONDS));
        SwingUtilities.invokeAndWait(() -> {
            find(heatmap.get(), JComboBox.class).get(0).setSelectedItem(Window.DAY);
            JTextField query = find(heatmap.get(), JTextField.class).get(0);
            query.setText("missing");
            assertTrue(find(heatmap.get(), JLabel.class).stream().anyMatch(l -> l.getText().contains("No matching gear")));
            query.setText("OBLIGATOR");
            tile(heatmap.get()).doClick();
            button(heatmap.get(), "Open in Scanner").doClick();
            QuantScapersPanel panel = root.get();
            assertTrue(button(panel, "Open plugin settings").isVisible());
            assertTrue(find(panel, ItemCardBox.class).isEmpty());
            wikiEnabled.set(true);
            AnalyzedItem item = AnalyzedItem.builder().id(34717).name("Obligator (uncharged)")
                .fullLimitCost(2_685_000_000L).high(2_700_000_000L).low(2_685_000_000L).build();
            panel.render(List.of(), List.of(), List.of(marketMover(), item), Map.of(), List.of(), Map.of(), 0, 0, false, true);
            assertEquals(1, find(panel, ItemCardBox.class).size());
            assertTrue(find(panel, JLabel.class).stream()
                .anyMatch(label -> label.getText().contains("Full-limit cost exceeds your Scanner budget.")));
            assertTrue(find(panel, JLabel.class).stream().anyMatch(label -> "2.69B".equals(label.getText())
                && "2,685,000,000 GP".equals(label.getToolTipText())));
            button(panel, "☆ Track").doClick();
            assertSame(item, tracked.get());
            button(panel, "‹ Scanner").doClick();
            assertTrue(find(panel, ItemCardBox.class).isEmpty());
            assertEquals("Rune arrows", find(panel, JTextField.class).get(0).getText());
            assertEquals("Rune arrows", scannerSearch.get());
            button(panel, "OVERVIEW").doClick();
            button(panel, "Market details").doClick();
            moverButton(panel).doClick();
            assertEquals(1, find(panel, ItemCardBox.class).size());
            assertTrue(find(panel, JLabel.class).stream().anyMatch(l -> "Sample mover".equals(l.getText())));
            assertEquals("Rune arrows", scannerSearch.get());
            enabled.set(false);
            root.get().refreshHeatmapConsent();
            button(root.get(), "OVERVIEW").doClick();
            button(root.get(), "Heatmap").doClick();
            assertTrue(button(heatmap.get(), "Open plugin settings").isVisible());
            assertTrue(find(heatmap.get(), JToggleButton.class).isEmpty());
            button(panel, "OVERVIEW").doClick();
            button(panel, "Find an item").doClick();
            find(panel, JTextField.class).get(0).setText("cannonball");
            button(panel, "Cannonball").doClick();
            assertTrue(find(panel, JLabel.class).stream().anyMatch(label -> label.getText().contains("Instant buy · 250 GP")));
            assertTrue(find(panel, JLabel.class).stream().anyMatch(label -> label.getText().contains("Instant sell · no quote")));
            button(panel, "☆ Track").doClick();
            assertEquals(Integer.valueOf(2), rawTracked.get());
            button(panel, "‹ Find an item").doClick();
            assertEquals("cannonball", find(panel, JTextField.class).get(0).getText());
            TrackedTrade trade = TrackedTrade.builder().id(2).name("Cannonball").snapSell(250).trackedAtMs(System.currentTimeMillis())
                .target(new PriceTarget(PriceTarget.Side.BUY, 225, false, partialQuote.getHighTime())).build();
            panel.render(List.of(), List.of(), List.of(item), Map.of(), List.of(trade), Map.of(2, partialQuote), 0, 0, false, true);
            button(panel, "WATCHLIST 1").doClick();
            assertTrue(find(panel, JLabel.class).stream().anyMatch(label -> label.getText().contains("25 GP away")));
        });
        assertEquals(List.of("24h", "7d"), requests);
        checkRotation(root.get(), researchEnabled, requests);
    }

    private static void checkRotation(QuantScapersPanel panel, AtomicBoolean consent, List<String> requests) throws Exception {
        CountDownLatch rendered = new CountDownLatch(1);
        CountDownLatch sectorMoves = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            button(panel, "OVERVIEW").doClick();
            button(panel, "Sector rotation").doClick();
            MarketResearchBox research = find(panel, MarketResearchBox.class).get(0);
            assertTrue(button(research, "Open plugin settings").isVisible());
            assertEquals(List.of("24h", "7d"), requests);
            research.addContainerListener(new ContainerAdapter() {
                @Override public void componentAdded(ContainerEvent event) {
                    if (event.getChild() instanceof JLabel && ((JLabel) event.getChild()).getText().contains("QS Liquid 200")) {
                        rendered.countDown();
                    }
                }
            });
            consent.set(true);
            panel.refreshMarketResearchConsent();
        });
        assertTrue("Rotation snapshot never rendered", rendered.await(5, TimeUnit.SECONDS));
        SwingUtilities.invokeAndWait(() -> {
            JToggleButton lagging = find(panel, JToggleButton.class).stream()
                .filter(b -> b.getText().startsWith("Lagging")).findFirst().orElseThrow();
            lagging.doClick();
            assertTrue(lagging.isSelected());
            assertTrue(find(panel, JLabel.class).stream().anyMatch(l -> l.getText().contains("3/4 items observed")));
            button(panel, "‹ Overview").doClick();
            button(panel, "Sector rotation").doClick();
            assertTrue(find(panel, JLabel.class).stream().anyMatch(l -> l.getText().contains("Megarares")));
            assertEquals(List.of("24h", "7d", "rotation"), requests);
            MarketResearchBox research = find(panel, MarketResearchBox.class).get(0);
            research.addContainerListener(new ContainerAdapter() {
                @Override public void componentAdded(ContainerEvent event) {
                    if (find(research, JButton.class).stream().anyMatch(b -> "-10.0% · Twisted bow"
                        .equals(b.getAccessibleContext().getAccessibleName()))) sectorMoves.countDown();
                }
            });
            button(panel, "View item moves").doClick();
        });
        assertTrue("Sector item moves never rendered", sectorMoves.await(5, TimeUnit.SECONDS));
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(find(panel, JLabel.class).stream().anyMatch(l -> l.getText().contains("2/4 priced")));
            button(panel, "-10.0% · Twisted bow").doClick();
            assertTrue(find(panel, JLabel.class).stream().anyMatch(l -> l.getText().contains("Twisted bow")));
            button(panel, "‹ Sector rotation").doClick();
            assertTrue(button(panel, "-10.0% · Twisted bow").isEnabled());
            consent.set(false);
            panel.refreshMarketResearchConsent();
            assertTrue(find(panel, JToggleButton.class).isEmpty());
            panel.shutdown();
        });
        assertEquals(List.of("24h", "7d", "rotation", "history"), requests);
    }

    private static void checkOverview(QuantScapersPanel panel) {
        assertFalse(button(panel, "Market details").isVisible());
        AnalyzedItem item = marketMover();
        panel.render(List.of(), List.of(item), List.of(item), Map.of(), List.of(), Map.of(), 0, 0, false, true);
        assertTrue(find(panel, JLabel.class).stream().anyMatch(l -> "BROADLY RISING".equals(l.getText())));
        assertFalse(find(panel, JLabel.class).stream().anyMatch(l -> l.getText().contains("Sample mover")));
        button(panel, "Market details").doClick();
        assertTrue(moverButton(panel).isEnabled());
        assertTrue(find(panel, JLabel.class).stream().anyMatch(l -> "TRADE CANDIDATES".equals(l.getText())));
        button(panel, "‹ Overview").doClick();
        assertTrue(button(panel, "SCANNER").isEnabled());
        assertTrue(button(panel, "WATCHLIST").isEnabled());
        assertTrue(button(panel, "Web indices ↗").isEnabled());
        assertTrue(button(panel, "This week").isEnabled());
    }

    private static AnalyzedItem marketMover() {
        long now = System.currentTimeMillis();
        return AnalyzedItem.builder().id(1).name("Sample mover").high(1300).low(1200)
            .avg24hHigh(1100).avg24hLow(1000).vol24h(2000)
            .analyzedAtMs(now).highTime(now / 1000).lowTime(now / 1000).build();
    }

    private static JButton moverButton(QuantScapersPanel panel) {
        return find(panel, JButton.class).stream()
            .filter(b -> b.getAccessibleContext().getAccessibleName().contains("GAINERS · Sample mover"))
            .findFirst().orElseThrow();
    }

    private static void watchSnapshot(HeatmapBox box, CountDownLatch latch) {
        find(box, JLabel.class).stream().filter(label -> label.getText().contains("Heatmap data")
            || label.getText().contains("Snapshot loaded")).findFirst().orElseThrow()
            .addPropertyChangeListener("text", e -> {
                if (e.getNewValue().toString().contains("Snapshot loaded")) latch.countDown();
            });
    }

    private static JButton button(Container root, String text) {
        return find(root, JButton.class).stream().filter(b -> text.equals(b.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
    }

    private static JToggleButton tile(HeatmapBox box) {
        return find(box, JToggleButton.class).stream()
            .filter(b -> b.getAccessibleContext().getAccessibleName().startsWith("Obligator")).findFirst().orElseThrow();
    }

    private static <T> List<T> find(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container) found.addAll(find((Container) child, type));
        }
        return found;
    }
}
