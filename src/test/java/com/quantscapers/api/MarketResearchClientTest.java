package com.quantscapers.api;

import com.google.gson.Gson;
import com.quantscapers.api.MarketResearchClient.Quadrant;
import java.io.IOException;
import okhttp3.OkHttpClient;
import org.junit.Test;
import static org.junit.Assert.*;

public class MarketResearchClientTest {
    private final MarketResearchClient client = new MarketResearchClient(new OkHttpClient(), new Gson());

    @Test
    public void weeklyBreadthUsesTheWebsiteThresholdsAndMedian() throws IOException {
        String movers = String.join(",",
            mover(1, 10_000, 10_000, 10_000, 0),
            mover(2, 2_685_000_000L, 2_953_500_000L, 100, 10),
            mover(3, 20_000, 19_000, 10_000, -5),
            mover(4, 20_000, 23_000, 10_000, 15),
            mover(5, 9_999, 15_000, 10_000, 50),
            mover(6, 900_000, 1_000_000, 100, 11.1),
            mover(7, 2_000_000, 2_000_000, 99, 0),
            mover(8, 100_000, 300_000, 10_000, 200),
            mover(9, 100_000, 33_300, 10_000, -66.7));
        var week = client.parseWeek("{\"window\":\"7d\",\"generatedAt\":\"2026-12-01T19:00:32.906Z\",\"movers\":[" + movers + "]}");
        assertEquals(4, week.total());
        assertEquals(2, week.getRising());
        assertEquals(1, week.getFalling());
        assertEquals(1, week.getFlat());
        assertEquals(5.0, week.getMedian(), 0.001);
    }

    @Test
    public void rotationPreservesSiteQuadrantsAndSeparatesIncompleteSectors() throws IOException {
        var rotation = client.parseRotation("{\"asOf\":\"2026-11-30\",\"benchmark\":{\"name\":\"QS Liquid 200\"},\"sectors\":["
            + "{\"name\":\"Megarares\",\"items\":4,\"observed\":3,\"quadrant\":\"Lagging\",\"ratio\":97.08,\"momentum\":98.21},"
            + "{\"name\":\"New sector\",\"items\":4,\"observed\":4,\"warmingUp\":true},"
            + "{\"name\":\"Missing data\",\"items\":4,\"observed\":0}]}" );
        assertEquals("2026-11-30", rotation.getAsOf().toString());
        assertEquals(Quadrant.Lagging, rotation.getSectors().get(0).getQuadrant());
        assertEquals(97.08, rotation.getSectors().get(0).getRatio(), 0.001);
        assertEquals(3, rotation.getSectors().get(0).getObserved());
        assertEquals(Quadrant.WARMING_UP, rotation.getSectors().get(1).getQuadrant());
        assertEquals(Quadrant.UNAVAILABLE, rotation.getSectors().get(2).getQuadrant());
        assertThrows(IOException.class, () -> client.parseRotation("{\"sectors\":[]}"));
    }

    private static String mover(int id, long start, long end, long volume, double change) {
        return "{\"id\":" + id + ",\"startPrice\":" + start + ",\"endPrice\":" + end
            + ",\"volume\":" + volume + ",\"changePct\":" + change + "}";
    }
}
