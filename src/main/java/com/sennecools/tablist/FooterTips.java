package com.sennecools.tablist;

import java.util.List;
import java.util.concurrent.TimeUnit;

final class FooterTips {

    private FooterTips() {
    }

    static String current(List<String> tips, int intervalSeconds, long elapsedNanos) {
        if (tips.isEmpty()) {
            return "";
        }
        long rotations = elapsedNanos / TimeUnit.SECONDS.toNanos(intervalSeconds);
        return tips.get((int) (rotations % tips.size()));
    }

    static String append(String footer, String tip) {
        if (tip.isEmpty()) {
            return footer;
        }
        return footer.isEmpty() ? tip : footer + "#N&r" + tip;
    }
}
