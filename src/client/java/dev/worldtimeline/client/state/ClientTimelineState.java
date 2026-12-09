package dev.worldtimeline.client.state;

import dev.worldtimeline.network.TimelineDtos;
import java.util.Optional;

public final class ClientTimelineState {
    private static final ClientTimelineState INSTANCE = new ClientTimelineState();

    private TimelineDtos.TimelineStateDto state;
    private TimelineDtos.RestorePreviewDto activePreview;
    private String lastBannerMessage = "";
    private boolean lastBannerSuccess = true;
    private long bannerExpiresAtMillis;
    private boolean overlayVisible = true;
    private int activeTabIndex = 0;

    private ClientTimelineState() {
    }

    public static ClientTimelineState get() {
        return INSTANCE;
    }

    public void reset() {
        state = null;
        activePreview = null;
        lastBannerMessage = "";
        bannerExpiresAtMillis = 0L;
    }

    public Optional<TimelineDtos.TimelineStateDto> state() {
        return Optional.ofNullable(state);
    }

    public void updateState(TimelineDtos.TimelineStateDto next) {
        this.state = next;
    }

    public Optional<TimelineDtos.RestorePreviewDto> activePreview() {
        return Optional.ofNullable(activePreview);
    }

    public void setActivePreview(TimelineDtos.RestorePreviewDto preview) {
        this.activePreview = preview;
        this.overlayVisible = true;
    }

    public void clearActivePreview() {
        this.activePreview = null;
    }

    public void showBanner(boolean success, String message) {
        this.lastBannerSuccess = success;
        this.lastBannerMessage = message == null ? "" : message;
        this.bannerExpiresAtMillis = System.currentTimeMillis() + 7_000L;
    }

    public Optional<Banner> activeBanner() {
        if (lastBannerMessage.isEmpty() || System.currentTimeMillis() > bannerExpiresAtMillis) {
            return Optional.empty();
        }
        return Optional.of(new Banner(lastBannerSuccess, lastBannerMessage));
    }

    public boolean isOverlayVisible() {
        return overlayVisible;
    }

    public void toggleOverlay() {
        overlayVisible = !overlayVisible;
    }

    public int activeTabIndex() {
        return activeTabIndex;
    }

    public void setActiveTabIndex(int index) {
        this.activeTabIndex = Math.max(0, Math.min(3, index));
    }

    public record Banner(boolean success, String message) {
    }
}
