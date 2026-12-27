package com.sennecools.tablist.config;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.sennecools.tablist.PeerConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class TabListConfigTest {

    @TempDir
    Path directory;

    @Test
    void freshConfigPreservesFtbDefaultAndOriginalAppearance() throws Exception {
        Path config = directory.resolve("tablist.toml");
        TabListConfig.load(config);

        assertEquals(NameFormattingProvider.FTB, TabListConfig.nameFormattingProvider);
        assertEquals("{name} &7#AFK", TabListConfig.displayNameFormat);
        assertFalse(TabListConfig.useSparkMetrics);
    }

    @Test
    void legacyConfigMigratesWithoutOverwritingNameFormat() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Files.writeString(config, """
                [appearance]
                display_name_format = "&6{name} &7#AFK"
                [ftbranks]
                enable_ftbranks_formatting = false
                """);
        TabListConfig.load(config);

        assertEquals(NameFormattingProvider.NONE, TabListConfig.nameFormattingProvider);
        assertEquals("&6{name} &7#AFK", TabListConfig.displayNameFormat);
        assertTrue(Files.readString(config).contains("enable_ftbranks_formatting = false"));
        TabListConfig.load(config);
        assertEquals(NameFormattingProvider.NONE, TabListConfig.nameFormattingProvider);
    }

    @Test
    void explicitLuckPermsProviderOverridesLegacySettingAndSupportsReload() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Files.writeString(config, """
                [appearance]
                name_formatting_provider = "lp"
                display_name_format = "{prefix}{name}{suffix}"
                [ftbranks]
                enable_ftbranks_formatting = true
                [performance]
                metrics_provider = "spark"
                """);
        TabListConfig.load(config);
        assertEquals(NameFormattingProvider.LP, TabListConfig.nameFormattingProvider);
        assertTrue(TabListConfig.useSparkMetrics);

        Files.writeString(config, """
                [appearance]
                name_formatting_provider = "NONE"
                """);
        TabListConfig.load(config);
        assertEquals(NameFormattingProvider.NONE, TabListConfig.nameFormattingProvider);
        assertFalse(TabListConfig.useSparkMetrics);
    }

    @Test
    void invalidProviderFallsBackAndParsingIsLocaleIndependent() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Files.writeString(config, """
                [appearance]
                name_formatting_provider = "unknown"
                [performance]
                metrics_provider = "unknown"
                """);
        TabListConfig.load(config);
        assertEquals(NameFormattingProvider.NONE, TabListConfig.nameFormattingProvider);
        assertFalse(TabListConfig.useSparkMetrics);

        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertEquals(NameFormattingProvider.LP, NameFormattingProvider.fromString(" lp "));
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    void generatedConfigExplainsUnitsProvidersAndAnimationWithMultilineFrames() throws Exception {
        Path config = directory.resolve("tablist.toml");
        TabListConfig.load(config);
        String generated = Files.readString(config);

        assertTrue(generated.contains("# Better TabList - config/tablist.toml"));
        assertTrue(generated.contains("/tablist reload"));
        assertTrue(generated.contains("MILLISECONDS"));
        assertTrue(generated.contains("SECONDS"));
        assertTrue(generated.contains("frames change every 2 seconds"));
        assertTrue(generated.contains("ftbranks.name_format overrides"));
        assertTrue(generated.contains("header = [\n") || generated.contains("header = [\r\n"));

        TabListConfig.load(config);
        assertEquals(generated, Files.readString(config), "Reloading a complete config must not rewrite it");
    }

    @Test
    void addsMissingGuidanceWhilePreservingCustomCommentsValuesAndExtraOptions() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Files.writeString(config, """
                # My custom appearance notes
                [appearance]
                # Keep our branding
                server_name = "Community Server"
                header = ["&aFirst #NSecond", "&bAnother frame"]
                display_name_format = "{prefix}{name}{suffix}"
                name_formatting_provider = "LP"
                custom_option = "keep me"
                """);
        TabListConfig.load(config);

        assertEquals("Community Server", TabListConfig.serverName);
        assertEquals(List.of("&aFirst #NSecond", "&bAnother frame"), TabListConfig.headerFrames);
        assertEquals("{prefix}{name}{suffix}", TabListConfig.displayNameFormat);
        assertEquals(NameFormattingProvider.LP, TabListConfig.nameFormattingProvider);
        try (CommentedFileConfig loaded = CommentedFileConfig.builder(config).sync().build()) {
            loaded.load();
            assertEquals(" My custom appearance notes", loaded.getComment("appearance"));
            assertEquals(" Keep our branding", loaded.getComment("appearance.server_name"));
            assertEquals("keep me", loaded.get("appearance.custom_option"));
            assertTrue(loaded.getComment("appearance.header").contains("one animation frame"));
        }
    }

    @Test
    void freshConfigHasSixTipsAndDisabledPeerSync() throws Exception {
        Path config = directory.resolve("tablist.toml");
        TabListConfig.load(config);

        List<String> commands = List.of("/today", "/event", "/rtp", "/bal", "/level", "/lagwatch scan");
        assertEquals(commands.size(), TabListConfig.footerTips.size());
        for (int i = 0; i < commands.size(); i++) {
            assertTrue(TabListConfig.footerTips.get(i).contains(commands.get(i)));
        }
        assertEquals(15, TabListConfig.tipIntervalSeconds);
        assertEquals(PeerConfig.DISABLED, TabListConfig.peerSync);
    }

    @Test
    void legacyCustomFooterStaysUntouchedAndGetsNoTips() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Files.writeString(config, """
                [appearance]
                footer = ["&aOur own footer"]
                """);
        TabListConfig.load(config);
        assertEquals(List.of("&aOur own footer"), TabListConfig.footerFrames);
        assertEquals(List.of(), TabListConfig.footerTips);

        TabListConfig.load(config);
        assertEquals(List.of("&aOur own footer"), TabListConfig.footerFrames);
        assertEquals(List.of(), TabListConfig.footerTips);
    }

    @Test
    void legacyStockFooterGetsDefaultTips() throws Exception {
        Path config = directory.resolve("tablist.toml");
        TabListConfig.load(config);
        List<String> defaultTips = TabListConfig.footerTips;
        try (CommentedFileConfig legacy = CommentedFileConfig.builder(config).sync().build()) {
            legacy.load();
            legacy.remove("appearance.footer_tips");
            legacy.save();
        }
        TabListConfig.load(config);
        assertEquals(defaultTips, TabListConfig.footerTips);
    }

    @Test
    void explicitTipsAreKeptEmptyDisablesAndIntervalIsClamped() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Files.writeString(config, """
                [appearance]
                footer = ["&aOur own footer"]
                footer_tips = ["&eVote daily"]
                tip_interval_seconds = 0
                """);
        TabListConfig.load(config);
        assertEquals(List.of("&eVote daily"), TabListConfig.footerTips);
        assertEquals(1, TabListConfig.tipIntervalSeconds);

        Files.writeString(config, """
                [appearance]
                footer_tips = []
                tip_interval_seconds = 9999
                """);
        TabListConfig.load(config);
        assertEquals(List.of(), TabListConfig.footerTips);
        assertEquals(3600, TabListConfig.tipIntervalSeconds);
    }

    @Test
    void rankGradientsAreEmptyByDefaultAndGenerateAnEditableTable() throws Exception {
        Path config = directory.resolve("tablist.toml");
        TabListConfig.load(config);
        assertEquals(Map.of(), TabListConfig.rankGradients);

        String generated = Files.readString(config);
        assertTrue(generated.lines().anyMatch("[rank_gradients]"::equals));
        assertTrue(generated.contains("# Example: owner = [\"#F6A6D8\", \"#8F7CFF\"]"));

        Files.writeString(config, generated.replace("[rank_gradients]",
                "[rank_gradients]\nowner = [\"#F6A6D8\", \"#8F7CFF\"]"));
        TabListConfig.load(config);
        assertEquals(Map.of("owner", List.of("#F6A6D8", "#8F7CFF")), TabListConfig.rankGradients);
    }

    @Test
    void rankGradientIdsAreLowercasedIndependentOfLocaleAndSurviveRewrite() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Files.writeString(config, """
                [rank_gradients]
                ADMIN = ["#F6A6D8", "#8f7cff"]
                "VIP.Plus" = ["#000000", "#FFFFFF"]
                """);
        Map<String, List<String>> expected = Map.of(
                "admin", List.of("#F6A6D8", "#8f7cff"),
                "vip.plus", List.of("#000000", "#FFFFFF"));

        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            TabListConfig.load(config);
            assertEquals(expected, TabListConfig.rankGradients);
        } finally {
            Locale.setDefault(original);
        }

        assertTrue(Files.readString(config).contains("\"VIP.Plus\" = ["));
        TabListConfig.load(config);
        assertEquals(expected, TabListConfig.rankGradients);
    }

    @Test
    void rankGradientsAreImmutableAndClearedWhenRemoved() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Files.writeString(config, "[rank_gradients]\nowner = [\"#F6A6D8\", \"#8F7CFF\"]\n");
        TabListConfig.load(config);
        Map<String, List<String>> gradients = TabListConfig.rankGradients;
        assertThrows(UnsupportedOperationException.class, () -> gradients.put("vip", List.of()));
        assertThrows(UnsupportedOperationException.class, () -> gradients.get("owner").set(0, "#000000"));

        Files.writeString(config, "[appearance]\nserver_name = \"No gradients\"\n");
        TabListConfig.load(config);
        assertEquals(Map.of(), TabListConfig.rankGradients);
    }

    @Test
    void invalidRankGradientsKeepPreviousSettingsAndDoNotRewriteToml() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Files.writeString(config, """
                [appearance]
                server_name = "Before"
                [rank_gradients]
                owner = ["#F6A6D8", "#8F7CFF"]
                """);
        TabListConfig.load(config);
        Map<String, List<String>> previous = TabListConfig.rankGradients;

        String colors = " = [\"#000000\", \"#FFFFFF\"]\n";
        List<String> invalid = List.of(
                "rank_gradients = 1\n",
                "[[rank_gradients]]\nowner" + colors,
                "[rank_gradients]\nowner = \"#000000\"\n",
                "[rank_gradients]\nowner = []\n",
                "[rank_gradients]\nowner = [\"#000000\"]\n",
                "[rank_gradients]\nowner = [\"#000000\", \"#777777\", \"#FFFFFF\"]\n",
                "[rank_gradients]\nowner = [\"#000000\", 1]\n",
                "[rank_gradients]\nowner = [\"#000000\", \"FFFFFF\"]\n",
                "[rank_gradients]\nowner = [\"#000000\", \"#FFF\"]\n",
                "[rank_gradients]\nowner = [\"#000000\", \"#GGGGGG\"]\n",
                "[rank_gradients]\nowner = [\"#000000\", \"#FFFFFF \"]\n",
                "[rank_gradients]\nvip.plus" + colors,
                "[rank_gradients]\n\" \"" + colors,
                "[rank_gradients]\nOwner" + colors + "owner" + colors,
                "[rank_gradients]\n" + "a".repeat(65) + colors,
                "[rank_gradients]\n" + ranks(129, colors));
        for (String gradients : invalid) {
            String changed = gradients + "[appearance]\nserver_name = \"After\"\n";
            Files.writeString(config, changed);
            assertThrows(IllegalArgumentException.class, () -> TabListConfig.load(config), gradients);
            assertEquals("Before", TabListConfig.serverName);
            assertSame(previous, TabListConfig.rankGradients);
            assertEquals(changed, Files.readString(config));
        }

        Files.writeString(config, "[rank_gradients]\n" + ranks(127, colors) + "a".repeat(64) + colors);
        TabListConfig.load(config);
        assertEquals(128, TabListConfig.rankGradients.size());
    }

    private static String ranks(int count, String colors) {
        return IntStream.range(0, count).mapToObj(i -> "rank" + i + colors).collect(Collectors.joining());
    }

    @Test
    void invalidFileKeepsAllPreviousSettingsAndDoesNotRewriteToml() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Path peers = directory.resolve("bettertablist.json");
        Files.writeString(config, "[appearance]\nserver_name = \"Before\"\n");
        Files.writeString(peers, """
                {"peerSync": {"serverName": "Survival", "serverTag": "S", "listenPort": 25610,
                  "peers": ["http://127.0.0.1:25611/players"], "syncToken": "secret", "pollIntervalSeconds": 5}}
                """);
        TabListConfig.load(config);
        PeerConfig previous = TabListConfig.peerSync;
        assertTrue(previous.enabled());

        String changed = "[appearance]\nserver_name = \"After\"\n";
        Files.writeString(config, changed);
        Files.writeString(peers, "{\"peerSync\": {\"listenPort\": 70000}}");
        assertThrows(IllegalArgumentException.class, () -> TabListConfig.load(config));
        assertEquals("Before", TabListConfig.serverName);
        assertSame(previous, TabListConfig.peerSync);
        assertEquals(changed, Files.readString(config));

        String wrongType = changed + "footer_tips = [1]\n";
        Files.writeString(config, wrongType);
        Files.delete(peers);
        assertThrows(ClassCastException.class, () -> TabListConfig.load(config));
        assertEquals("Before", TabListConfig.serverName);
        assertSame(previous, TabListConfig.peerSync);
        assertEquals(wrongType, Files.readString(config));
    }

    @Test
    void cosmeticsAreShownByDefaultAndExplained() throws Exception {
        Path config = directory.resolve("tablist.toml");
        TabListConfig.load(config);
        assertTrue(TabListConfig.showCosmetics);

        try (CommentedFileConfig generated = CommentedFileConfig.builder(config).sync().build()) {
            generated.load();
            assertEquals(true, generated.get("appearance.show_cosmetics"));
            assertTrue(generated.getComment("appearance.show_cosmetics").contains("{name}"));
        }
    }

    @Test
    void legacyCustomNameFormatGetsCosmeticsWithoutBeingRewritten() throws Exception {
        String format = "&8[ATM10] {rank_prefix}&f{name}&7{playtime}";
        Path config = directory.resolve("tablist.toml");
        Files.writeString(config, "[appearance]\nshow_cosmetics = false\n");
        TabListConfig.load(config);
        assertFalse(TabListConfig.showCosmetics);

        Files.writeString(config, """
                [appearance]
                # Our own name layout
                display_name_format = "%s"
                name_formatting_provider = "LP"
                footer = ["&aOur own footer"]
                custom_option = "keep me"
                [sorting]
                sort_mode = "RANK"
                """.formatted(format));
        TabListConfig.load(config);

        assertTrue(TabListConfig.showCosmetics);
        assertEquals(format, TabListConfig.displayNameFormat);
        assertEquals(NameFormattingProvider.LP, TabListConfig.nameFormattingProvider);
        assertEquals("RANK", TabListConfig.sortMode);
        try (CommentedFileConfig saved = CommentedFileConfig.builder(config).sync().build()) {
            saved.load();
            assertEquals(true, saved.get("appearance.show_cosmetics"));
            assertEquals(format, saved.get("appearance.display_name_format"));
            assertEquals(" Our own name layout", saved.getComment("appearance.display_name_format"));
            assertEquals(List.of("&aOur own footer"), saved.get("appearance.footer"));
            assertEquals("keep me", saved.get("appearance.custom_option"));
        }

        String migrated = Files.readString(config);
        TabListConfig.load(config);
        assertTrue(TabListConfig.showCosmetics);
        assertEquals(migrated, Files.readString(config), "Reloading a migrated config must not rewrite it");
    }

    @Test
    void cosmeticsOptOutSurvivesSaveAndCanBeTurnedBackOn() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Files.writeString(config, "[appearance]\nshow_cosmetics = false\n");
        TabListConfig.load(config);
        assertFalse(TabListConfig.showCosmetics);

        String saved = Files.readString(config);
        assertTrue(saved.contains("server_name = "), "Missing defaults must have been saved");
        assertTrue(saved.contains("show_cosmetics = false"));
        TabListConfig.load(config);
        assertFalse(TabListConfig.showCosmetics);
        assertEquals(saved, Files.readString(config));

        Files.writeString(config, saved.replace("show_cosmetics = false", "show_cosmetics = true"));
        TabListConfig.load(config);
        assertTrue(TabListConfig.showCosmetics);
    }

    @Test
    void failedReloadKeepsPreviousCosmeticsSettingAndDoesNotRewriteToml() throws Exception {
        Path config = directory.resolve("tablist.toml");
        Path peers = directory.resolve("bettertablist.json");
        Files.writeString(config, "[appearance]\nserver_name = \"Before\"\nshow_cosmetics = false\n");
        TabListConfig.load(config);

        for (String wrongType : List.of("\"true\"", "1", "[true]")) {
            String changed = "[appearance]\nserver_name = \"After\"\nshow_cosmetics = " + wrongType + "\n";
            Files.writeString(config, changed);
            assertThrows(ClassCastException.class, () -> TabListConfig.load(config), wrongType);
            assertFalse(TabListConfig.showCosmetics);
            assertEquals("Before", TabListConfig.serverName);
            assertEquals(changed, Files.readString(config));
        }

        String enabled = "[appearance]\nserver_name = \"After\"\nshow_cosmetics = true\n";
        Files.writeString(config, enabled);
        Files.writeString(peers, "{\"peerSync\": {\"listenPort\": 70000}}");
        assertThrows(IllegalArgumentException.class, () -> TabListConfig.load(config));
        assertFalse(TabListConfig.showCosmetics);
        assertEquals(enabled, Files.readString(config));

        Files.delete(peers);
        TabListConfig.load(config);
        assertTrue(TabListConfig.showCosmetics);
        assertEquals("After", TabListConfig.serverName);
    }
}
