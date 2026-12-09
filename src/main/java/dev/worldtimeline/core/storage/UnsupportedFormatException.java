package dev.worldtimeline.core.storage;

import java.io.IOException;

public class UnsupportedFormatException extends IOException {
    private static final long serialVersionUID = 1L;

    public UnsupportedFormatException(String message) {
        super(message);
    }
}
