package com.quantscapers.api;

import com.quantscapers.api.HeatmapClient.Tile;
import com.quantscapers.api.HeatmapClient.Window;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class HeatmapClientTest {
    private static final String HEADER = "item,item_id,tile_type,price_gp,change_pct,window,volume,hatched,hatch_reason,quote_age_sec\r\n";

    @Test
    public void readsLongPricesQuotedNamesAndMissingData() throws IOException {
        List<Tile> tiles = HeatmapClient.parse(HEADER
            + "Obligator (uncharged),34717,item,2685000000,-4.17,7d,386,false,,205\r\n"
            + "\"Gear set, \"\"ornate\"\"\",,set,,,7d,,true,stale; no-data,\r\n", Window.WEEK);
        assertEquals(2, tiles.size());
        assertEquals(Long.valueOf(2_685_000_000L), tiles.get(0).getPrice());
        assertEquals(-4.17, tiles.get(0).getChange(), 0.0001);
        assertEquals("Gear set, \"ornate\"", tiles.get(1).getName());
        assertNull(tiles.get(1).getId());
        assertNull(tiles.get(1).getPrice());
        assertNull(tiles.get(1).getChange());
        assertTrue(tiles.get(1).isHatched());
        assertEquals(Set.of("stale", "no-data"), tiles.get(1).getFlags());
    }

    @Test
    public void refusesWrongWindowMalformedCsvAndNonfiniteChange() {
        assertThrows(IOException.class, () -> HeatmapClient.parse(HEADER, Window.DAY));
        assertThrows(IOException.class, () -> HeatmapClient.parse(HEADER
            + "Gear,1,item,1000,2.5,7d,100,false,,20\n", Window.DAY));
        assertThrows(IOException.class, () -> HeatmapClient.parse(HEADER
            + "\"Gear,1,item,1000,2.5,24h,100,false,,20\n", Window.DAY));
        assertThrows(IOException.class, () -> HeatmapClient.parse(HEADER
            + "Gear,1,item,1000,NaN,24h,100,false,,20\n", Window.DAY));
    }
}
