package com.quantscapers.ui;

import com.quantscapers.QSColors;
import com.quantscapers.QuantScapersPlugin;
import com.quantscapers.api.PriceQuote;
import com.quantscapers.engine.AnalyzedItem;
import com.quantscapers.engine.Constants;
import com.quantscapers.engine.PriceTarget;
import com.quantscapers.engine.AuditResult;
import com.quantscapers.engine.TrackedTrade;
import com.quantscapers.ui.util.GpFormat;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.LayoutManager;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import net.runelite.client.ui.FontManager;

/**
 * Collapsible list of user-tracked watchlist items, each showing the
 * snapshot price from when it was tracked next to the current live price.
 * Deliberately styled differently from ItemCardBox (violet accent, no
 * verdict-colored rectangle border) so it doesn't read as just another
 * AVOID/RISKY card in the list below it. Hidden entirely when empty.
 */
public class VaultBox extends JPanel {

    private final QuantScapersPlugin plugin;
    private boolean collapsed;
    private List<TrackedTrade> lastVault = java.util.Collections.emptyList();
    private Map<Integer, PriceQuote> lastLive = java.util.Collections.emptyMap();
    private Map<Integer, AuditResult> lastAudits = java.util.Collections.emptyMap();
    private Map<Integer, AnalyzedItem> lastAnalyzed = java.util.Collections.emptyMap();

    public VaultBox(QuantScapersPlugin plugin) {
        this.plugin = plugin;
        this.collapsed = plugin.getConfig().vaultCollapsed();
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        setAlignmentX(LEFT_ALIGNMENT);
        setVisible(false);
    }

    // Recomputed every layout pass rather than a single setMaximumSize(...) call - this
    // is the one width-stretch technique already proven reliable in this codebase
    // (ItemCardBox uses the same override for the same reason).
    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    public void update(List<TrackedTrade> vault, Map<Integer, PriceQuote> live,
                       Map<Integer, AuditResult> audits, Map<Integer, AnalyzedItem> analyzed) {
        lastVault = vault;
        lastLive = live;
        lastAudits = audits;
        lastAnalyzed = analyzed;
        removeAll();
        if (vault.isEmpty()) {
            setVisible(false);
            return;
        }

        add(header(vault.size()));

        if (!collapsed) {
            add(Box.createVerticalStrut(6));
            add(HeatmapBox.label("Price alerts check fresh quotes while QuantScapers is open.", QSColors.SLATE_400));
            add(Box.createVerticalStrut(6));
            for (TrackedTrade t : vault) {
                add(row(t, live.get(t.getId()), audits.get(t.getId()), analyzed.get(t.getId())));
                add(Box.createVerticalStrut(6));
            }
        }
        setVisible(true);
        revalidate();
        repaint();
    }

    private JPanel header(int count) {
        JLabel title = new JLabel("WATCHLIST (" + count + ")");
        title.setFont(FontManager.getRunescapeBoldFont());
        title.setForeground(QSColors.VIOLET_400);

        JLabel chevron = new JLabel(collapsed ? "▸" : "▾");
        chevron.setFont(FontManager.getRunescapeSmallFont());
        chevron.setForeground(QSColors.SLATE_500);

        JPanel titleRow = new JPanel(new BorderLayout(4, 0));
        titleRow.setOpaque(false);
        titleRow.add(title, BorderLayout.CENTER);
        titleRow.add(chevron, BorderLayout.EAST);

        JPanel accent = new JPanel();
        accent.setBackground(QSColors.VIOLET_500);
        accent.setPreferredSize(new Dimension(3, 1));

        JPanel bar = new StretchPanel(new BorderLayout(6, 0));
        bar.setOpaque(false);
        bar.setAlignmentX(LEFT_ALIGNMENT);
        bar.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        bar.add(accent, BorderLayout.WEST);
        bar.add(titleRow, BorderLayout.CENTER);
        bar.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                collapsed = !collapsed;
                plugin.getConfig().setVaultCollapsed(collapsed);
                update(lastVault, lastLive, lastAudits, lastAnalyzed);
            }
        });
        return bar;
    }

    private JPanel row(TrackedTrade t, PriceQuote live, AuditResult audit, AnalyzedItem analyzed) {
        // Full-width, violet left-accent style deliberately unlike ItemCardBox's
        // verdict-colored rectangle border, so a vaulted entry doesn't read as
        // just another AVOID/RISKY card in the list below it. The accent is a
        // matte border directly on this panel (not a separate nested JPanel) so
        // there's no second layout manager whose width-stretch behavior could
        // disagree with this one and leave a gap.
        JPanel content = new StretchPanel(null);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBackground(QSColors.BG_DEEP);
        content.setAlignmentX(LEFT_ALIGNMENT);
        content.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 3, 0, 0, QSColors.VIOLET_500),
            BorderFactory.createEmptyBorder(8, 8, 8, 8)));

        JLabel name = new JLabel("<html><body style='width:" + UiConstants.CARD_TEXT_WIDTH_PX
            + "px'>" + escape(t.getName()) + "</body></html>");
        name.setFont(FontManager.getRunescapeBoldFont());
        name.setForeground(QSColors.SLATE_200);

        JButton untrack = flatButton("✕");
        untrack.setForeground(QSColors.RED_400);
        untrack.setToolTipText("Remove from watchlist");
        untrack.addActionListener(e -> firePropertyChange("untrack", -1, t.getId()));

        JPanel titleRow = new JPanel(new BorderLayout(6, 0));
        titleRow.setOpaque(false);
        titleRow.setAlignmentX(LEFT_ALIGNMENT);
        titleRow.add(name, BorderLayout.CENTER);
        titleRow.add(untrack, BorderLayout.EAST);
        content.add(titleRow);
        content.add(Box.createVerticalStrut(6));

        content.add(targetBlock(t, live));
        content.add(Box.createVerticalStrut(6));
        content.add(priceBlock("THEN", t.getSnapSell(), t.getSnapBuy()));
        content.add(Box.createVerticalStrut(4));
        if (live == null) {
            content.add(fullWidthLabel("NOW · no live data", QSColors.SLATE_500, false));
        } else {
            content.add(priceBlock("NOW", live.getHigh(), live.getLow()));
            if (t.getSnapBuy() > 0 && t.getSnapSell() > 0 && live.getHigh() != null && live.getLow() != null) {
                long marginThen = t.getSnapSell() - t.getSnapBuy() - t.getSnapTax();
                long delta = live.getHigh() - live.getLow() - Constants.geTax(live.getHigh()) - marginThen;
                content.add(Box.createVerticalStrut(6));
                content.add(fullWidthLabel(
                    (delta >= 0 ? "▲ +" : "▼ ") + GpFormat.format(delta) + " margin change",
                    delta >= 0 ? QSColors.EMERALD_400 : QSColors.RED_400, true));
            }
        }

        content.add(Box.createVerticalStrut(6));
        content.add(fullWidthLabel("Saved " + agoText(t.getTrackedAtMs()), QSColors.SLATE_500, false));

        if (analyzed != null) {
            content.add(Box.createVerticalStrut(6));
            content.add(AuditSummary.build(audit));
            content.add(Box.createVerticalStrut(4));
            content.add(auditButton(analyzed, audit));
        }

        return content;
    }

    private JPanel targetBlock(TrackedTrade trade, PriceQuote quote) {
        JPanel block = new StretchPanel(null);
        block.setLayout(new BoxLayout(block, BoxLayout.Y_AXIS));
        block.setOpaque(false);
        block.setAlignmentX(LEFT_ALIGNMENT);
        PriceTarget target = trade.getTarget();
        if (target != null) {
            block.add(HeatmapBox.label(target.getSide() + " " + GpFormat.withCommas(target.getGp()) + " GP", QSColors.VIOLET_400));
            if (target.hasFreshQuote(quote, System.currentTimeMillis())) {
                long price = target.price(quote);
                String status = target.meets(price) ? "Target met" : GpFormat.format(Math.abs(price - target.getGp())) + " GP away";
                block.add(HeatmapBox.label(status + " · " + GpFormat.format(price) + " GP quote",
                    target.meets(price) ? QSColors.EMERALD_400 : QSColors.SLATE_400));
            } else {
                block.add(HeatmapBox.label("Waiting for a fresh price", QSColors.SLATE_400));
            }
        }
        JPanel actions = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 4, 0));
        actions.setOpaque(false);
        actions.setAlignmentX(LEFT_ALIGNMENT);
        actions.add(HeatmapBox.button(target == null ? "Set price target" : "Edit target", () -> editTarget(trade)));
        if (target != null) {
            actions.add(HeatmapBox.button("Clear", () -> plugin.setPriceTarget(trade.getId(), null)));
        }
        block.add(actions);
        return block;
    }

    private void editTarget(TrackedTrade trade) {
        PriceTarget current = trade.getTarget();
        JComboBox<PriceTarget.Side> side = new JComboBox<>(PriceTarget.Side.values());
        side.getAccessibleContext().setAccessibleName("Alert direction");
        JTextField gp = new JTextField(current == null ? "" : GpFormat.withCommas(current.getGp()), 14);
        if (current != null) side.setSelectedItem(current.getSide());
        JLabel amount = new JLabel("Target price (GP)");
        amount.setLabelFor(gp);
        Object[] fields = {side, amount, gp, "Uses the latest instant buy or instant sell price."};
        while (JOptionPane.showConfirmDialog(this, fields, "Price target for " + trade.getName(),
            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            try {
                String input = gp.getText().strip();
                if (!input.matches("[0-9]+|[0-9]{1,3}(,[0-9]{3})+")) throw new NumberFormatException();
                long price = Long.parseLong(input.replace(",", ""));
                if (price <= 0) throw new NumberFormatException();
                plugin.setPriceTarget(trade.getId(), new PriceTarget((PriceTarget.Side) side.getSelectedItem(), price, null, 0));
                return;
            } catch (NumberFormatException e) {
                JOptionPane.showMessageDialog(this, "Enter a positive whole GP amount.");
            }
        }
    }

    /** Uses the exact same user-clicked, capped audit flow as Scanner and Top Picks. */
    private JButton auditButton(AnalyzedItem item, AuditResult audit) {
        JButton button = new JButton(audit != null ? "Audit again" : "Run audit");
        button.setFont(FontManager.getRunescapeSmallFont());
        button.setForeground(QSColors.AMBER_400);
        button.setBorder(new javax.swing.border.LineBorder(QSColors.BORDER_AMBER, 1, true));
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setAlignmentX(LEFT_ALIGNMENT);
        button.addActionListener(e -> {
            button.setEnabled(false);
            button.setText("Auditing...");
            plugin.requestAudit(item, () -> firePropertyChange("auditComplete", false, true));
        });
        return button;
    }

    /**
     * A labeled block with Buy and Sell each on their own full-width line - not
     * squeezed into a half column, same reasoning as ItemCardBox's stacked price
     * wells: a bold 9-10 digit price (common on expensive gear) needs the room.
     */
    private JPanel priceBlock(String label, Long instantBuy, Long instantSell) {
        JPanel block = new JPanel();
        block.setLayout(new BoxLayout(block, BoxLayout.Y_AXIS));
        block.setOpaque(false);
        block.setAlignmentX(LEFT_ALIGNMENT);

        JLabel tag = new JLabel(label);
        tag.setFont(FontManager.getRunescapeSmallFont());
        tag.setForeground(QSColors.SLATE_500);
        tag.setAlignmentX(LEFT_ALIGNMENT);
        block.add(tag);
        block.add(fullWidthLabel("Instant buy " + priceText(instantBuy), QSColors.EMERALD_400, true));
        block.add(fullWidthLabel("Instant sell " + priceText(instantSell), QSColors.RED_400, true));
        return block;
    }

    private static String priceText(Long price) {
        return price == null || price <= 0 ? "—" : GpFormat.withCommas(price);
    }

    private static String agoText(long trackedAtMs) {
        long minutes = Math.max(0, (System.currentTimeMillis() - trackedAtMs) / 60_000);
        if (minutes < 60) {
            return minutes + "m ago";
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return hours + "h ago";
        }
        return (hours / 24) + "d ago";
    }

    private static JLabel fullWidthLabel(String text, Color color, boolean bold) {
        JLabel l = new JLabel(text);
        l.setFont(bold ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeSmallFont());
        l.setForeground(color);
        l.setAlignmentX(LEFT_ALIGNMENT);
        return l;
    }

    private static JButton flatButton(String text) {
        JButton b = new JButton(text);
        b.setFont(FontManager.getRunescapeSmallFont());
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // Same technique ItemCardBox uses to reliably stretch to the panel's full width
    // under BoxLayout - a static setMaximumSize(...) call left a persistent left gap
    // in this box, this dynamic override did not.
    private static class StretchPanel extends JPanel {
        StretchPanel(LayoutManager layout) {
            super(layout);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    }
}
