package com.sennecools.tablist;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PeerConfigTest {

    @TempDir
    Path directory;

    @Test
    void missingFileOrSectionIsDisabledAndNotCreated() throws Exception {
        Path file = directory.resolve("bettertablist.json");
        assertEquals(PeerConfig.DISABLED, PeerConfig.load(file));
        assertFalse(Files.exists(file));
        assertFalse(PeerConfig.DISABLED.enabled());
        assertEquals(PeerConfig.DISABLED, load("{}"));
        assertEquals(PeerConfig.DISABLED, load("{\"peerSync\": {}}"));
    }

    @Test
    void readsEveryField() throws Exception {
        PeerConfig config = load("""
                {"peerSync": {
                  "serverName": "Survival", "serverTag": "S", "listenPort": 25610,
                  "peers": ["http://127.0.0.1:25611/players", "http://[::1]:25612/players"],
                  "syncToken": "secret", "pollIntervalSeconds": 5
                }}
                """);

        assertEquals(new PeerConfig("Survival", "S", 25610,
                List.of("http://127.0.0.1:25611/players", "http://[::1]:25612/players"), "secret", 5), config);
        assertTrue(config.enabled());
        assertFalse(config.toString().contains("secret"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ", \"syncToken\": \"\""})
    void tokenIsOptionalAndPollIntervalDefaultsToFiveSeconds(String token) throws Exception {
        PeerConfig config = load("{\"peerSync\": {\"listenPort\": 25610, \"serverName\": \"Survival\", \"serverTag\": \"S\""
                + token + "}}");

        assertTrue(config.enabled());
        assertEquals("", config.syncToken());
        assertEquals(5, config.pollIntervalSeconds());
    }

    @Test
    void peersAreCopied() {
        List<String> peers = new ArrayList<>(List.of("http://localhost:25611/players"));
        PeerConfig config = new PeerConfig("Survival", "S", 25610, peers, "secret", 5);
        peers.clear();

        assertEquals(1, config.peers().size());
        assertThrows(UnsupportedOperationException.class, () -> config.peers().clear());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://127.0.0.1:25611/players",
            "http://192.168.1.5:25611/players",
            "http://0.0.0.0:25611/players",
            "http://127.0.0.1.example.com:25611/players",
            "http://localhost.example.com:25611/players",
            "http://127.0.0.256:25611/players",
            "http://127.0.0.1@example.com:25611/players",
            "http://user@127.0.0.1:25611/players",
            "http://127.0.0.1/players",
            "http://127.0.0.1:0/players",
            "http://127.0.0.1:70000/players",
            "http://127.0.0.1:25611",
            "http://127.0.0.1:25611/other",
            "http://127.0.0.1:25611/players?x=1",
            "http://127.0.0.1:25611/players#x",
            "127.0.0.1:25611/players",
            "not a url",
            ""
    })
    void rejectsPeersThatAreNotLoopbackPlayerUrls(String peer) {
        assertThrows(IllegalArgumentException.class,
                () -> new PeerConfig("Survival", "S", 25610, List.of(peer), "secret", 5));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "[]",
            "{",
            "{\"peerSync\": null}",
            "{\"peerSync\": []}",
            "{\"peerSync\": {\"serverName\": 1}}",
            "{\"peerSync\": {\"syncToken\": null}}",
            "{\"peerSync\": {\"listenPort\": \"25610\"}}",
            "{\"peerSync\": {\"listenPort\": 1.5}}",
            "{\"peerSync\": {\"listenPort\": -1}}",
            "{\"peerSync\": {\"listenPort\": 65536}}",
            "{\"peerSync\": {\"listenPort\": 4294967296}}",
            "{\"peerSync\": {\"pollIntervalSeconds\": 0}}",
            "{\"peerSync\": {\"pollIntervalSeconds\": 3601}}",
            "{\"peerSync\": {\"peers\": \"http://127.0.0.1:25611/players\"}}",
            "{\"peerSync\": {\"peers\": [1]}}",
            "{\"peerSync\": {\"listenPort\": 25610, \"serverTag\": \"S\", \"syncToken\": \"secret\"}}",
            "{\"peerSync\": {\"listenPort\": 25610, \"serverName\": \"Survival\", \"syncToken\": \"secret\"}}",
            "{\"peerSync\": {\"listenPort\": 25610, \"serverName\": \"Survival\", \"serverTag\": \"S\", \"syncToken\": \"a b\"}}"
    })
    void rejectsInvalidFiles(String json) {
        assertThrows(IllegalArgumentException.class, () -> load(json));
    }

    private PeerConfig load(String json) throws Exception {
        return PeerConfig.load(Files.writeString(directory.resolve("bettertablist.json"), json));
    }
}
