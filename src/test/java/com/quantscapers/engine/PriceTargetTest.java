package com.quantscapers.engine;

import com.google.gson.Gson;
import com.quantscapers.api.PriceQuote;
import org.junit.Test;
import static org.junit.Assert.*;

public class PriceTargetTest {
    private static final long NOW = 1_800_000_000L;

    @Test
    public void usesFreshQuoteOnTheCorrectSideAndNotifiesOncePerCrossing() {
        PriceTarget buy = new PriceTarget(PriceTarget.Side.BUY, 100, null, 0);
        PriceQuote quote = quote(110, 90, NOW - 4);
        PriceTarget baseline = buy.observe(quote, NOW * 1000);
        assertEquals(Boolean.FALSE, baseline.getLastMet());
        assertFalse(baseline.crossedSince(buy));
        PriceTarget newer = baseline.observe(quote(115, 95, NOW - 2), NOW * 1000);
        assertSame(newer, newer.observe(quote(100, 90, NOW - 3), NOW * 1000));
        PriceTarget crossed = newer.observe(quote(100, 95, NOW - 1), NOW * 1000);
        assertTrue(crossed.crossedSince(newer));
        assertSame(crossed, crossed.observe(quote(100, 95, NOW - 1), NOW * 1000));
        assertFalse(crossed.observe(quote(95, 90, NOW), NOW * 1000).crossedSince(crossed));
        PriceTarget rearmed = crossed.observe(quote(105, 90, NOW), NOW * 1000);
        assertTrue(rearmed.observe(quote(95, 90, NOW + 1), (NOW + 1) * 1000).crossedSince(rearmed));

        PriceTarget sell = new PriceTarget(PriceTarget.Side.SELL, 100, null, 0);
        assertEquals(Boolean.FALSE, sell.observe(quote, NOW * 1000).getLastMet());
        quote.setLowTime(NOW - Constants.QUOTE_STALE_SEC - 1);
        assertSame(sell, sell.observe(quote, NOW * 1000));
        quote.setLow(100L);
        quote.setLowTime(NOW);
        assertEquals(Boolean.TRUE, sell.observe(quote, NOW * 1000).getLastMet());
    }

    @Test
    public void targetPersistsAndOlderWatchlistsStillLoad() {
        Gson gson = new Gson();
        assertNull(gson.fromJson("{\"id\":1,\"name\":\"Rune arrows\"}", TrackedTrade.class).getTarget());
        PriceTarget target = new PriceTarget(PriceTarget.Side.SELL, 500, true, NOW);
        TrackedTrade tracked = TrackedTrade.builder().id(1).target(target).build();
        assertEquals(target, gson.fromJson(gson.toJson(tracked), TrackedTrade.class).getTarget());
    }

    private static PriceQuote quote(long high, long low, long time) {
        PriceQuote quote = new PriceQuote();
        quote.setHigh(high);
        quote.setLow(low);
        quote.setHighTime(time);
        quote.setLowTime(time);
        return quote;
    }
}
