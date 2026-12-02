package com.quantscapers.engine;

import com.quantscapers.api.PriceQuote;
import lombok.Value;

@Value
public class PriceTarget {
    public enum Side {
        BUY("Buy at or below"), SELL("Sell at or above");

        private final String label;

        Side(String label) { this.label = label; }

        @Override public String toString() { return label; }
    }

    Side side;
    long gp;
    Boolean lastMet;
    long lastQuoteTime;

    public boolean valid() {
        return side != null && gp > 0;
    }

    public Long price(PriceQuote quote) {
        return quote == null ? null : side == Side.BUY ? quote.getHigh() : quote.getLow();
    }

    public Long quoteTime(PriceQuote quote) {
        return quote == null ? null : side == Side.BUY ? quote.getHighTime() : quote.getLowTime();
    }

    public boolean hasFreshQuote(PriceQuote quote, long nowMs) {
        Long price = price(quote);
        Long time = quoteTime(quote);
        long now = nowMs / 1000;
        return price != null && price > 0 && time != null && time > 0 && time <= now
            && now - time <= Constants.QUOTE_STALE_SEC;
    }

    public boolean meets(long quote) {
        return side == Side.BUY ? quote <= gp : quote >= gp;
    }

    /** The first fresh observation establishes a baseline. Later transitions can trigger alerts. */
    public PriceTarget observe(PriceQuote quote, long nowMs) {
        if (!hasFreshQuote(quote, nowMs) || quoteTime(quote) <= lastQuoteTime) return this;
        return new PriceTarget(side, gp, meets(price(quote)), quoteTime(quote));
    }

    public boolean crossedSince(PriceTarget previous) {
        return Boolean.FALSE.equals(previous.lastMet) && Boolean.TRUE.equals(lastMet);
    }
}
