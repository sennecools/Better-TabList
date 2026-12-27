package com.sennecools.tablist;

import com.sennecools.tablist.TabNameRenderer.Decoration;
import com.sennecools.tablist.TabNameRenderer.Input;
import com.sennecools.tablist.TabNameRenderer.Literal;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
//? if fabric {
import com.mojang.authlib.GameProfile;
import com.sennecools.tablist.config.NameFormattingProvider;
import com.sennecools.tablist.config.TabListConfig;
import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stats;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
//?}

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
//? if fabric {
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
//?}

class TabNameWidthTest {

    private static final String CROWN = "\u265B";
    private static final String TRIDENT = new String(Character.toChars(0x1F531));
    private static final String LONG_TITLE = "Professionally AFK";
    private static final String LONG_NICKNAME = "A_Very_Long_Nickname_Of_30_Cha";
    private static final int TWO_COLUMNS = 273;

    private static Input row(String line, String name, String badge, String title) {
        return new Input(line, new Literal(name, List.of(0xFF0000, 0x0000FF)), decoration(badge, title), true, false);
    }

    private static Decoration decoration(String badge, String title) {
        int length = title.codePointCount(0, title.length());
        return new Decoration(new Literal(badge, List.of(0xFFD700)),
                new Literal(title, IntStream.range(0, length).mapToObj(i -> 0x100000 + i).toList()));
    }

    private static String live(String rank, int hours) {
        return "&8[ATM10] " + rank + " &f" + TabNameRenderer.NAME + "&7  " + hours + "h";
    }

    private static Component drawn(Input input) {
        return TabListVariables.parseColoredText(TabNameRenderer.render(input));
    }

    private static String text(Input input) {
        return drawn(input).getString();
    }

    private static int width(Input input) {
        return TabNameWidth.width(drawn(input));
    }

    private static Input shorten(Input input, String profileName) {
        return TabNameWidth.shorten(input, profileName, TWO_COLUMNS);
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "1, 1", "20, 1", "21, 2", "26, 2", "40, 2", "41, 3", "60, 3", "61, 4", "80, 4", "81, 4", "500, 4"})
    void vanillaAddsAColumnForEveryTwentyOfAtMostEightyPlayers(int listed, int columns) {
        assertEquals(columns, TabNameWidth.columns(listed));
    }

    @Test
    void columnsShareTheListWidthAndOneColumnHasNoLimit() {
        assertEquals(Integer.MAX_VALUE, TabNameWidth.budget(20));
        assertEquals(TWO_COLUMNS, TabNameWidth.budget(21));
        assertEquals(174, TabNameWidth.budget(60));
        assertEquals(125, TabNameWidth.budget(80));
    }

    // Widths taken from the textures of the 1.21.1 client.
    @ParameterizedTest
    @CsvSource({"[ATM10] [Prudentium] SixteenCharName_, 198", "Professionally AFK, 95", "WWWWMMMMWWWWMMMM, 96",
            "iIl1.|@~ kf, 47", "\u2026, 8"})
    void asciiIsAsWideAsInVanilla(String text, int width) {
        assertEquals(width, TabNameWidth.width(Component.literal(text)));
        assertEquals(width + text.length(), TabNameWidth.width(TabListVariables.parseColoredText("\u00A7l" + text)));
        assertEquals(width, TabNameWidth.width(TabListVariables.parseColoredText("\u00A7l\u00A7a\u00A7n" + text)));
    }

    @Test
    void otherCharactersCountOnceAtTheWidthOfAWideGlyph() {
        assertEquals(9, TabNameWidth.width(Component.literal(CROWN)));
        assertEquals(9, TabNameWidth.width(Component.literal(TRIDENT)));
        assertEquals(10, TabNameWidth.width(TabListVariables.parseColoredText("\u00A7l" + TRIDENT)));
    }

    @Test
    void rowThatFitsStaysTheSame() {
        Input short_ = row(live("&c[Owner]", 12), "Amber", CROWN, "Mythic");
        Input long_ = row(live("&2[Prudentium]", 16000), "SixteenCharName_", CROWN, LONG_TITLE);

        assertSame(short_, shorten(short_, "Amber"));
        assertTrue(text(short_).contains(CROWN + " Mythic "));
        assertSame(long_, TabNameWidth.shorten(long_, "SixteenCharName_", TabNameWidth.budget(20)));
    }

    @ParameterizedTest
    @CsvSource({"&2[Prudentium], SixteenCharName_, 266, ''", "&2[Prudentium], SixteenCharName_, 16000, ''",
            "&2[Prudentium], WWWWMMMMWWWWMMMM, 0, 'Prof\u2026 '", "&2[Prudentium], Ember_Long_Name, 8, 'Profe\u2026 '",
            "&2[Prudentium], Kestrel, 1, 'Professionally A\u2026 '", "<gradient:#54B77E:#A6E3A1>&l[Prudentium]</gradient>, Larch, 1, 'Professionally\u2026 '"})
    void longRowsLoseTitleTextOnly(String rank, String name, int hours, String title) {
        Input shown = shorten(row(live(rank, hours), name, CROWN, LONG_TITLE), name);

        assertEquals("[ATM10] [Prudentium] " + CROWN + " " + title + name + "  " + hours + "h", text(shown));
        assertTrue(width(shown) <= TWO_COLUMNS, () -> text(shown) + " is " + width(shown));
    }

    @Test
    void keptTitleLettersKeepTheirColorsAndTheEllipsisContinuesThem() {
        Input shown = shorten(row(live("&2[Prudentium]", 1), "Kestrel", CROWN, LONG_TITLE), "Kestrel");
        List<Integer> colors = new ArrayList<>();
        drawn(shown).visit((style, part) -> {
            if (style.getColor() != null && style.getColor().getValue() >> 8 == 0x1000) {
                colors.add(style.getColor().getValue() & 0xFF);
            }
            return Optional.empty();
        }, Style.EMPTY);

        assertEquals(IntStream.range(0, "Professionally A\u2026".length()).boxed().toList(), colors);
        assertEquals(decoration(CROWN, "").badge(), shown.decoration().badge());
    }

    @Test
    void titleWithoutOwnColorsKeepsTheDefault() {
        Input input = new Input(live("&2[Prudentium]", 1), new Literal("Kestrel", List.of()),
                new Decoration(Literal.EMPTY, new Literal(LONG_TITLE.repeat(2), List.of())), true, false);

        assertEquals(List.of(), shorten(input, "Kestrel").decoration().title().rgb());
        assertTrue(text(shorten(input, "Kestrel")).contains("\u2026 Kestrel"));
    }

    @Test
    void cutTitleHasNoHalfCharacterOrSpaceBeforeTheEllipsis() {
        for (int letters = 0; letters < 12; letters++) {
            String title = "x".repeat(letters) + " " + TRIDENT.repeat(3) + " " + TRIDENT.repeat(40);
            Input shown = shorten(row(live("&2[Prudentium]", 1), "Kestrel", CROWN, title), "Kestrel");

            assertTrue(width(shown) <= TWO_COLUMNS);
            String kept = shown.decoration().title().text();
            assertTrue(kept.endsWith("\u2026") && !kept.endsWith(" \u2026"), kept);
            assertTrue(kept.codePoints().noneMatch(c -> Character.getType(c) == Character.SURROGATE), kept);
        }
    }

    @Test
    void longNicknameIsCutLastAndRealNameNever() {
        Input nicked = row(live("&2[Prudentium]", 16000), LONG_NICKNAME, CROWN, LONG_TITLE);
        Input shown = shorten(nicked, "Larch");

        assertTrue(width(shown) <= TWO_COLUMNS);
        assertEquals("[ATM10] [Prudentium] " + CROWN + " A_Very_Long_Nickn\u2026  16000h", text(shown));
        assertEquals(nicked.name().rgb(), shown.name().rgb());

        Input real = shorten(nicked, LONG_NICKNAME);
        assertEquals("[ATM10] [Prudentium] " + CROWN + " " + LONG_NICKNAME + "  16000h", text(real));
    }

    @Test
    void nicknameStaysRecognizableWhenNothingFits() {
        Input nicked = row(live("&2[Prudentium]", 16000), LONG_NICKNAME, "", "");

        assertEquals("A_Very_L\u2026", TabNameWidth.shorten(nicked, "Larch", TabNameWidth.budget(80)).name().text());
        Input brief = row(live("&2[Prudentium]", 16000), "Lexi", "", "");
        assertSame(brief, TabNameWidth.shorten(brief, "Larch", TabNameWidth.budget(80)));
    }

    @Test
    void nicknameIsCutWithoutCosmeticsToo() {
        Input nicked = new Input("&l" + live("&2&l[Prudentium]", 16000).replace("&f", "&f&l"),
                new Literal(LONG_NICKNAME, List.of()), Decoration.EMPTY, false, false);
        Input shown = shorten(nicked, "Larch");

        assertTrue(shown.name().text().startsWith("A_Very_L") && shown.name().text().endsWith("\u2026"));
        assertTrue(width(shown) <= TWO_COLUMNS && width(shown) > TWO_COLUMNS - 9, () -> text(shown) + width(shown));
    }

    @Test
    void templateThatPlacesTitleOrBadgeIsLeftAlone() {
        for (String mark : List.of(TabNameRenderer.TITLE, TabNameRenderer.BADGE)) {
            Input placed = new Input(live("&2[Prudentium] " + mark, 16000), new Literal(LONG_NICKNAME, List.of()),
                    decoration(CROWN, LONG_TITLE.repeat(3)), false, false);
            assertSame(placed, shorten(placed, "Larch"));
        }
    }

    @Test
    void afkRowIsCutTheSameAndStaysGrey() {
        Input row = row(live("&2&l[Prudentium]", 1), "Kestrel", CROWN, LONG_TITLE);
        Input shown = shorten(new Input(row.line(), row.name(), row.decoration(), true, true), "Kestrel");

        assertTrue(width(shown) <= TWO_COLUMNS);
        assertTrue(TabNameRenderer.render(shown).startsWith("\u00A77[ATM10]"));
        assertEquals(0, TabNameRenderer.render(shown).lastIndexOf('\u00A7'));
        assertTrue(text(shown).contains("\u2026 Kestrel  1h"));
    }

    //? if fabric {
    @Nested
    class OnAServer {

        private final String previousFormat = TabListConfig.displayNameFormat;
        private final boolean previousShowCosmetics = TabListConfig.showCosmetics;
        private final boolean previousAfk = TabListConfig.afkEnabled;
        private final NameFormattingProvider previousProvider = TabListConfig.nameFormattingProvider;
        private final String previousSortMode = TabListConfig.sortMode;
        private final Map<String, List<String>> previousGradients = TabListConfig.rankGradients;
        private final int previousUpdateInterval = TabListConfig.updateInterval;
        private final PeerConfig previousPeerSync = TabListConfig.peerSync;
        private final TabListUpdater previousUpdater = TabListUpdater.INSTANCE;

        private final List<ServerPlayer> online = new ArrayList<>();
        private final Map<UUID, NameCosmetics> cosmetics = new HashMap<>();
        private final Map<UUID, String> nicknames = new HashMap<>();
        private final List<Set<ServerPlayer>> namePackets = new ArrayList<>();
        private final List<List<PeerSnapshot.Player>> publishes = new ArrayList<>();
        private List<PeerSnapshot> snapshots = List.of();
        private int tick;

        private MockedConstruction<ClientboundPlayerInfoUpdatePacket> infoPackets;
        private MockedStatic<BetterLevelingIntegration> leveling;
        private MockedStatic<FTBEssentialsIntegration> essentials;
        private MinecraftServer server;
        private TabListUpdater updater;
        private ServerPlayer longest;
        private ServerPlayer nicked;

        @BeforeAll
        static void bootstrapMinecraft() {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
        }

        @BeforeEach
        void startServerWithTwentyPlayers() {
            TabListConfig.displayNameFormat = "&8[ATM10] &2[Prudentium] &f{name}&7{playtime}";
            TabListConfig.showCosmetics = true;
            TabListConfig.afkEnabled = false;
            TabListConfig.nameFormattingProvider = NameFormattingProvider.NONE;
            TabListConfig.sortMode = "NONE";
            TabListConfig.rankGradients = Map.of();
            TabListConfig.updateInterval = Integer.MAX_VALUE;
            TabListConfig.peerSync = PeerConfig.DISABLED;

            server = mock(MinecraftServer.class);
            PlayerList playerList = mock(PlayerList.class);
            when(server.getPlayerList()).thenReturn(playerList);
            when(playerList.getPlayers()).thenReturn(online);
            when(playerList.getPlayerCount()).thenAnswer(call -> online.size());
            when(server.getScoreboard()).thenReturn(new ServerScoreboard(server));
            updater = new TabListUpdater();

            leveling = mockStatic(BetterLevelingIntegration.class, call -> "cosmetics".equals(call.getMethod().getName())
                    ? cosmetics.getOrDefault(call.getArgument(0, UUID.class), NameCosmetics.EMPTY)
                    : call.callRealMethod());
            essentials = mockStatic(FTBEssentialsIntegration.class, call -> call.getArguments().length == 1
                    ? nicknames.getOrDefault(call.getArgument(0, ServerPlayer.class).getUUID(), "")
                    : call.callRealMethod());
            infoPackets = mockConstruction(ClientboundPlayerInfoUpdatePacket.class, (packet, context) -> {
                if (context.arguments().size() == 2) {
                    namePackets.add(Set.copyOf(((Collection<?>) context.arguments().get(1)).stream()
                            .map(ServerPlayer.class::cast).toList()));
                }
            });

            longest = join("SixteenCharName_");
            cosmetics.put(longest.getUUID(), new NameCosmetics(LONG_TITLE, CROWN, List.of(0xFF0000, 0x0000FF)));
            nicked = join("Larch");
            nicknames.put(nicked.getUUID(), LONG_NICKNAME);
            ServerPlayer shorter = join("Amber");
            cosmetics.put(shorter.getUUID(), new NameCosmetics("Mythic", CROWN, List.of(0xFF0000)));
            while (online.size() < 20) {
                join("Player" + online.size());
            }
        }

        @AfterEach
        void restoreSharedState() {
            infoPackets.close();
            essentials.close();
            leveling.close();
            TabListConfig.displayNameFormat = previousFormat;
            TabListConfig.showCosmetics = previousShowCosmetics;
            TabListConfig.afkEnabled = previousAfk;
            TabListConfig.nameFormattingProvider = previousProvider;
            TabListConfig.sortMode = previousSortMode;
            TabListConfig.rankGradients = previousGradients;
            TabListConfig.updateInterval = previousUpdateInterval;
            TabListConfig.peerSync = previousPeerSync;
            TabListUpdater.INSTANCE = previousUpdater;
        }

        @Test
        void onlyRowsThatDoNotFitAreSentWhenTheTwentyFirstPlayerComesAndGoes() {
            ticks(5);
            assertEquals(List.of(Set.copyOf(online)), namePackets);
            String full = shown(longest);
            assertEquals("[ATM10] [Prudentium] " + CROWN + " " + LONG_TITLE + " SixteenCharName_  16000h", full);

            for (int round = 0; round < 3; round++) {
                namePackets.clear();
                ServerPlayer guest = join("Guest");
                ticks(5);
                assertEquals(List.of(Set.of(longest, nicked, guest)), namePackets);
                assertEquals("[ATM10] [Prudentium] " + CROWN + " SixteenCharName_  16000h", shown(longest));
                assertEquals("[ATM10] [Prudentium] A_Very_Long_Nicknam\u2026  16000h", shown(nicked));

                namePackets.clear();
                leave(guest);
                ticks(5);
                assertEquals(List.of(Set.of(longest, nicked)), namePackets);
                assertEquals(full, shown(longest));
                assertEquals("[ATM10] [Prudentium] " + LONG_NICKNAME + "  16000h", shown(nicked));
            }
        }

        @Test
        void linkedPlayersCountAsRowsAndReceiveNamesThatFitBesideTagRankAndPlaytime() {
            try (MockedStatic<TabListVariables> variables = mockStatic(TabListVariables.class, CALLS_REAL_METHODS)) {
                variables.when(() -> TabListVariables.peerPrefix(any())).thenReturn("\u00A72\u00A7l[Prudentium]");
                linkPeers();
                ticks(20);
                assertEquals(1, publishes.size());
                assertEquals(CROWN + " " + LONG_TITLE + " SixteenCharName_", styledText(longest));

                snapshots = List.of(new PeerSnapshot("lobby", "Lobby", List.of(
                        new PeerSnapshot.Player(uuid("Tia"), "Tia", 1))));
                ticks(10);
                assertEquals(2, publishes.size());
                assertEquals(CROWN + " SixteenCharName_", styledText(longest));
                assertTrue(styledText(nicked).matches("A_Very_L\\w*\u2026"), styledText(nicked));
                assertTrue(linkedWidth(nicked) <= TWO_COLUMNS && linkedWidth(nicked) > TWO_COLUMNS - 9);
                assertFalse(shown(longest).contains("Prof"));

                snapshots = List.of(new PeerSnapshot("lobby", "Lobby", List.of()));
                ticks(10);
                assertEquals(3, publishes.size());
                assertEquals(CROWN + " " + LONG_TITLE + " SixteenCharName_", styledText(longest));
                assertEquals(LONG_NICKNAME, styledText(nicked));
                assertTrue(shown(longest).contains(LONG_TITLE));
            }
        }

        @Test
        void linkedNameIsCutWhenOnlyTheLinkedRowIsTooLong() {
            TabListConfig.displayNameFormat = "{name}";
            try (MockedStatic<TabListVariables> variables = mockStatic(TabListVariables.class, CALLS_REAL_METHODS)) {
                variables.when(() -> TabListVariables.peerPrefix(any())).thenReturn("\u00A72\u00A7l[Prudentium]");
                linkPeers();
                ticks(20);
                namePackets.clear();
                ServerPlayer guest = join("Guest");
                ticks(5);

                assertEquals(List.of(Set.of(guest)), namePackets);
                assertEquals(CROWN + " " + LONG_TITLE + " SixteenCharName_", shown(longest));
                assertEquals(CROWN + " SixteenCharName_", styledText(longest));

                leave(guest);
                ticks(5);
                assertEquals(CROWN + " " + LONG_TITLE + " SixteenCharName_", styledText(longest));
            }
        }

        @Test
        void idleRowsInTwoColumnsAreNotRenderedAgain() {
            join("Guest");
            linkPeers();
            ticks(20);
            namePackets.clear();
            publishes.clear();
            try (MockedStatic<TabNameRenderer> renderer = mockStatic(TabNameRenderer.class, CALLS_REAL_METHODS)) {
                ticks(500);

                renderer.verify(() -> TabNameRenderer.render(any()), never());
            }
            assertEquals(List.of(), namePackets);
            assertEquals(List.of(), publishes);
        }

        @Test
        void changedTitleIsFittedAgain() {
            join("Guest");
            ticks(5);
            namePackets.clear();

            cosmetics.put(longest.getUUID(), new NameCosmetics("Ox", CROWN, List.of()));
            ticks(5);

            assertEquals(List.of(Set.of(longest)), namePackets);
            assertEquals("[ATM10] [Prudentium] " + CROWN + " Ox SixteenCharName_  16000h", shown(longest));
        }

        @Test
        void displayNameThatAsksForTheTabNameSeesTheWholeTitle() {
            ServerPlayer kestrel = join("Kestrel");
            cosmetics.put(kestrel.getUUID(), new NameCosmetics(LONG_TITLE, "", List.of()));
            when(kestrel.getDisplayName()).thenAnswer(call -> {
                assertTrue(shown(kestrel).contains(LONG_TITLE));
                return TabListVariables.parseColoredText("\u00A7b" + LONG_TITLE + "\u00A7r Kestrel");
            });

            for (int scan = 0; scan < 2; scan++) {
                Literal title = TabListVariables.nameInput(kestrel).decoration().title();
                assertTrue(title.text().startsWith("Prof") && title.text().endsWith("\u2026"), title.text());
                assertEquals(Set.of(0x55FFFF), Set.copyOf(title.rgb()));
            }
        }

        private String shown(ServerPlayer player) {
            return TabListVariables.parseColoredText(TabListVariables.resolveDisplayName(player)).getString();
        }

        private PeerSnapshot.Player published(ServerPlayer player) {
            return publishes.get(publishes.size() - 1).stream()
                    .filter(row -> row.uuid().equals(player.getUUID())).findFirst().orElseThrow();
        }

        private String styledText(ServerPlayer player) {
            return TabListVariables.parseColoredText(published(player).styledName()).getString();
        }

        private int linkedWidth(ServerPlayer player) {
            return TabNameWidth.width(VirtualRosterPackets.displayName(
                    VirtualRoster.Entry.of(player.getUUID(), "Survival", published(player))));
        }

        private void ticks(int count) {
            for (int i = 0; i < count; i++) {
                tick++;
                when(server.getTickCount()).thenReturn(tick);
                updater.onServerTick(server);
            }
        }

        private void linkPeers() {
            TabListConfig.peerSync = new PeerConfig("survival", "Survival", 1, List.of(), "", 5);
            PeerSync peerSync = mock(PeerSync.class);
            when(peerSync.snapshots()).thenAnswer(call -> snapshots);
            doAnswer(call -> publishes.add(call.getArgument(0))).when(peerSync).publish(any());
            try {
                Field field = TabListUpdater.class.getDeclaredField("peerSync");
                field.setAccessible(true);
                field.set(updater, peerSync);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }

        private static UUID uuid(String name) {
            return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        }

        private void leave(ServerPlayer player) {
            online.remove(player);
            updater.onPlayerLogout(player);
        }

        private ServerPlayer join(String name) {
            UUID uuid = uuid(name);
            ServerStatsCounter stats = mock(ServerStatsCounter.class);
            when(stats.getValue(Stats.CUSTOM.get(Stats.PLAY_TIME))).thenReturn(16_000 * 72_000);
            ServerPlayer player = mock(ServerPlayer.class);
            when(player.getUUID()).thenReturn(uuid);
            when(player.getGameProfile()).thenReturn(new GameProfile(uuid, name));
            when(player.getStats()).thenReturn(stats);
            player.connection = mock(ServerGamePacketListenerImpl.class);
            //? if >=1.21.9 {
            /*ServerLevel level = mock(ServerLevel.class);
            when(level.getServer()).thenReturn(server);
            when(player.level()).thenReturn(level);*/
            //?} else {
            when(player.getServer()).thenReturn(server);
            //?}
            online.add(player);
            return player;
        }
    }
    //?}
}
