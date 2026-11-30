package io.github.srvnt.settleup.web;

import io.github.srvnt.settleup.engine.Settler.Strategy;
import java.util.Arrays;
import java.util.Locale;

public final class RequestParams {

    private RequestParams() {
    }

    public static Strategy strategy(String value) {
        if (value == null) {
            return Strategy.AUTO;
        }
        return Arrays.stream(Strategy.values())
                .filter(s -> s.name().equalsIgnoreCase(value.strip()))
                .findFirst()
                .orElseThrow(() -> new BadRequestException(
                        "Unknown strategy '%s'. Use auto, exact or greedy.".formatted(value)));
    }

    public static String strategyName(Strategy strategy) {
        return strategy.name().toLowerCase(Locale.ROOT);
    }

    public static String currency(String value) {
        return value == null ? "EUR" : value.toUpperCase(Locale.ROOT);
    }
}
