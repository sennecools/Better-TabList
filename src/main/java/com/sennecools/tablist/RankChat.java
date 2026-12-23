package com.sennecools.tablist;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Gives a chat name one gradient rank label, whether the scoreboard team or the name itself supplies it. */
public final class RankChat {

    private static final String BLANKS = "[\\s\\p{Z}\\p{Cc}\\p{Cf}]*";
    /** Keeps the label "VIP" from matching the start of the name "VIPer". */
    private static final String NOT_INSIDE_WORD = "(?:(?<!\\w)|(?!\\w))";

    private RankChat() {
    }

    /** Returns the name unchanged without a gradient; a team that shows the label only needs the old one removed. */
    public static Component format(Component name, RankGradient gradient, boolean shownByTeam) {
        if (gradient == null) return name;
        Component unlabelled = dropLeading(name, labelLength(name.getString(), gradient.visiblePrefix().strip()));
        return shownByTeam ? unlabelled : Component.empty().append(gradient.component()).append(unlabelled);
    }

    private static int labelLength(String name, String label) {
        Matcher matcher = Pattern.compile(BLANKS + Pattern.quote(label) + NOT_INSIDE_WORD + BLANKS).matcher(name);
        return matcher.lookingAt() && matcher.end() < name.length() ? matcher.end() : 0;
    }

    private static Component dropLeading(Component component, int count) {
        if (count == 0) return component;
        String own = component.plainCopy().getString();
        int fromOwn = Math.min(count, own.length());
        int remaining = count - fromOwn;
        MutableComponent rest = Component.literal(own.substring(fromOwn)).setStyle(component.getStyle());
        for (Component sibling : component.getSiblings()) {
            int length = sibling.getString().length();
            if (remaining > 0 && remaining >= length) {
                remaining -= length;
            } else {
                rest.append(dropLeading(sibling, remaining));
                remaining = 0;
            }
        }
        return rest;
    }
}
