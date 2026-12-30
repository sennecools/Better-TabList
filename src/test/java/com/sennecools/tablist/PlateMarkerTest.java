package com.sennecools.tablist;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlateMarkerTest {

    private static final String MARKER = "5a2fb0:b48cff:Nova";
    private static final String INSERTION = "betterleveling:plate:" + MARKER;

    private record Run(String text, Integer color, String insertion) {
    }

    @Test
    void encodesTwoColoursAndTheShownName() {
        assertEquals(MARKER, PlateMarker.encode(List.of(0x5A2FB0, 0xB48CFF), "Nova"));
        assertEquals("000000:ffffff:Sir: Nova\u2026",
                PlateMarker.encode(List.of(0, 0xFFFFFF), "Sir: Nova\u2026"));
        assertTrue(PlateMarker.valid(MARKER));
        assertTrue(PlateMarker.valid("000000:ffffff:Sir: Nova\u2026"));
    }

    @Test
    void encodesNothingWithoutTwoColoursAndALiteralName() {
        List<Integer> colours = List.of(1, 2);
        for (List<Integer> rgb : Arrays.asList(null, List.<Integer>of(), List.of(1), List.of(1, 2, 3),
                List.of(-1, 2), List.of(1, 0x1000000))) {
            assertNull(PlateMarker.encode(rgb, "Nova"), String.valueOf(rgb));
        }
        for (String name : Arrays.asList(null, "", " ", "No\nva", "No\u2028va", "\u00A7cNova", "Nova\u00A7",
                "No\uD800va", "n".repeat(193))) {
            assertNull(PlateMarker.encode(colours, name), String.valueOf(name));
        }
    }

    @Test
    void rejectsBadMarkers() {
        for (String marker : Arrays.asList(null, "", "Nova", "5a2fb0:b48cff:", "5A2FB0:b48cff:Nova",
                "5a2fb:b48cff:Nova", "5a2fb0:b48cff:\u00A7cNova", "5a2fb0:b48cff:No\tva", INSERTION)) {
            assertFalse(PlateMarker.valid(marker), String.valueOf(marker));
            Component text = Component.literal("Nova");
            assertSame(text, PlateMarker.apply(text, marker));
        }
    }

    @Test
    void marksOnlyTheGlyphsOfTheName() {
        Component text = Component.literal("[Mons] Nova ").append(Component.literal("Nova").withColor(0x00FF00))
                .append("  12h");
        assertEquals(List.of(new Run("[Mons] Nova ", null, null), new Run("Nova", 0x00FF00, INSERTION),
                new Run("  12h", null, null)), runs(PlateMarker.apply(text, MARKER)));
    }

    @Test
    void keepsTheColoursOfAGradientName() {
        Component text = Component.empty()
                .append(Component.literal("No").withColor(0xFF0000))
                .append(Component.literal("va!").withColor(0x0000FF));
        assertEquals(List.of(new Run("No", 0xFF0000, INSERTION), new Run("va", 0x0000FF, INSERTION),
                new Run("!", 0x0000FF, null)), runs(PlateMarker.apply(text, MARKER)));
    }

    @Test
    void resolvesLegacyCodesAsTheyAreDrawn() {
        assertEquals(List.of(new Run("Nova", 0xFF5555, INSERTION)),
                runs(PlateMarker.apply(Component.literal("\u00A7cNova"), MARKER)));
    }

    @Test
    void marksTheNameAsAWordOfItsOwn() {
        assertEquals(List.of(new Run("Nova", null, INSERTION), new Run(" SuperNova", null, null)),
                runs(PlateMarker.apply(Component.literal("Nova SuperNova"), MARKER)));
        Component inside = Component.literal("SuperNova");
        assertSame(inside, PlateMarker.apply(inside, MARKER));
    }

    @Test
    void leavesTheGivenTextUntouched() {
        Component name = Component.literal("Nova");
        PlateMarker.apply(name, MARKER);
        assertNull(name.getStyle().getInsertion());
        assertEquals("Nova", name.getString());
    }

    @Test
    void aPlateHasNoColoursOrTwo() {
        assertEquals(List.of(), NameCosmetics.plate(List.of()));
        assertEquals(List.of(1, 2), NameCosmetics.plate(List.of(1, 2)));
        assertThrows(IllegalArgumentException.class, () -> NameCosmetics.plate(List.of(1)));
        assertThrows(IllegalArgumentException.class, () -> NameCosmetics.plate(List.of(1, 2, 3)));
    }

    @Test
    void anEquippedPlateIsACosmetic() {
        assertFalse(new NameCosmetics("", "", List.of(), List.of(1, 2)).isEmpty());
    }

    private static List<Run> runs(Component text) {
        List<Run> runs = new ArrayList<>();
        text.visit((style, part) -> {
            TextColor color = style.getColor();
            runs.add(new Run(part, color == null ? null : color.getValue(), style.getInsertion()));
            return Optional.empty();
        }, Style.EMPTY);
        return runs;
    }
}
