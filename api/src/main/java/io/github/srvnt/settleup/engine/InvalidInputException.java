package io.github.srvnt.settleup.engine;

/** Input that cannot be turned into a valid expense. The message is user-facing. */
public class InvalidInputException extends RuntimeException {

    public InvalidInputException(String message) {
        super(message);
    }
}
