package com.quantscapers.api;

import com.quantscapers.engine.Constants;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Value;
import okhttp3.Authenticator;
import okhttp3.Call;
import okhttp3.CookieJar;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Reads the site's compact exports without polling or sending game data. */
public final class HeatmapClient {
    public static final String PAGE = "https://quantscapers.com/market/heatmap";
    private static final long MAX_BYTES = 64 * 1024;
    private static final int MAX_ROWS = 200;
    private static final String HEADER = "item,item_id,tile_type,price_gp,change_pct,window,volume,hatched,hatch_reason,quote_age_sec";
    private static final Pattern FIELD = Pattern.compile("(?:\"((?:[^\"]++|\"\")*+)\"|([^,\"]*+))(,|$)");
    private static final Set<String> FLAGS = Set.of("stale", "thin", "no-data");
    private final OkHttpClient http;

    public HeatmapClient(OkHttpClient http) {
        this.http = http.newBuilder().followRedirects(false).cookieJar(CookieJar.NO_COOKIES)
            .authenticator(Authenticator.NONE).callTimeout(10, TimeUnit.SECONDS).build();
    }

    public enum Window {
        DAY("24h"), WEEK("7d");

        private final String label;
        Window(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public Call request(Window window) {
        return http.newCall(new Request.Builder().url(PAGE + ".csv?window=" + window)
            .header("User-Agent", Constants.WIKI_USER_AGENT).build());
    }

    public static List<Tile> read(Response response, Window window) throws IOException {
        ResponseBody body = response.body();
        if (!response.isSuccessful() || body == null || body.source().request(MAX_BYTES + 1)) {
            throw new IOException("Heatmap response unavailable or too large");
        }
        return parse(body.string(), window);
    }

    static List<Tile> parse(String csv, Window window) throws IOException {
        try (BufferedReader reader = new BufferedReader(new StringReader(csv))) {
            if (!HEADER.equals(reader.readLine())) throw new IOException("Unrecognized heatmap export");
            List<Tile> rows = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.length() > 512 || rows.size() >= MAX_ROWS) throw new IOException("Heatmap export exceeds limits");
                rows.add(parseTile(fields(line), window));
            }
            if (rows.isEmpty()) throw new IOException("Empty heatmap export");
            return List.copyOf(rows);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid heatmap row", e);
        }
    }

    // shortcut: exported item names occupy a single line; use a multiline CSV reader if that contract changes.
    private static String[] fields(String line) throws IOException {
        String[] values = new String[10];
        Matcher matcher = FIELD.matcher(line);
        int offset = 0;
        for (int i = 0; i < values.length; i++) {
            matcher.region(offset, line.length());
            if (!matcher.lookingAt() || matcher.group(3).isEmpty() != (i == values.length - 1)) {
                throw new IOException("Invalid heatmap CSV columns");
            }
            values[i] = matcher.group(1) == null ? matcher.group(2) : matcher.group(1).replace("\"\"", "\"");
            offset = matcher.end();
        }
        return values;
    }

    private static Tile parseTile(String[] value, Window window) throws IOException {
        String name = value[0];
        Integer id = value[1].isEmpty() ? null : Integer.parseInt(value[1]);
        Long price = value[3].isEmpty() ? null : Long.valueOf(value[3]);
        Double change = value[4].isEmpty() ? null : Double.valueOf(value[4]);
        boolean hatched = "true".equals(value[7]);
        if (name.isBlank() || name.length() > 100 || !window.toString().equals(value[5])
            || (id != null && id <= 0) || (price != null && price <= 0)
            || (change != null && !Double.isFinite(change)) || (!hatched && !"false".equals(value[7]))) {
            throw new IOException("Invalid heatmap values");
        }
        Set<String> flags = value[8].isEmpty() ? Set.of() : Set.of(value[8].split("; "));
        if (!FLAGS.containsAll(flags)) throw new IOException("Unrecognized heatmap flag");
        return new Tile(name, id, price, change, hatched, flags);
    }

    @Value
    public static class Tile {
        String name;
        Integer id;
        Long price;
        Double change;
        boolean hatched;
        Set<String> flags;
    }
}
