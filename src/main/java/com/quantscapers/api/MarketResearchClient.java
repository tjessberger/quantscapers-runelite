package com.quantscapers.api;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.quantscapers.engine.Constants;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.Value;
import okhttp3.Authenticator;
import okhttp3.Call;
import okhttp3.CookieJar;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class MarketResearchClient {
    public enum Tool {
        WEEK("This Week", "this-week", "history&window=7d"),
        ROTATION("Sector Rotation", "rotation", "rotation");

        public final String title;
        public final String page;
        private final String query;

        Tool(String title, String path, String query) {
            this.title = title;
            this.page = "https://quantscapers.com/market/" + path;
            this.query = query;
        }
    }

    public enum Quadrant {
        Improving, Leading, Lagging, Weakening, WARMING_UP, UNAVAILABLE;
    }

    private static final int MAX_BYTES = 1024 * 1024;
    private final OkHttpClient http;
    private final Gson gson;
    private final Map<String, List<Member>> baskets;

    public MarketResearchClient(OkHttpClient http, Gson gson) {
        this.http = http.newBuilder().followRedirects(false).cookieJar(CookieJar.NO_COOKIES)
            .authenticator(Authenticator.NONE).callTimeout(15, TimeUnit.SECONDS).build();
        this.gson = gson;
        this.baskets = loadBaskets();
    }

    private Map<String, List<Member>> loadBaskets() {
        // Bundled from the website's market-rotation-universe.js and Wiki mapping.
        try (InputStream resource = MarketResearchClient.class.getResourceAsStream("/com/quantscapers/rotation-baskets.json")) {
            if (resource == null) return Map.of();
            java.lang.reflect.Type type = new com.google.gson.reflect.TypeToken<Map<String, List<Member>>>() {}.getType();
            return gson.fromJson(new String(resource.readAllBytes(), StandardCharsets.UTF_8), type);
        } catch (IOException | JsonParseException e) {
            return Map.of();
        }
    }

    public List<Member> members(Sector sector) {
        List<Member> members = sector.id == null ? null : baskets.get(sector.id);
        return members != null && members.size() == sector.items ? members : List.of();
    }

    public Call request(Tool tool) {
        return http.newCall(new Request.Builder().url("https://api.quantscapers.com/?endpoint=" + tool.query)
            .header("User-Agent", Constants.WIKI_USER_AGENT).build());
    }

    public Week readWeek(Response response) throws IOException {
        return parseWeek(readBody(response));
    }

    public Rotation readRotation(Response response) throws IOException {
        return parseRotation(readBody(response));
    }

    private static String readBody(Response response) throws IOException {
        ResponseBody body = response.body();
        if (!response.isSuccessful() || body == null || body.source().request(MAX_BYTES + 1)) {
            throw new IOException("Market research response unavailable or too large");
        }
        return body.string();
    }

    Week parseWeek(String json) throws IOException {
        History history = decode(json, History.class);
        if (!"7d".equals(history.window) || history.generatedAt == null || history.movers == null || history.movers.isEmpty()) {
            throw new IOException("Incomplete weekly market history");
        }
        Instant generatedAt;
        try {
            generatedAt = Instant.parse(history.generatedAt);
        } catch (DateTimeParseException e) {
            throw new IOException("Invalid weekly market timestamp", e);
        }
        // Match market-noise-filter.js and the website's This Week breadth calculation.
        double[] changes = history.movers.stream().filter(MarketResearchClient::passesWeeklyFilter)
            .mapToDouble(mover -> mover.changePct).sorted().toArray();
        Map<Integer, Double> itemMoves = new HashMap<>();
        for (Mover mover : history.movers) {
            if (mover != null && mover.id > 0 && mover.startPrice > 0 && mover.endPrice > 0 && mover.volume > 0
                && mover.changePct != null && Double.isFinite(mover.changePct)) {
                itemMoves.put(mover.id, mover.changePct);
            }
        }
        if (changes.length == 0) return new Week(generatedAt, 0, 0, 0, null, Map.copyOf(itemMoves));
        int rising = 0;
        int falling = 0;
        for (double change : changes) {
            if (change > 0) rising++;
            if (change < 0) falling++;
        }
        double median = (changes[(changes.length - 1) / 2] + changes[changes.length / 2]) / 2;
        return new Week(generatedAt, rising, falling, changes.length - rising - falling, median, Map.copyOf(itemMoves));
    }

    private static boolean passesWeeklyFilter(Mover mover) {
        return mover != null && mover.id > 0 && mover.startPrice >= 10_000 && mover.endPrice >= 10_000
            && mover.volume >= 100 && mover.volume * (mover.startPrice + (double) mover.endPrice) / 2 >= 100_000_000
            && mover.changePct != null && mover.changePct > -66.7 && mover.changePct < 200;
    }

    Rotation parseRotation(String json) throws IOException {
        RotationPayload payload = decode(json, RotationPayload.class);
        if (payload.asOf == null || payload.benchmark == null || !validName(payload.benchmark.name)
            || payload.sectors == null || payload.sectors.isEmpty() || payload.sectors.size() > 50) {
            throw new IOException("Incomplete sector rotation snapshot");
        }
        LocalDate asOf;
        try {
            asOf = LocalDate.parse(payload.asOf);
        } catch (DateTimeParseException e) {
            throw new IOException("Invalid sector rotation date", e);
        }
        List<Sector> sectors = new ArrayList<>();
        for (SectorRow row : payload.sectors) sectors.add(readSector(row));
        return new Rotation(asOf, payload.benchmark.name, List.copyOf(sectors));
    }

    private static Sector readSector(SectorRow row) throws IOException {
        if (row == null || !validName(row.name) || row.observed < 0 || row.observed > row.items || row.items <= 0) {
            throw new IOException("Invalid sector rotation row");
        }
        if (row.warmingUp) return new Sector(row.id, row.name, Quadrant.WARMING_UP, null, null, row.observed, row.items);
        if (row.ratio == null || row.momentum == null || row.quadrant == null) {
            return new Sector(row.id, row.name, Quadrant.UNAVAILABLE, null, null, row.observed, row.items);
        }
        if (!Double.isFinite(row.ratio) || !Double.isFinite(row.momentum) || row.quadrant.ordinal() >= 4) {
            throw new IOException("Invalid sector rotation metrics");
        }
        return new Sector(row.id, row.name, row.quadrant, row.ratio, row.momentum, row.observed, row.items);
    }

    private static boolean validName(String value) {
        return value != null && !value.isBlank() && value.length() <= 100;
    }

    private <T> T decode(String json, Class<T> type) throws IOException {
        try {
            T value = gson.fromJson(json, type);
            if (value == null) throw new IOException("Empty market research snapshot");
            return value;
        } catch (JsonParseException e) {
            throw new IOException("Invalid market research snapshot", e);
        }
    }

    @Value
    public static class Week {
        Instant generatedAt;
        int rising;
        int falling;
        int flat;
        Double median;
        Map<Integer, Double> itemMoves;

        public int total() { return rising + falling + flat; }
    }

    @Value
    public static class Rotation {
        LocalDate asOf;
        String benchmark;
        List<Sector> sectors;
    }

    @Value
    public static class Sector {
        String id;
        String name;
        Quadrant quadrant;
        Double ratio;
        Double momentum;
        int observed;
        int items;
    }

    @Value
    public static class Member {
        int id;
        String name;
    }

    private static class History {
        String window;
        String generatedAt;
        List<Mover> movers;
    }

    private static class Mover {
        int id;
        long startPrice;
        long endPrice;
        long volume;
        Double changePct;
    }

    private static class RotationPayload {
        String asOf;
        Benchmark benchmark;
        List<SectorRow> sectors;
    }

    private static class Benchmark {
        String name;
    }

    private static class SectorRow {
        String id;
        String name;
        int items;
        int observed;
        boolean warmingUp;
        Quadrant quadrant;
        Double ratio;
        Double momentum;
    }
}
