package com.sennecools.tablist;

import com.betterleveling.api.BetterLevelingAPI;
import com.betterleveling.api.PlayerProgressionView;
import com.betterleveling.api.internal.ProgressionViewSource;
import com.simpleeconomy.api.SimpleEconomyAPI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerPlaceholdersTest {

    private static final String ECONOMY = "simpleeconomy";
    private static final String LEVELING = "betterleveling";
    private static final String ECONOMY_JAR = "SIMPLEECONOMY_JAR";
    private static final String LEVELING_JAR = "BETTERLEVELING_JAR";

    private static final String TEMPLATE =
            "[{balance}|{balance_formatted}|{level}|{xp}|{star}|{title}|{badge}]";
    private static final String NOTHING = "[||||||]";
    private static final String ECONOMY_ONLY = "[123450|1,234.50 coins|||||]";
    private static final String LEVELING_ONLY = "[||42|1234567|3|Archmage|*]";
    private static final String BOTH = "[123450|1,234.50 coins|42|1234567|3|Archmage|*]";

    private static final UUID ALEX = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID UNKNOWN = UUID.fromString("00000000-0000-0000-0000-000000000003");

    private static final Progress ALEX_PROGRESS = new Progress(42, 1_234_567L, 3, "Archmage", "*");
    private static final ClassLoader STUBS = PlayerPlaceholdersTest.class.getClassLoader();

    @Test
    void absentModsLeaveValuesEmptyEvenWhenApisAreRunning() throws Exception {
        try (var economy = installEconomy(STUBS, Map.of(ALEX, 123_450L));
             var leveling = installLeveling(STUBS, Map.of(ALEX, ALEX_PROGRESS))) {
            assertEquals(NOTHING, PlayerPlaceholders.load(id -> false, STUBS).expand(TEMPLATE, ALEX));
        }
    }

    @Test
    void economyAloneFillsOnlyBalances() throws Exception {
        try (var economy = installEconomy(STUBS, Map.of(ALEX, 123_450L));
             var leveling = installLeveling(STUBS, Map.of(ALEX, ALEX_PROGRESS))) {
            assertEquals(ECONOMY_ONLY, PlayerPlaceholders.load(ECONOMY::equals, STUBS).expand(TEMPLATE, ALEX));
        }
    }

    @Test
    void levelingAloneFillsOnlyProgression() throws Exception {
        try (var economy = installEconomy(STUBS, Map.of(ALEX, 123_450L));
             var leveling = installLeveling(STUBS, Map.of(ALEX, ALEX_PROGRESS))) {
            assertEquals(LEVELING_ONLY, PlayerPlaceholders.load(LEVELING::equals, STUBS).expand(TEMPLATE, ALEX));
        }
    }

    @Test
    void bothModsFillEveryPlaceholderAndEveryOccurrence() throws Exception {
        try (var economy = installEconomy(STUBS, Map.of(ALEX, 123_450L));
             var leveling = installLeveling(STUBS, Map.of(ALEX, ALEX_PROGRESS))) {
            PlayerPlaceholders placeholders = PlayerPlaceholders.load(id -> true, STUBS);

            assertEquals(BOTH, placeholders.expand(TEMPLATE, ALEX));
            assertEquals("42 42 {name} {rank} #AFK &a", placeholders.expand("{level} {level} {name} {rank} #AFK &a", ALEX));
        }
    }

    @Test
    void guardNeverTouchesClassesOfModsThatAreNotLoaded() {
        TrackingLoader none = new TrackingLoader(name -> false);
        PlayerPlaceholders.load(id -> false, none).expand(TEMPLATE, ALEX);
        assertEquals(List.of(), none.requested);

        TrackingLoader economyOnly = new TrackingLoader(name -> false);
        PlayerPlaceholders.load(ECONOMY::equals, economyOnly).expand(TEMPLATE, ALEX);
        assertTrue(economyOnly.requested.stream().allMatch(name -> name.startsWith("com.simpleeconomy.")),
                economyOnly.requested.toString());

        TrackingLoader levelingOnly = new TrackingLoader(name -> false);
        PlayerPlaceholders.load(LEVELING::equals, levelingOnly).expand(TEMPLATE, ALEX);
        assertTrue(levelingOnly.requested.stream().allMatch(name -> name.startsWith("com.betterleveling.")),
                levelingOnly.requested.toString());
    }

    @Test
    void loadedModWithMissingApiClassesLeavesValuesEmpty() {
        TrackingLoader missing = new TrackingLoader(
                name -> name.startsWith("com.simpleeconomy.") || name.startsWith("com.betterleveling."));

        assertEquals(NOTHING, PlayerPlaceholders.load(id -> true, missing).expand(TEMPLATE, ALEX));
    }

    @Test
    void valuesBelongToTheRequestedUuid() throws Exception {
        try (var economy = installEconomy(STUBS, Map.of(ALEX, 123_450L, STEVE, 5L));
             var leveling = installLeveling(STUBS,
                     Map.of(ALEX, ALEX_PROGRESS, STEVE, new Progress(7, 9L, 0, "Novice", "+")))) {
            PlayerPlaceholders placeholders = PlayerPlaceholders.load(id -> true, STUBS);

            assertEquals(BOTH, placeholders.expand(TEMPLATE, ALEX));
            assertEquals("[5|0.05 coins|7|9|0|Novice|+]", placeholders.expand(TEMPLATE, STEVE));
            assertEquals("[0|0.00 coins|||||]", placeholders.expand(TEMPLATE, UNKNOWN));
        }
    }

    @Test
    void unequippedCosmeticsAreEmpty() throws Exception {
        try (var leveling = installLeveling(STUBS, Map.of(ALEX, new Progress(1, 0L, 0, null, null)))) {
            assertEquals("[||1|0|0||]", PlayerPlaceholders.load(LEVELING::equals, STUBS).expand(TEMPLATE, ALEX));
        }
    }

    @Test
    void inactiveApisAreEmptyAndAreLookedUpOnEveryExpansion() throws Exception {
        PlayerPlaceholders placeholders = PlayerPlaceholders.load(id -> true, STUBS);
        assertEquals(NOTHING, placeholders.expand(TEMPLATE, ALEX));

        try (var economy = installEconomy(STUBS, Map.of(ALEX, 123_450L));
             var leveling = installLeveling(STUBS, Map.of(ALEX, ALEX_PROGRESS))) {
            assertEquals(BOTH, placeholders.expand(TEMPLATE, ALEX));
        }

        assertEquals(NOTHING, placeholders.expand(TEMPLATE, ALEX));
    }

    @Test
    void failingEconomyDoesNotBreakProgression() throws Exception {
        try (var economy = install(STUBS, "com.simpleeconomy.api.internal.ApiInstaller",
                SimpleEconomyAPI.class.getName(), (proxy, method, args) -> {
                    throw new IllegalStateException("economy failure");
                });
             var leveling = installLeveling(STUBS, Map.of(ALEX, ALEX_PROGRESS))) {
            assertEquals(LEVELING_ONLY, PlayerPlaceholders.load(id -> true, STUBS).expand(TEMPLATE, ALEX));
        }
    }

    @Test
    void failingProgressionDoesNotBreakEconomy() throws Exception {
        try (var economy = installEconomy(STUBS, Map.of(ALEX, 123_450L));
             var leveling = install(STUBS, "com.betterleveling.api.internal.ApiInstaller",
                     ProgressionViewSource.class.getName(), (proxy, method, args) -> {
                         throw new IllegalStateException("progression failure");
                     })) {
            assertEquals(ECONOMY_ONLY, PlayerPlaceholders.load(id -> true, STUBS).expand(TEMPLATE, ALEX));
        }
    }

    @Test
    void incompatibleEconomySignatureLeavesBalancesEmpty(@TempDir Path directory) throws Exception {
        compile(directory, "com/simpleeconomy/api/SimpleEconomyAPI.java", """
                package com.simpleeconomy.api;
                public interface SimpleEconomyAPI {
                    static java.util.Optional<SimpleEconomyAPI> getIfAvailable() { return java.util.Optional.empty(); }
                    int getBalance(java.util.UUID player);
                    String format(int amount);
                }
                """);
        TrackingLoader withoutEconomyStub = new TrackingLoader(name -> name.startsWith("com.simpleeconomy."));

        try (URLClassLoader loader = new URLClassLoader(new URL[]{directory.toUri().toURL()}, withoutEconomyStub);
             var leveling = installLeveling(STUBS, Map.of(ALEX, ALEX_PROGRESS))) {
            assertEquals(LEVELING_ONLY, PlayerPlaceholders.load(id -> true, loader).expand(TEMPLATE, ALEX));
        }
    }

    @Test
    void valuesFollowTheRunningModsWithoutReloading() throws Exception {
        Map<UUID, Long> balances = new HashMap<>(Map.of(ALEX, 123_450L));
        Map<UUID, Progress> players = new HashMap<>(Map.of(ALEX, ALEX_PROGRESS));
        try (var economy = installEconomy(STUBS, balances); var leveling = installLeveling(STUBS, players)) {
            PlayerPlaceholders placeholders = PlayerPlaceholders.load(id -> true, STUBS);
            assertEquals(BOTH, placeholders.expand(TEMPLATE, ALEX));
            assertEquals(42, placeholders.level(ALEX));

            balances.put(ALEX, 99L);
            players.put(ALEX, new Progress(43, 5L, 3, "Archmage", "*"));

            assertEquals("[99|0.99 coins|43|5|3|Archmage|*]", placeholders.expand(TEMPLATE, ALEX));
            assertEquals(43, placeholders.level(ALEX));
        }
    }

    @Test
    void xpKeepsLongPrecision() throws Exception {
        try (var leveling = installLeveling(STUBS, Map.of(ALEX, new Progress(1, Long.MAX_VALUE, 0, null, null)))) {
            assertEquals("9223372036854775807", PlayerPlaceholders.load(LEVELING::equals, STUBS).expand("{xp}", ALEX));
        }
    }

    @Test
    void levelBelongsToTheRequestedUuidAndIsZeroForUnknownPlayers() throws Exception {
        try (var leveling = installLeveling(STUBS,
                Map.of(ALEX, ALEX_PROGRESS, STEVE, new Progress(7, 9L, 0, null, null)))) {
            PlayerPlaceholders placeholders = PlayerPlaceholders.load(LEVELING::equals, STUBS);

            assertEquals(42, placeholders.level(ALEX));
            assertEquals(7, placeholders.level(STEVE));
            assertEquals(0, placeholders.level(UNKNOWN));
        }
    }

    @Test
    void levelIsZeroWithoutAUsableLevelingApi() throws Exception {
        TrackingLoader missing = new TrackingLoader(name -> name.startsWith("com.betterleveling."));
        assertEquals(0, PlayerPlaceholders.load(id -> true, missing).level(ALEX));
        assertEquals(0, PlayerPlaceholders.load(id -> true, STUBS).level(ALEX));

        try (var leveling = installLeveling(STUBS, Map.of(ALEX, ALEX_PROGRESS))) {
            assertEquals(0, PlayerPlaceholders.load(id -> false, STUBS).level(ALEX));
            assertEquals(0, PlayerPlaceholders.load(ECONOMY::equals, STUBS).level(ALEX));
        }
    }

    @Test
    void levelIsZeroWhenProgressionFails() throws Exception {
        try (var leveling = install(STUBS, "com.betterleveling.api.internal.ApiInstaller",
                ProgressionViewSource.class.getName(), (proxy, method, args) -> {
                    throw new IllegalStateException("progression failure");
                })) {
            assertEquals(0, PlayerPlaceholders.load(LEVELING::equals, STUBS).level(ALEX));
        }
    }

    @Test
    void incompatibleProgressionSignatureLeavesProgressionEmpty(@TempDir Path directory) throws Exception {
        compile(directory, "com/betterleveling/api/PlayerProgressionView.java", """
                package com.betterleveling.api;
                public record PlayerProgressionView(int level, int xp, int star,
                        java.util.Optional<String> title, java.util.Optional<String> badge) {
                }
                """);
        compile(directory, "com/betterleveling/api/BetterLevelingAPI.java", """
                package com.betterleveling.api;
                public final class BetterLevelingAPI {
                    public static java.util.Optional<PlayerProgressionView> getProgressionView(java.util.UUID player) {
                        return java.util.Optional.of(new PlayerProgressionView(42, 7, 3,
                                java.util.Optional.empty(), java.util.Optional.empty()));
                    }
                }
                """);
        TrackingLoader withoutLevelingStub = new TrackingLoader(name -> name.startsWith("com.betterleveling."));

        try (URLClassLoader loader = new URLClassLoader(new URL[]{directory.toUri().toURL()}, withoutLevelingStub);
             var economy = installEconomy(STUBS, Map.of(ALEX, 123_450L))) {
            PlayerPlaceholders placeholders = PlayerPlaceholders.load(id -> true, loader);

            assertEquals(ECONOMY_ONLY, placeholders.expand(TEMPLATE, ALEX));
            assertEquals(0, placeholders.level(ALEX));
        }
    }

    @Test
    void anyEquippedCosmeticIsDetected() throws Exception {
        assertTrue(hasCosmetic(new Progress(1, 0L, 0, "Archmage", null)));
        assertTrue(hasCosmetic(new Progress(1, 0L, 0, null, "*")));
        assertTrue(hasCosmetic(new Progress(1, 0L, 0, null, null, List.of(0xFF0000, 0x0000FF))));
        assertTrue(hasCosmetic(new Progress(1, 0L, 0, "Archmage", "*", List.of(0xFF0000))));
    }

    @Test
    void progressWithoutEquippedCosmeticsHasNone() throws Exception {
        assertFalse(hasCosmetic(new Progress(42, 1_234_567L, 3, null, null)));
    }

    @Test
    void cosmeticsFollowTheRequestedPlayerWithoutReloading() throws Exception {
        Map<UUID, Progress> players = new HashMap<>(Map.of(ALEX, new Progress(1, 0L, 0, null, null), STEVE, ALEX_PROGRESS));
        BetterLevelingIntegration leveling = BetterLevelingIntegration.load(STUBS);
        try (var api = installLeveling(STUBS, players)) {
            assertEquals(NameCosmetics.EMPTY, cosmetics(leveling, ALEX));
            assertEquals(new NameCosmetics("Archmage", "*", List.of()), cosmetics(leveling, STEVE));
            assertNull(leveling.progress(UNKNOWN));

            players.put(ALEX, new Progress(1, 0L, 0, null, null, List.of(0x00FF00)));

            assertEquals(new NameCosmetics("", "", List.of(0x00FF00)), cosmetics(leveling, ALEX));
        }
        assertEquals(NameCosmetics.EMPTY, cosmetics(leveling, STEVE));
    }

    @Test
    void cosmeticsAreEmptyWithoutAUsableApi() throws Exception {
        TrackingLoader missing = new TrackingLoader(name -> name.startsWith("com.betterleveling."));
        assertEquals(NameCosmetics.EMPTY, cosmetics(null, ALEX));
        assertEquals(NameCosmetics.EMPTY, cosmetics(BetterLevelingIntegration.load(missing), ALEX));

        try (var api = install(STUBS, "com.betterleveling.api.internal.ApiInstaller",
                ProgressionViewSource.class.getName(), (proxy, method, args) -> {
                    throw new IllegalStateException("progression failure");
                })) {
            assertEquals(NameCosmetics.EMPTY, cosmetics(BetterLevelingIntegration.load(STUBS), ALEX));
        }
    }

    @Test
    void cosmeticTemplateSyntaxStaysLiteral() throws Exception {
        String title = "&c{balance} #TPS <gradient:#ff0000:#00ff00>Mage</gradient>";

        assertEquals(new NameCosmetics(title, "&l", List.of(0xFF0000, 0x0000FF)),
                cosmetics(view(Optional.of(title), Optional.of("&l"), List.of(0xFF0000, 0x0000FF))));
    }

    @Test
    void cosmeticTextLosesFormattingCodesLineBreaksAndBrokenSurrogates() throws Exception {
        assertEquals(new NameCosmetics("Archmage", "\uD83D\uDC51", List.of()),
                cosmetics(view(Optional.of("\u00A76Arch\n\u00A7\u00A7lma\u2028g\u0000e\u00A7"),
                        Optional.of("\uD83D\uD83D\uDC51\uDC51"), List.of())));
    }

    @Test
    void blankCosmeticsCountAsUnequipped() throws Exception {
        NameCosmetics blank = cosmetics(view(Optional.of(" \t"), Optional.of("\u00A7a"), List.of()));

        assertEquals(NameCosmetics.EMPTY, blank);
        assertTrue(blank.isEmpty());
    }

    @Test
    void oversizedCosmeticsAreBoundedOnWholeCodePoints() throws Exception {
        String crown = "\uD83D\uDC51";
        NameCosmetics bounded = cosmetics(view(Optional.of(crown.repeat(100_000)), Optional.of(crown.repeat(100_000)),
                Collections.nCopies(100_000, 0x00FF00)));

        assertEquals(crown.repeat(NameCosmetics.MAX_TITLE_CODE_POINTS), bounded.title());
        assertEquals(crown.repeat(NameCosmetics.MAX_BADGE_CODE_POINTS), bounded.badge());
        assertEquals(Collections.nCopies(NameCosmetics.MAX_NAME_STOPS, 0x00FF00), bounded.nameRgb());
        assertEquals(NameCosmetics.EMPTY,
                cosmetics(view(Optional.of("\u00A7a".repeat(100_000) + "Mage"), Optional.empty(), List.of())));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void malformedNameGradientKeepsTitleAndBadge() throws Exception {
        NameCosmetics withoutGradient = new NameCosmetics("Archmage", "*", List.of());
        List<List> malformed = Arrays.asList(null, Arrays.asList(0xFF0000, null), List.of(0xFF0000, "#00ff00"),
                List.of(-1), List.of(0x1000000));

        for (List gradient : malformed) {
            assertEquals(withoutGradient, cosmetics(view(Optional.of("Archmage"), Optional.of("*"), gradient)),
                    String.valueOf(gradient));
        }
    }

    @Test
    void missingTitleOrBadgeKeepsTheOtherCosmetics() throws Exception {
        assertEquals(new NameCosmetics("", "*", List.of(0xFF0000)),
                cosmetics(view(null, Optional.of("*"), List.of(0xFF0000))));
        assertEquals(new NameCosmetics("Archmage", "", List.of(0xFF0000)),
                cosmetics(view(Optional.of("Archmage"), null, List.of(0xFF0000))));
    }

    @Test
    void cosmeticsDoNotChangeAfterReading() throws Exception {
        List<Integer> gradient = new ArrayList<>(List.of(0xFF0000, 0x0000FF));
        NameCosmetics cosmetics = cosmetics(view(Optional.empty(), Optional.empty(), gradient));
        gradient.clear();

        assertEquals(List.of(0xFF0000, 0x0000FF), cosmetics.nameRgb());
        assertThrows(UnsupportedOperationException.class, () -> cosmetics.nameRgb().add(1));
    }

    @Test
    void olderApiWithoutNameGradientKeepsProgressionTitlesAndBadges(@TempDir Path directory) throws Exception {
        compile(directory, "com/betterleveling/api/PlayerProgressionView.java", """
                package com.betterleveling.api;
                public record PlayerProgressionView(int level, long xp, int star,
                        java.util.Optional<String> title, java.util.Optional<String> badge) {
                }
                """);
        compile(directory, "com/betterleveling/api/BetterLevelingAPI.java", """
                package com.betterleveling.api;
                public final class BetterLevelingAPI {
                    public static java.util.Optional<PlayerProgressionView> getProgressionView(java.util.UUID player) {
                        boolean alex = player.getLeastSignificantBits() == 1L;
                        return java.util.Optional.of(new PlayerProgressionView(42, 7L, 3,
                                alex ? java.util.Optional.of("Archmage") : java.util.Optional.empty(),
                                java.util.Optional.empty()));
                    }
                }
                """);
        TrackingLoader withoutLevelingStub = new TrackingLoader(name -> name.startsWith("com.betterleveling."));

        try (URLClassLoader loader = new URLClassLoader(new URL[]{directory.toUri().toURL()}, withoutLevelingStub)) {
            BetterLevelingIntegration leveling = BetterLevelingIntegration.load(loader);

            assertNotNull(leveling);
            assertEquals(new NameCosmetics("Archmage", "", List.of()), cosmetics(leveling, ALEX));
            assertEquals(NameCosmetics.EMPTY, cosmetics(leveling, STEVE));
            assertEquals("[||42|7|3|Archmage|]", PlayerPlaceholders.load(LEVELING::equals, loader).expand(TEMPLATE, ALEX));
        }
    }

    @Test
    void unknownUnclosedAndOversizedBracesStayLiteral() throws Exception {
        try (var leveling = installLeveling(STUBS, Map.of(ALEX, ALEX_PROGRESS))) {
            PlayerPlaceholders placeholders = PlayerPlaceholders.load(LEVELING::equals, STUBS);

            assertEquals("{unknown} {42 {level_and_more_text} {level",
                    placeholders.expand("{unknown} {{level} {level_and_more_text} {level", ALEX));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = ECONOMY_JAR, matches = ".+")
    void realEconomyJar() throws Exception {
        try (URLClassLoader loader = isolatedJars(ECONOMY_JAR)) {
            assertStubMatches(loader, SimpleEconomyAPI.class);
            assertStubMatches(loader, com.simpleeconomy.api.internal.ApiInstaller.class);
            PlayerPlaceholders placeholders = PlayerPlaceholders.load(ECONOMY::equals, loader);
            assertEquals(NOTHING, placeholders.expand(TEMPLATE, ALEX));

            try (var economy = installEconomy(loader, Map.of(ALEX, 123_450L))) {
                assertEquals(ECONOMY_ONLY, placeholders.expand(TEMPLATE, ALEX));
            }

            assertEquals(NOTHING, placeholders.expand(TEMPLATE, ALEX));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = LEVELING_JAR, matches = ".+")
    void realLevelingJar() throws Exception {
        try (URLClassLoader loader = isolatedJars(LEVELING_JAR)) {
            assertStubMatches(loader, BetterLevelingAPI.class);
            assertStubMatches(loader, ProgressionViewSource.class);
            assertStubMatches(loader, com.betterleveling.api.internal.ApiInstaller.class);
            assertEquals(recordComponents(PlayerProgressionView.class),
                    recordComponents(Class.forName(PlayerProgressionView.class.getName(), false, loader)));
            PlayerPlaceholders placeholders = PlayerPlaceholders.load(LEVELING::equals, loader);
            assertEquals(NOTHING, placeholders.expand(TEMPLATE, ALEX));

            BetterLevelingIntegration integration = BetterLevelingIntegration.load(loader);
            assertEquals(NameCosmetics.EMPTY, cosmetics(integration, ALEX));

            try (var leveling = installLeveling(loader, Map.of(ALEX, ALEX_PROGRESS,
                    STEVE, new Progress(1, 0L, 0, "Mythic", "\u265B", List.of(0xFF0000, 0x0000FF))))) {
                assertEquals(LEVELING_ONLY, placeholders.expand(TEMPLATE, ALEX));
                assertEquals(42, placeholders.level(ALEX));
                assertEquals(new NameCosmetics("Archmage", "*", List.of()), cosmetics(integration, ALEX));
                assertEquals(new NameCosmetics("Mythic", "\u265B", List.of(0xFF0000, 0x0000FF)),
                        cosmetics(integration, STEVE));
            }

            assertEquals(NOTHING, placeholders.expand(TEMPLATE, ALEX));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = ECONOMY_JAR, matches = ".+")
    @EnabledIfEnvironmentVariable(named = LEVELING_JAR, matches = ".+")
    void realJarsTogether() throws Exception {
        try (URLClassLoader loader = isolatedJars(ECONOMY_JAR, LEVELING_JAR);
             var economy = installEconomy(loader, Map.of(ALEX, 123_450L));
             var leveling = installLeveling(loader, Map.of(ALEX, ALEX_PROGRESS))) {
            assertEquals(BOTH, PlayerPlaceholders.load(id -> true, loader).expand(TEMPLATE, ALEX));
        }
    }

    private static boolean hasCosmetic(Progress progress) throws Exception {
        try (var leveling = installLeveling(STUBS, Map.of(ALEX, progress))) {
            return !cosmetics(BetterLevelingIntegration.load(STUBS), ALEX).isEmpty();
        }
    }

    private static NameCosmetics cosmetics(BetterLevelingIntegration leveling, UUID player) {
        return BetterLevelingIntegration.cosmetics(leveling, player);
    }

    private static NameCosmetics cosmetics(PlayerProgressionView view) throws Exception {
        try (var leveling = install(STUBS, "com.betterleveling.api.internal.ApiInstaller",
                ProgressionViewSource.class.getName(), (proxy, method, args) -> Optional.of(view))) {
            return cosmetics(BetterLevelingIntegration.load(STUBS), ALEX);
        }
    }

    private static PlayerProgressionView view(Optional<String> title, Optional<String> badge, List<Integer> gradient) {
        return new PlayerProgressionView(ALEX, 1, 0L, 100L, 0, "s", title, badge, gradient, "[s1]");
    }

    private static AutoCloseable installEconomy(ClassLoader loader, Map<UUID, Long> balances) throws Exception {
        return install(loader, "com.simpleeconomy.api.internal.ApiInstaller", SimpleEconomyAPI.class.getName(),
                (proxy, method, args) -> switch (method.getName()) {
                    case "getBalance" -> balances.getOrDefault((UUID) args[0], 0L);
                    case "format" -> String.format(Locale.ROOT, "%,.2f coins", (long) args[0] / 100.0);
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static AutoCloseable installLeveling(ClassLoader loader, Map<UUID, Progress> players) throws Exception {
        Class<?> view = Class.forName(PlayerProgressionView.class.getName(), true, loader);
        var constructor = view.getConstructor(UUID.class, int.class, long.class, long.class, int.class, String.class,
                Optional.class, Optional.class, List.class, String.class);
        return install(loader, "com.betterleveling.api.internal.ApiInstaller", ProgressionViewSource.class.getName(),
                (proxy, method, args) -> {
                    if (!method.getName().equals("view")) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                    Progress progress = players.get((UUID) args[0]);
                    if (progress == null) {
                        return Optional.empty();
                    }
                    return Optional.of(constructor.newInstance(args[0], progress.level(), progress.xp(), 100L,
                            progress.star(), "s", Optional.ofNullable(progress.title()), Optional.ofNullable(progress.badge()),
                            progress.gradient(), "[s" + progress.level() + "]"));
                });
    }

    private static AutoCloseable install(ClassLoader loader, String installerName, String contractName,
                                         InvocationHandler handler) throws Exception {
        Class<?> contract = Class.forName(contractName, true, loader);
        Class<?> installer = Class.forName(installerName, true, loader);
        Object implementation = Proxy.newProxyInstance(loader, new Class<?>[]{contract}, handler);
        installer.getMethod("install", contract).invoke(null, implementation);
        return () -> assertEquals(true, installer.getMethod("uninstall", contract).invoke(null, implementation));
    }

    private static URLClassLoader isolatedJars(String... variables) throws IOException {
        URL[] urls = new URL[variables.length];
        for (int i = 0; i < variables.length; i++) {
            Path jar = Path.of(System.getenv(variables[i]));
            assertTrue(Files.isRegularFile(jar), variables[i] + " is not a file: " + jar.toAbsolutePath());
            urls[i] = jar.toUri().toURL();
        }
        return new URLClassLoader(urls, ClassLoader.getPlatformClassLoader());
    }

    private static void assertStubMatches(ClassLoader real, Class<?> stub) throws ClassNotFoundException {
        Class<?> actual = Class.forName(stub.getName(), false, real);
        assertSame(real, actual.getClassLoader());
        assertEquals(stub.isInterface(), actual.isInterface(), stub.getName());
        Set<String> missing = signatures(stub);
        missing.removeAll(signatures(actual));
        assertEquals(Set.of(), missing, stub.getName());
    }

    private static Set<String> signatures(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()) && !method.isSynthetic())
                .map(method -> (Modifier.isStatic(method.getModifiers()) ? "static " : "")
                        + method.getGenericReturnType().getTypeName() + " " + method.getName()
                        + Arrays.toString(method.getGenericParameterTypes()))
                .collect(Collectors.toSet());
    }

    private static List<String> recordComponents(Class<?> type) {
        return Arrays.stream(type.getRecordComponents())
                .map(component -> component.getGenericType().getTypeName() + " " + component.getName())
                .toList();
    }

    private static void compile(Path directory, String file, String code) throws IOException {
        Path source = directory.resolve(file);
        Files.createDirectories(source.getParent());
        Files.writeString(source, code);
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "tests must run on a JDK");
        assertEquals(0, compiler.run(null, null, null, "-cp", directory.toString(),
                "-d", directory.toString(), source.toString()));
    }

    private record Progress(int level, long xp, int star, String title, String badge, List<Integer> gradient) {

        private Progress(int level, long xp, int star, String title, String badge) {
            this(level, xp, star, title, badge, List.of());
        }
    }

    private static final class TrackingLoader extends ClassLoader {

        private final List<String> requested = new ArrayList<>();
        private final Predicate<String> hidden;

        private TrackingLoader(Predicate<String> hidden) {
            super(STUBS);
            this.hidden = hidden;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("com.simpleeconomy.") || name.startsWith("com.betterleveling.")) {
                requested.add(name);
            }
            if (hidden.test(name)) {
                throw new ClassNotFoundException(name);
            }
            return super.loadClass(name, resolve);
        }
    }
}
