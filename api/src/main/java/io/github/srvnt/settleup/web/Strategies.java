package io.github.srvnt.settleup.web;

import io.github.srvnt.settleup.engine.Settler.Strategy;
import java.util.Arrays;
import java.util.Locale;

public final class Strategies {

    private Strategies() {
    }

    public static Strategy parse(String value) {
        return Arrays.stream(Strategy.values())
                .filter(s -> s.name().equalsIgnoreCase(value.strip()))
                .findFirst()
                .orElseThrow(() -> new BadRequestException(
                        "Unknown strategy '%s'. Use auto, exact or greedy.".formatted(value)));
    }

    public static String name(Strategy strategy) {
        return strategy.name().toLowerCase(Locale.ROOT);
    }
}
