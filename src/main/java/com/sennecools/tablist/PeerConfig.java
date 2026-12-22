package com.sennecools.tablist;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public record PeerConfig(String serverName, String serverTag, int listenPort, List<String> peers,
                         String syncToken, int pollIntervalSeconds) {

    private static final String OCTET = "(?:25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])";
    private static final Pattern LOOPBACK_HOST = Pattern.compile(
            "localhost|\\[::1]|127(?:\\." + OCTET + "){3}", Pattern.CASE_INSENSITIVE);
    private static final Pattern TOKEN = Pattern.compile("[!-~]*");

    public static final PeerConfig DISABLED = new PeerConfig("", "", 0, List.of(), "", 5);

    public PeerConfig {
        peers = List.copyOf(peers);
        requireRange("listenPort", listenPort, 0, 65535);
        requireRange("pollIntervalSeconds", pollIntervalSeconds, 1, 3600);
        peers.forEach(PeerConfig::requirePeerUrl);
        require(TOKEN.matcher(syncToken).matches(), "syncToken must be printable ASCII without spaces");
        if (listenPort > 0) {
            require(!serverName.isBlank(), "serverName is required when listenPort is set");
            require(!serverTag.isBlank(), "serverTag is required when listenPort is set");
        }
    }

    public boolean enabled() {
        return listenPort > 0;
    }

    public static PeerConfig load(Path path) {
        String json;
        try {
            json = Files.readString(path);
        } catch (NoSuchFileException e) {
            return DISABLED;
        } catch (IOException e) {
            throw new IllegalArgumentException("Unable to read " + path, e);
        }
        try {
            JsonObject root = object(JsonParser.parseString(json), "root");
            return root.has("peerSync") ? parse(object(root.get("peerSync"), "peerSync")) : DISABLED;
        } catch (JsonParseException | IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid " + path + ": " + e.getMessage(), e);
        }
    }

    private static PeerConfig parse(JsonObject json) {
        return new PeerConfig(
                string(json, "serverName", DISABLED.serverName),
                string(json, "serverTag", DISABLED.serverTag),
                integer(json, "listenPort", DISABLED.listenPort),
                strings(json, "peers", DISABLED.peers),
                string(json, "syncToken", DISABLED.syncToken),
                integer(json, "pollIntervalSeconds", DISABLED.pollIntervalSeconds));
    }

    private static JsonObject object(JsonElement element, String key) {
        require(element.isJsonObject(), key + " must be an object");
        return element.getAsJsonObject();
    }

    private static String string(JsonObject json, String key, String defaultValue) {
        return json.has(key) ? string(json.get(key), key) : defaultValue;
    }

    private static String string(JsonElement element, String key) {
        require(element instanceof JsonPrimitive primitive && primitive.isString(), key + " must be a string");
        return element.getAsString();
    }

    private static int integer(JsonObject json, String key, int defaultValue) {
        if (!json.has(key)) return defaultValue;
        JsonElement element = json.get(key);
        require(element instanceof JsonPrimitive primitive && primitive.isNumber(), key + " must be a whole number");
        try {
            return element.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new IllegalArgumentException(key + " must be a whole number", e);
        }
    }

    private static List<String> strings(JsonObject json, String key, List<String> defaultValue) {
        if (!json.has(key)) return defaultValue;
        require(json.get(key).isJsonArray(), key + " must be a list of strings");
        JsonArray array = json.getAsJsonArray(key);
        List<String> values = new ArrayList<>(array.size());
        array.forEach(element -> values.add(string(element, key + " entry")));
        return values;
    }

    private static void requirePeerUrl(String peer) {
        URI uri;
        try {
            uri = new URI(peer);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Invalid peer URL '" + peer + "'", e);
        }
        require("http".equalsIgnoreCase(uri.getScheme())
                        && uri.getHost() != null && LOOPBACK_HOST.matcher(uri.getHost()).matches()
                        && uri.getPort() >= 1 && uri.getPort() <= 65535
                        && "/players".equals(uri.getRawPath())
                        && uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null,
                "Peer '" + peer + "' must be a loopback URL like http://127.0.0.1:25611/players");
    }

    private static void requireRange(String key, int value, int min, int max) {
        require(value >= min && value <= max, key + " must be between " + min + " and " + max);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }

    @Override
    public String toString() {
        return "PeerConfig[serverName=" + serverName + ", serverTag=" + serverTag + ", listenPort=" + listenPort
                + ", peers=" + peers + ", syncToken=<redacted>, pollIntervalSeconds=" + pollIntervalSeconds + "]";
    }
}
