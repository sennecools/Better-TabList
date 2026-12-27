package com.sennecools.tablist;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FTBEssentialsIntegrationTest {

    private static final String S = "\u00A7";

    /** Null because NeoForge cannot bootstrap Minecraft in unit tests; the player is only handed to the fake API. */
    private final ServerPlayer player = null;
    private FTBEssentialsIntegration ftbEssentials;

    @BeforeEach
    void bindPlayerData() throws ReflectiveOperationException {
        ftbEssentials = FTBEssentialsIntegration.bind(PlayerData.class);
        PlayerData.stored = Optional.empty();
        PlayerData.failure = null;
    }

    @Test
    void readsTheCurrentNicknameOnEveryCall() {
        assertEquals("Builder Bob", nickname("Builder Bob"));
        assertEquals("Bob", nickname("Bob"));
        assertEquals("", nickname(""));
    }

    @Test
    void playersWithoutDataHaveNoNickname() {
        assertEquals("", FTBEssentialsIntegration.nickname(ftbEssentials, player));
    }

    @Test
    void absentFtbEssentialsHasNoNickname() {
        assertEquals("", FTBEssentialsIntegration.nickname(null, player));
    }

    @Test
    void incompatibleApiIsNotLoaded() {
        assertNull(FTBEssentialsIntegration.load(new ClassLoader(null) { }));
        assertThrows(NoSuchMethodException.class, () -> FTBEssentialsIntegration.bind(WithoutPlayerLookup.class));
        assertThrows(NoSuchMethodException.class, () -> FTBEssentialsIntegration.bind(WithoutTextNickname.class));
    }

    @Test
    void failingApiHasNoNicknameAndRecovers() {
        PlayerData.failure = new IllegalStateException("not ready");
        assertEquals("", nickname("Bob"));
        PlayerData.failure = new NoSuchMethodError("changed");
        assertEquals("", nickname("Bob"));
        PlayerData.failure = null;
        assertEquals("Bob", nickname("Bob"));
    }

    @Test
    void fatalErrorsAreNotHidden() {
        PlayerData.failure = new OutOfMemoryError("test");
        assertThrows(OutOfMemoryError.class, () -> nickname("Bob"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"&cRed", "&#FF0000Red", "<gradient:#F00:#0F0>Bob", "#TPS", "#PLAYERNAME", "{balance}",
            "{name}", "%player%", "$1 \\1", "[Owner] Bob", "\u00C9lo\u00EFse \u732B \uD83D\uDC31"})
    void textThatLooksLikeATemplateIsReturnedLiterally(String nick) {
        assertEquals(nick, nickname(nick));
    }

    @Test
    void sectionSignFormattingIsRemoved() {
        assertEquals("Red", nickname(S + "cRed"));
        assertEquals("Bold", nickname(S + "LBo" + S + "rld"));
        assertEquals("Hex", nickname(S + "x" + S + "f" + S + "f" + S + "0" + S + "0" + S + "0" + S + "0Hex"));
        assertEquals("c", nickname(S + S + "cc"));
        assertEquals("zBob", nickname(S + "zBob" + S));
    }

    @ParameterizedTest
    @CsvSource({"000A", "000D", "0009", "0000", "007F", "0085", "2028", "2029", "202E",
            "2066", "200B", "FEFF", "E000", "D83D"})
    void lineBreaksAndInvisibleCharactersAreRemoved(String codeUnit) {
        char unsafe = (char) Integer.parseInt(codeUnit, 16);
        assertEquals("Bob", nickname("Bo" + unsafe + "b"));
        assertEquals("", nickname(" " + unsafe + " "));
    }

    @Test
    void outerSpacesAreRemoved() {
        assertEquals("Builder Bob", nickname("  Builder Bob " + S + "r "));
        assertEquals("", nickname("   "));
    }

    @Test
    void longNicknamesAreCutWithoutSplittingACharacter() {
        assertEquals("x".repeat(30), nickname("x".repeat(30)));
        assertEquals("x".repeat(30), nickname("x".repeat(40_000)));
        assertEquals("x".repeat(29), nickname("x".repeat(29) + "\uD83D\uDC31"));
        assertEquals("x".repeat(29), nickname("x".repeat(29) + S + "c"));
    }

    private String nickname(String stored) {
        PlayerData.stored = Optional.of(new PlayerData(stored));
        return FTBEssentialsIntegration.nickname(ftbEssentials, player);
    }

    /** The members of dev.ftb.mods.ftbessentials.util.FTBEPlayerData 2101.1.10 that the integration uses. */
    public static final class PlayerData {

        private static Optional<PlayerData> stored = Optional.empty();
        private static Throwable failure;

        private final String nick;

        private PlayerData(String nick) {
            this.nick = nick;
        }

        public static Optional<PlayerData> getOrCreate(Player player) throws Throwable {
            if (failure != null) throw failure;
            return stored;
        }

        public String getNick() {
            return nick;
        }
    }

    public static final class WithoutPlayerLookup {

        public String getNick() {
            return "Bob";
        }
    }

    public static final class WithoutTextNickname {

        public static Optional<WithoutTextNickname> getOrCreate(Player player) {
            return Optional.empty();
        }

        public Optional<String> getNick() {
            return Optional.of("Bob");
        }
    }
}
