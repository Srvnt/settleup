package io.github.srvnt.settleup.trip;

public class VersionConflictException extends RuntimeException {

    public VersionConflictException(long expected, long actual) {
        super("The trip was changed elsewhere (you sent version %d, the latest is %d). Reload it and try again."
                .formatted(expected, actual));
    }
}
