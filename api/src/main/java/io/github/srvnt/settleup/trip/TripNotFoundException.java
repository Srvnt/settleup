package io.github.srvnt.settleup.trip;

import java.util.UUID;

public class TripNotFoundException extends RuntimeException {

    public TripNotFoundException(UUID id) {
        super("Trip " + id + " was not found");
    }
}
