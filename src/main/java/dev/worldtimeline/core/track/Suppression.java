package dev.worldtimeline.core.track;

public interface Suppression extends AutoCloseable {
    @Override
    void close();
}
