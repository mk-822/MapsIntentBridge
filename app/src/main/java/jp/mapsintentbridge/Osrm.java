package jp.mapsintentbridge;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

final class Osrm {
    enum Mode {
        BIKE("bike", "自転車"), CAR("car", "自動車");
        final String profile;
        final String label;
        Mode(String profile, String label) {
            this.profile = profile;
            this.label = label;
        }
    }

    private static final String NUMBER = "(-?\\d{1,3}(?:\\.\\d+)?)";
    private static final Pattern PAIR = Pattern.compile(NUMBER + ",\\s*" + NUMBER);
    private static final Pattern EMBEDDED = Pattern.compile("!3d" + NUMBER + "!4d" + NUMBER + "(?=!|$)");

    private static String decode(String s) throws IOException {
        return URLDecoder.decode(s, "UTF-8");
    }

    private static String parameter(URL url, String name) throws IOException {
        if (url.getQuery() == null) return "";
        for (String part : url.getQuery().split("&")) {
            if (part.startsWith(name + "=")) return decode(part.substring(name.length() + 1));
        }
        return "";
    }

    // A !1mN stop contains N tokens and can itself contain nested !1m blocks.
    private static List<String> stopBlocks(String data) {
        String[] tokens = data.split("!");
        List<String> blocks = new ArrayList<>();
        for (int i = 0; i < tokens.length; i++) {
            if (!tokens[i].matches("1m[0-9]+")) continue;
            int size = Integer.parseInt(tokens[i].substring(2));
            if (size > tokens.length - i - 1) throw new IllegalArgumentException();
            StringBuilder block = new StringBuilder();
            for (int j = 0; j < size; j++) block.append('!').append(tokens[++i]);
            blocks.add(block.toString());
        }
        return blocks;
    }

    // Keep one slot per stop, including coordinate-only stops with an empty data block.
    static String coordinates(URL url) {
        try {
            String path = url.getPath().substring("/maps/dir".length());
            List<String> stops = new ArrayList<>();
            String data = parameter(url, "data");
            if (path.isEmpty() || path.equals("/")) {
                stops.add(parameter(url, "origin"));
                String via = parameter(url, "waypoints");
                if (!via.isEmpty()) {
                    for (String stop : via.split("\\|", -1)) stops.add(stop);
                }
                stops.add(parameter(url, "destination"));
            } else {
                for (String part : path.substring(1).split("/")) {
                    if (part.startsWith("data=")) data = decode(part.substring(5));
                    else if (!part.startsWith("@")) stops.add(decode(part));
                }
            }
            if (stops.size() < 2 || stops.size() > 25) return null;
            List<String> blocks = stopBlocks(data);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < stops.size(); i++) {
                Matcher pair = PAIR.matcher(stops.get(i).trim());
                if (!pair.matches()) {
                    if (stops.get(i).isEmpty() || blocks.size() != stops.size()) return null;
                    pair = EMBEDDED.matcher(blocks.get(i));
                    if (!pair.find()) return null;
                }
                double lat = Double.parseDouble(pair.group(1));
                double lon = Double.parseDouble(pair.group(2));
                if (!valid(lat, lon)) return null;
                if (i > 0) out.append(';');
                out.append(pair.group(2)).append(',').append(pair.group(1));
            }
            return out.toString();
        } catch (IOException | IllegalArgumentException badEncoding) {
            return null;
        }
    }

    private static boolean valid(double lat, double lon) {
        return Math.abs(lat) <= 90 && Math.abs(lon) <= 180;
    }

    static MapsRoutes.Result load(String coordinates, Mode mode) throws IOException, JSONException {
        // This service selects the routing profile by URL prefix.
        URL url = new URL("https://routing.openstreetmap.de/routed-" + mode.profile
                + "/route/v1/driving/" + coordinates + "?overview=full&geometries=geojson&alternatives=true");
        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(12000);
        connection.setRequestProperty("User-Agent", "MapsIntentBridge/1.0 (https://github.com/mk-822/MapsIntentBridge)");
        try {
            int status = connection.getResponseCode();
            if (status != 200) throw new IOException("OSRM で経路を取得できませんでした（HTTP " + status + "）。");
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
                    if (body.size() + count > 8 * 1024 * 1024) throw new IOException("経路データが大きすぎます。");
                    body.write(buffer, 0, count);
                }
                return parse(new String(body.toByteArray(), StandardCharsets.UTF_8), mode);
            }
        } finally {
            connection.disconnect();
        }
    }

    static MapsRoutes.Result combine(Map<Mode, MapsRoutes.Result> responses) {
        List<MapsRoutes.Route> routes = new ArrayList<>();
        String title = "OSRM の再計算結果";
        for (Mode mode : Mode.values()) {
            MapsRoutes.Result response = responses.get(mode);
            if (response == null) {
                title = "OSRM（" + mode.label + "は取得失敗）";
                continue;
            }
            for (MapsRoutes.Route route : response.routes()) {
                routes.add(new MapsRoutes.Route(mode.label, route.distance(), route.duration(), route.points()));
            }
        }
        return new MapsRoutes.Result(title, routes);
    }

    static MapsRoutes.Result parse(String body, Mode mode) throws JSONException, IOException {
        JSONObject response = new JSONObject(body);
        if (!"Ok".equals(response.optString("code"))) throw new IOException("OSRM で経路が見つかりません。");
        JSONArray routes = response.getJSONArray("routes");
        if (routes.length() == 0) throw new IOException("OSRM で経路が見つかりません。");
        List<MapsRoutes.Route> results = new ArrayList<>();
        for (int i = 0; i < Math.min(3, routes.length()); i++) {
            JSONObject route = routes.getJSONObject(i);
            JSONArray line = route.getJSONObject("geometry").getJSONArray("coordinates");
            if (line.length() < 2) throw new IOException("経路の座標が不足しています。");
            List<MapsRoutes.Point> points = new ArrayList<>(line.length());
            for (int j = 0; j < line.length(); j++) {
                JSONArray pair = line.getJSONArray(j);
                double lat = pair.getDouble(1);
                double lon = pair.getDouble(0);
                if (!valid(lat, lon)) throw new IOException("経路の座標が無効です。");
                points.add(new MapsRoutes.Point(lat, lon));
            }
            results.add(new MapsRoutes.Route("経路 " + (i + 1),
                    String.format(Locale.JAPAN, "%.1f km", route.getDouble("distance") / 1000),
                    Math.round(route.getDouble("duration") / 60) + " 分", points));
        }
        return new MapsRoutes.Result("OSRM・" + mode.label, results);
    }
}
