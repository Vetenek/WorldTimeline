package dev.worldtimeline.client.gui;

import dev.worldtimeline.client.state.ClientTimelineState;
import dev.worldtimeline.core.area.AreaMode;
import dev.worldtimeline.core.schedule.DurationParser;
import dev.worldtimeline.core.schedule.TimerStatus;
import dev.worldtimeline.network.TimelineDtos;
import dev.worldtimeline.network.TimelinePackets;
import dev.worldtimeline.server.TimelineService;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public final class TimelineDashboardScreen extends Screen {
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private static final int BG_DIM = 0xB8080C14;
    private static final int PANEL_BG = 0xF2111827;
    private static final int CARD_BG = 0xF01E293B;
    private static final int CARD_SELECTED = 0xF0253652;
    private static final int BORDER_SUBTLE = 0xFF334155;
    private static final int ACCENT_CYAN = 0xFF38BDF8;
    private static final int ACCENT_EMERALD = 0xFF34D399;
    private static final int ACCENT_AMBER = 0xFFFBBF24;
    private static final int ACCENT_ROSE = 0xFFFB7185;
    private static final int TEXT_PRIMARY = 0xFFF8FAFC;
    private static final int TEXT_MUTED = 0xFF94A3B8;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;

    private int selectedSnapshotIndex = 0;
    private int scrollOffset = 0;
    private String searchFilter = "";

    // Inputs across tabs
    private TextFieldWidget quickDescField;
    private TextFieldWidget searchField;
    private TextFieldWidget radiusField;
    private boolean followPlayerFlag;
    private TextFieldWidget x1Field;
    private TextFieldWidget y1Field;
    private TextFieldWidget z1Field;
    private TextFieldWidget x2Field;
    private TextFieldWidget y2Field;
    private TextFieldWidget z2Field;

    private TextFieldWidget intervalField;
    private boolean exitTriggerFlag = true;
    private boolean disconnectTriggerFlag = true;
    private TextFieldWidget maxSizeMbField;
    private TextFieldWidget maxCountField;
    private TextFieldWidget maxAgeDaysField;

    private TextFieldWidget archiveNameField;
    private boolean fieldsSeededFromState;

    public TimelineDashboardScreen() {
        super(Text.translatable("gui.worldtimeline.title"));
    }

    @Override
    protected void init() {
        ClientPlayNetworking.send(new TimelinePackets.RequestSyncC2SPayload());
        panelW = Math.min(680, this.width - 24);
        panelH = Math.min(410, this.height - 24);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        seedFieldsIfNeeded();
        rebuildWidgets();
    }

    public void onStateUpdated() {
        seedFieldsIfNeeded();
        if (this.client != null) {
            clearAndInit();
        }
    }

    private void seedFieldsIfNeeded() {
        Optional<TimelineDtos.TimelineStateDto> stOpt = ClientTimelineState.get().state();
        if (stOpt.isEmpty() || fieldsSeededFromState) {
            return;
        }
        fieldsSeededFromState = true;
        TimelineDtos.TimelineStateDto st = stOpt.get();
        followPlayerFlag = st.area().follow();
        exitTriggerFlag = st.saveOnWorldExit();
        disconnectTriggerFlag = st.saveOnDisconnect();
    }

    private void rebuildWidgets() {
        this.clearChildren();
        ClientTimelineState stateHolder = ClientTimelineState.get();
        Optional<TimelineDtos.TimelineStateDto> stOpt = stateHolder.state();
        int activeTab = stateHolder.activeTabIndex();

        // Top-right Refresh & Close
        this.addDrawableChild(ButtonWidget.builder(Text.literal("↻"), btn ->
                        ClientPlayNetworking.send(new TimelinePackets.RequestSyncC2SPayload()))
                .dimensions(panelX + panelW - 48, panelY + 8, 20, 18)
                .build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("✕"), btn -> this.close())
                .dimensions(panelX + panelW - 25, panelY + 8, 20, 18)
                .build());

        // 4 Navigation Tabs
        String[] tabKeys = {
                "gui.worldtimeline.tab.timeline",
                "gui.worldtimeline.tab.area",
                "gui.worldtimeline.tab.schedule",
                "gui.worldtimeline.tab.archives"
        };
        int tabY = panelY + 34;
        int tabW = (panelW - 24 - 12) / 4;
        for (int i = 0; i < 4; i++) {
            final int tabIdx = i;
            ButtonWidget tabBtn = ButtonWidget.builder(Text.translatable(tabKeys[i]), btn -> {
                        stateHolder.setActiveTabIndex(tabIdx);
                        rebuildWidgets();
                    })
                    .dimensions(panelX + 12 + i * (tabW + 4), tabY, tabW, 20)
                    .build();
            tabBtn.active = (activeTab != i);
            this.addDrawableChild(tabBtn);
        }

        int contentTop = panelY + 62;
        int contentBottom = panelY + panelH - 12;

        if (activeTab == 0) {
            buildTimelineTab(contentTop, contentBottom, stOpt, stateHolder);
        } else if (activeTab == 1) {
            buildAreaTab(contentTop, contentBottom, stOpt, stateHolder);
        } else if (activeTab == 2) {
            buildScheduleTab(contentTop, contentBottom, stOpt);
        } else {
            buildArchivesTab(contentTop, contentBottom, stOpt);
        }
    }

    private void buildTimelineTab(int top, int bottom, Optional<TimelineDtos.TimelineStateDto> stOpt, ClientTimelineState stateHolder) {
        int leftX = panelX + 12;
        int leftW = (int) (panelW * 0.56);
        int rightX = leftX + leftW + 10;
        int rightW = panelX + panelW - 12 - rightX;

        // Filter search input
        searchField = new TextFieldWidget(this.textRenderer, leftX, top, leftW - 56, 18, Text.literal("Search"));
        searchField.setPlaceholder(Text.literal("Filter by #seq, type, or note..."));
        searchField.setText(searchFilter);
        searchField.setChangedListener(val -> {
            searchFilter = val;
            scrollOffset = 0;
            selectedSnapshotIndex = 0;
        });
        this.addDrawableChild(searchField);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Clear"), btn -> {
                    searchFilter = "";
                    searchField.setText("");
                    scrollOffset = 0;
                })
                .dimensions(leftX + leftW - 52, top, 52, 18)
                .build());

        // Right column: Quick Checkpoint creator
        quickDescField = new TextFieldWidget(this.textRenderer, rightX + 8, top + 24, rightW - 16, 18, Text.literal("Checkpoint description"));
        quickDescField.setPlaceholder(Text.literal("Optional checkpoint label..."));
        quickDescField.setMaxLength(120);
        this.addDrawableChild(quickDescField);

        this.addDrawableChild(ButtonWidget.builder(Text.translatable("gui.worldtimeline.action.save_now"), btn -> {
                    String note = quickDescField.getText().trim();
                    ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.withText(
                            TimelinePackets.ActionType.SAVE_NOW, note));
                    quickDescField.setText("");
                })
                .dimensions(rightX + 8, top + 46, rightW - 16, 20)
                .build());

        // Selected snapshot & Restore actions
        List<TimelineDtos.SnapshotEntryDto> filtered = filteredSnapshots(stOpt);
        TimelineDtos.SnapshotEntryDto selected = (!filtered.isEmpty() && selectedSnapshotIndex >= 0 && selectedSnapshotIndex < filtered.size())
                ? filtered.get(selectedSnapshotIndex)
                : null;

        int restoreCardY = top + 76;
        ButtonWidget previewBtn = ButtonWidget.builder(Text.translatable("gui.worldtimeline.action.preview_restore"), btn -> {
                    if (selected != null) {
                        ClientPlayNetworking.send(new TimelinePackets.ActionC2SPayload(
                                TimelinePackets.ActionType.RESTORE_PREVIEW,
                                Long.toString(selected.sequence()), "",
                                0L, 0L, 0, 0, 0, 0, 0, 0, false, false));
                    }
                })
                .dimensions(rightX + 8, restoreCardY + 74, rightW - 16, 20)
                .build();
        previewBtn.active = (selected != null);
        this.addDrawableChild(previewBtn);

        ButtonWidget previewEntireBtn = ButtonWidget.builder(Text.literal("Preview (Entire Dim)"), btn -> {
                    if (selected != null) {
                        ClientPlayNetworking.send(new TimelinePackets.ActionC2SPayload(
                                TimelinePackets.ActionType.RESTORE_PREVIEW,
                                Long.toString(selected.sequence()), "",
                                0L, 0L, 0, 0, 0, 0, 0, 0, true, false));
                    }
                })
                .dimensions(rightX + 8, restoreCardY + 98, rightW - 16, 18)
                .build();
        previewEntireBtn.active = (selected != null);
        this.addDrawableChild(previewEntireBtn);

        // Active 3D Restore Preview controls
        Optional<TimelineDtos.RestorePreviewDto> prevOpt = stateHolder.activePreview();
        if (prevOpt.isPresent()) {
            int confirmY = restoreCardY + 124;
            int halfW = (rightW - 20) / 2;
            ButtonWidget confirmBtn = ButtonWidget.builder(Text.translatable("gui.worldtimeline.action.confirm_restore"), btn ->
                            ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.RESTORE_CONFIRM)))
                    .dimensions(rightX + 8, confirmY + 52, halfW, 20)
                    .build();
            confirmBtn.active = !prevOpt.get().noOp();
            this.addDrawableChild(confirmBtn);

            this.addDrawableChild(ButtonWidget.builder(Text.translatable("gui.worldtimeline.action.cancel_restore"), btn -> {
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.RESTORE_CANCEL));
                        stateHolder.clearActivePreview();
                        rebuildWidgets();
                    })
                    .dimensions(rightX + 12 + halfW, confirmY + 52, halfW, 20)
                    .build());

            this.addDrawableChild(ButtonWidget.builder(
                            Text.literal(stateHolder.isOverlayVisible() ? "3D Overlay: ON" : "3D Overlay: OFF"),
                            btn -> {
                                stateHolder.toggleOverlay();
                                rebuildWidgets();
                            })
                    .dimensions(rightX + 8, confirmY + 76, rightW - 16, 18)
                    .build());
        }
    }

    private void buildAreaTab(int top, int bottom, Optional<TimelineDtos.TimelineStateDto> stOpt, ClientTimelineState stateHolder) {
        int leftX = panelX + 12;
        int colW = (panelW - 34) / 2;
        int rightX = leftX + colW + 10;

        TimelineDtos.AreaDto area = stOpt.map(TimelineDtos.TimelineStateDto::area).orElse(null);

        // Left Card 1: Entire Dimension & Stop Tracking
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Track Entire Dimension"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.SET_AREA_ENTIRE)))
                .dimensions(leftX + 8, top + 44, colW - 16, 20)
                .build());

        ButtonWidget stopBtn = ButtonWidget.builder(Text.translatable("gui.worldtimeline.action.stop_tracking"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.STOP_TRACKING)))
                .dimensions(leftX + 8, top + 68, colW - 16, 18)
                .build();
        stopBtn.active = stOpt.map(TimelineDtos.TimelineStateDto::trackingActive).orElse(false);
        this.addDrawableChild(stopBtn);

        // Left Card 2: Player Radius
        int radY = top + 98;
        int presetW = (colW - 16 - 9) / 4;
        int[] presets = {32, 64, 128, 256};
        for (int i = 0; i < presets.length; i++) {
            final int r = presets[i];
            this.addDrawableChild(ButtonWidget.builder(Text.literal(r + "m"), btn -> {
                        if (radiusField != null) {
                            radiusField.setText(Integer.toString(r));
                        }
                    })
                    .dimensions(leftX + 8 + i * (presetW + 3), radY + 22, presetW, 18)
                    .build());
        }

        String oldRadius = radiusField != null ? radiusField.getText() : Integer.toString(area != null ? area.radius() : 64);
        radiusField = new TextFieldWidget(this.textRenderer, leftX + 8, radY + 44, 64, 18, Text.literal("Radius"));
        radiusField.setText(oldRadius);
        this.addDrawableChild(radiusField);

        this.addDrawableChild(ButtonWidget.builder(
                        Text.literal("Follow: " + (followPlayerFlag ? "ON" : "OFF")),
                        btn -> {
                            followPlayerFlag = !followPlayerFlag;
                            rebuildWidgets();
                        })
                .dimensions(leftX + 76, radY + 44, colW - 84, 18)
                .build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Apply Radius Around Me"), btn -> {
                    int r = parseIntOr(radiusField.getText(), 64);
                    ClientPlayNetworking.send(new TimelinePackets.ActionC2SPayload(
                            TimelinePackets.ActionType.SET_AREA_RADIUS, "", "",
                            0L, 0L, r, 0, 0, 0, 0, 0, followPlayerFlag, false));
                })
                .dimensions(leftX + 8, radY + 66, colW - 16, 20)
                .build());

        // Left Card 3: Selected Chunks
        int chkY = radY + 96;
        int halfChkW = (colW - 20) / 2;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("+ Current Chunk"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.CHUNKS_ADD_HERE)))
                .dimensions(leftX + 8, chkY + 22, halfChkW, 18)
                .build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("- Current Chunk"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.CHUNKS_REMOVE_HERE)))
                .dimensions(leftX + 12 + halfChkW, chkY + 22, halfChkW, 18)
                .build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Reset Chunk List"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.CHUNKS_RESET)))
                .dimensions(leftX + 8, chkY + 44, colW - 16, 18)
                .build());

        // Right Card: Cuboid Selection & Coordinates
        int thirdW = (colW - 24) / 3;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Set Pos 1 Here"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.SET_SELECTION_POS1)))
                .dimensions(rightX + 8, top + 44, halfChkW, 20)
                .build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Set Pos 2 Here"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.SET_SELECTION_POS2)))
                .dimensions(rightX + 12 + halfChkW, top + 44, halfChkW, 20)
                .build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Confirm Corner Selection"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.CONFIRM_SELECTION)))
                .dimensions(rightX + 8, top + 68, colW - 16, 20)
                .build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Clear Corners"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.CLEAR_SELECTION)))
                .dimensions(rightX + 8, top + 92, halfChkW, 18)
                .build());

        this.addDrawableChild(ButtonWidget.builder(
                        Text.literal("3D Box: " + (stateHolder.isOverlayVisible() ? "ON" : "OFF")),
                        btn -> {
                            stateHolder.toggleOverlay();
                            rebuildWidgets();
                        })
                .dimensions(rightX + 12 + halfChkW, top + 92, halfChkW, 18)
                .build());

        // Direct Cuboid coordinate entry
        int coordY = top + 132;
        TimelineDtos.SelectionDto sel = stOpt.map(TimelineDtos.TimelineStateDto::selection).orElse(null);
        x1Field = coordBox(rightX + 8, coordY, thirdW, x1Field, sel != null && sel.hasPos1() ? sel.x1() : -16);
        y1Field = coordBox(rightX + 12 + thirdW, coordY, thirdW, y1Field, sel != null && sel.hasPos1() ? sel.y1() : 60);
        z1Field = coordBox(rightX + 16 + thirdW * 2, coordY, thirdW, z1Field, sel != null && sel.hasPos1() ? sel.z1() : -16);

        x2Field = coordBox(rightX + 8, coordY + 24, thirdW, x2Field, sel != null && sel.hasPos2() ? sel.x2() : 16);
        y2Field = coordBox(rightX + 12 + thirdW, coordY + 24, thirdW, y2Field, sel != null && sel.hasPos2() ? sel.y2() : 100);
        z2Field = coordBox(rightX + 16 + thirdW * 2, coordY + 24, thirdW, z2Field, sel != null && sel.hasPos2() ? sel.z2() : 16);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Apply Exact Cuboid Bounds"), btn ->
                        ClientPlayNetworking.send(new TimelinePackets.ActionC2SPayload(
                                TimelinePackets.ActionType.SET_AREA_CUBOID, "", "",
                                0L, 0L,
                                parseIntOr(x1Field.getText(), -16),
                                parseIntOr(y1Field.getText(), 60),
                                parseIntOr(z1Field.getText(), -16),
                                parseIntOr(x2Field.getText(), 16),
                                parseIntOr(y2Field.getText(), 100),
                                parseIntOr(z2Field.getText(), 16),
                                false, false)))
                .dimensions(rightX + 8, coordY + 48, colW - 16, 20)
                .build());
    }

    private void buildScheduleTab(int top, int bottom, Optional<TimelineDtos.TimelineStateDto> stOpt) {
        int leftX = panelX + 12;
        int colW = (panelW - 34) / 2;
        int rightX = leftX + colW + 10;

        boolean autoOn = stOpt.map(TimelineDtos.TimelineStateDto::autoEnabled).orElse(false);
        TimerStatus timerStatus = stOpt.map(TimelineDtos.TimelineStateDto::timerStatus).orElse(TimerStatus.DISABLED);

        int halfW = (colW - 20) / 2;
        this.addDrawableChild(ButtonWidget.builder(
                        Text.literal(autoOn ? "Disable Auto-Save" : "Enable Auto-Save"),
                        btn -> ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(
                                autoOn ? TimelinePackets.ActionType.AUTO_DISABLE : TimelinePackets.ActionType.AUTO_ENABLE)))
                .dimensions(leftX + 8, top + 40, halfW, 20)
                .build());

        boolean paused = timerStatus == TimerStatus.PAUSED;
        ButtonWidget pauseBtn = ButtonWidget.builder(
                        Text.literal(paused ? "Resume Timer" : "Pause Timer"),
                        btn -> ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(
                                paused ? TimelinePackets.ActionType.AUTO_RESUME : TimelinePackets.ActionType.AUTO_PAUSE)))
                .dimensions(leftX + 12 + halfW, top + 40, halfW, 20)
                .build();
        pauseBtn.active = autoOn;
        this.addDrawableChild(pauseBtn);

        // Interval presets
        int presetW = (colW - 16 - 9) / 4;
        String[] presetLabels = {"5m", "10m", "30m", "1h"};
        long[] presetMillis = {5 * 60_000L, 10 * 60_000L, 30 * 60_000L, 60 * 60_000L};
        for (int i = 0; i < 4; i++) {
            final long ms = presetMillis[i];
            final String lbl = presetLabels[i];
            this.addDrawableChild(ButtonWidget.builder(Text.literal(lbl), btn -> {
                        if (intervalField != null) {
                            intervalField.setText(lbl);
                        }
                        ClientPlayNetworking.send(new TimelinePackets.ActionC2SPayload(
                                TimelinePackets.ActionType.SET_INTERVAL, "", "",
                                ms, 0L, 0, 0, 0, 0, 0, 0, false, false));
                    })
                    .dimensions(leftX + 8 + i * (presetW + 3), top + 78, presetW, 18)
                    .build());
        }

        String defaultInt = stOpt.map(s -> DurationParser.format(s.intervalMillis())).orElse("10m");
        String curInt = intervalField != null ? intervalField.getText() : defaultInt;
        intervalField = new TextFieldWidget(this.textRenderer, leftX + 8, top + 100, colW - 80, 18, Text.literal("Interval"));
        intervalField.setText(curInt);
        this.addDrawableChild(intervalField);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Apply"), btn -> {
                    try {
                        long ms = DurationParser.parseMillis(intervalField.getText().trim());
                        ClientPlayNetworking.send(new TimelinePackets.ActionC2SPayload(
                                TimelinePackets.ActionType.SET_INTERVAL, "", "",
                                ms, 0L, 0, 0, 0, 0, 0, 0, false, false));
                    } catch (IllegalArgumentException e) {
                        ClientTimelineState.get().showBanner(false, e.getMessage());
                    }
                })
                .dimensions(leftX + colW - 68, top + 100, 60, 18)
                .build());

        // Lifecycle triggers
        this.addDrawableChild(ButtonWidget.builder(
                        Text.literal("Save on World Exit: " + (exitTriggerFlag ? "ON" : "OFF")),
                        btn -> {
                            exitTriggerFlag = !exitTriggerFlag;
                            ClientPlayNetworking.send(new TimelinePackets.ActionC2SPayload(
                                    TimelinePackets.ActionType.SET_TRIGGERS, "", "",
                                    0L, 0L, 0, 0, 0, 0, 0, 0, exitTriggerFlag, disconnectTriggerFlag));
                            rebuildWidgets();
                        })
                .dimensions(leftX + 8, top + 132, colW - 16, 20)
                .build());

        this.addDrawableChild(ButtonWidget.builder(
                        Text.literal("Save on Disconnect: " + (disconnectTriggerFlag ? "ON" : "OFF")),
                        btn -> {
                            disconnectTriggerFlag = !disconnectTriggerFlag;
                            ClientPlayNetworking.send(new TimelinePackets.ActionC2SPayload(
                                    TimelinePackets.ActionType.SET_TRIGGERS, "", "",
                                    0L, 0L, 0, 0, 0, 0, 0, 0, exitTriggerFlag, disconnectTriggerFlag));
                            rebuildWidgets();
                        })
                .dimensions(leftX + 8, top + 156, colW - 16, 20)
                .build());

        // Right Column: Retention Policy & Cleanup
        long defaultMb = stOpt.map(s -> s.maxStorageBytes() / (1024L * 1024L)).orElse(2048L);
        int defaultMaxCount = stOpt.map(TimelineDtos.TimelineStateDto::maxSnapshots).orElse(200);
        long defaultDays = stOpt.map(s -> s.maxAgeMillis() / 86_400_000L).orElse(30L);

        maxSizeMbField = new TextFieldWidget(this.textRenderer, rightX + 8, top + 52, colW - 16, 18, Text.literal("Max MB"));
        maxSizeMbField.setText(Long.toString(defaultMb));
        this.addDrawableChild(maxSizeMbField);

        maxCountField = new TextFieldWidget(this.textRenderer, rightX + 8, top + 88, colW - 16, 18, Text.literal("Max Snapshots"));
        maxCountField.setText(Integer.toString(defaultMaxCount));
        this.addDrawableChild(maxCountField);

        maxAgeDaysField = new TextFieldWidget(this.textRenderer, rightX + 8, top + 124, colW - 16, 18, Text.literal("Max Age Days"));
        maxAgeDaysField.setText(Long.toString(defaultDays));
        this.addDrawableChild(maxAgeDaysField);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Save Retention Policy"), btn -> {
                    long mb = Math.max(0L, parseLongOr(maxSizeMbField.getText(), 2048L));
                    int cnt = Math.max(0, parseIntOr(maxCountField.getText(), 200));
                    long days = Math.max(0L, parseLongOr(maxAgeDaysField.getText(), 30L));
                    ClientPlayNetworking.send(new TimelinePackets.ActionC2SPayload(
                            TimelinePackets.ActionType.SET_RETENTION, "", "",
                            mb * 1024L * 1024L, days * 86_400_000L, cnt, 0, 0, 0, 0, 0, false, false));
                })
                .dimensions(rightX + 8, top + 148, colW - 16, 20)
                .build());

        int thirdBtnW = (colW - 24) / 3;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Preview Clean"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.CLEANUP_PREVIEW)))
                .dimensions(rightX + 8, top + 174, thirdBtnW, 18)
                .build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Clean Auto"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.CLEANUP_RUN)))
                .dimensions(rightX + 12 + thirdBtnW, top + 174, thirdBtnW, 18)
                .build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Force Clean"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.simple(TimelinePackets.ActionType.CLEANUP_FORCE)))
                .dimensions(rightX + 16 + thirdBtnW * 2, top + 174, thirdBtnW, 18)
                .build());
    }

    private void buildArchivesTab(int top, int bottom, Optional<TimelineDtos.TimelineStateDto> stOpt) {
        int leftX = panelX + 12;
        int colW = (panelW - 34) / 2;
        int rightX = leftX + colW + 10;

        String prevName = archiveNameField != null ? archiveNameField.getText() : "backup-" + (System.currentTimeMillis() / 1000L);
        archiveNameField = new TextFieldWidget(this.textRenderer, leftX + 8, top + 38, colW - 16, 18, Text.literal("Archive Name"));
        archiveNameField.setText(prevName);
        this.addDrawableChild(archiveNameField);

        List<TimelineDtos.SnapshotEntryDto> snaps = stOpt.map(TimelineDtos.TimelineStateDto::snapshots).orElse(List.of());
        TimelineDtos.SnapshotEntryDto selected = (!snaps.isEmpty() && selectedSnapshotIndex >= 0 && selectedSnapshotIndex < snaps.size())
                ? snaps.get(selectedSnapshotIndex)
                : null;

        ButtonWidget exportSelBtn = ButtonWidget.builder(Text.literal("Export Selected Chain (.zip)"), btn -> {
                    if (selected != null) {
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.withTwoTexts(
                                TimelinePackets.ActionType.EXPORT_SNAPSHOT,
                                Long.toString(selected.sequence()),
                                archiveNameField.getText().trim()));
                    }
                })
                .dimensions(leftX + 8, top + 64, colW - 16, 20)
                .build();
        exportSelBtn.active = (selected != null);
        this.addDrawableChild(exportSelBtn);

        ButtonWidget exportAllBtn = ButtonWidget.builder(Text.literal("Export All Dimension Snapshots"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.withTwoTexts(
                                TimelinePackets.ActionType.EXPORT_ALL, "", archiveNameField.getText().trim())))
                .dimensions(leftX + 8, top + 88, colW - 16, 20)
                .build();
        exportAllBtn.active = !snaps.isEmpty();
        this.addDrawableChild(exportAllBtn);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Import Archive by Name"), btn ->
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.withTwoTexts(
                                TimelinePackets.ActionType.IMPORT_ARCHIVE, "", archiveNameField.getText().trim())))
                .dimensions(leftX + 8, top + 120, colW - 16, 20)
                .build());

        // Quick import buttons for detected export files
        List<String> files = stOpt.map(TimelineDtos.TimelineStateDto::exportFiles).orElse(List.of());
        int maxShown = Math.min(8, files.size());
        for (int i = 0; i < maxShown; i++) {
            final String fileName = files.get(i);
            this.addDrawableChild(ButtonWidget.builder(Text.literal("Import " + fileName), btn -> {
                        archiveNameField.setText(fileName);
                        ClientPlayNetworking.send(TimelinePackets.ActionC2SPayload.withTwoTexts(
                                TimelinePackets.ActionType.IMPORT_ARCHIVE, "", fileName));
                    })
                    .dimensions(rightX + 8, top + 36 + i * 22, colW - 16, 19)
                    .build());
        }
    }

    private TextFieldWidget coordBox(int x, int y, int w, TextFieldWidget existing, int fallback) {
        String text = existing != null ? existing.getText() : Integer.toString(fallback);
        TextFieldWidget field = new TextFieldWidget(this.textRenderer, x, y, w, 18, Text.literal("Coord"));
        field.setText(text);
        this.addDrawableChild(field);
        return field;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, BG_DIM);

        // Main outer panel
        drawCard(context, panelX, panelY, panelW, panelH, PANEL_BG, BORDER_SUBTLE);

        ClientTimelineState stateHolder = ClientTimelineState.get();
        Optional<TimelineDtos.TimelineStateDto> stOpt = stateHolder.state();

        // Header Bar
        context.drawTextWithShadow(this.textRenderer, "WorldTimeline", panelX + 14, panelY + 13, TEXT_PRIMARY);
        if (stOpt.isPresent()) {
            TimelineDtos.TimelineStateDto st = stOpt.get();
            String badgeText = st.trackingActive() ? "TRACKING" : "IDLE";
            int badgeColor = st.trackingActive() ? ACCENT_EMERALD : TEXT_MUTED;
            context.drawTextWithShadow(this.textRenderer, badgeText, panelX + 94, panelY + 13, badgeColor);
            String metaSummary = st.dimensionId() + "  |  " + st.snapshots().size() + " snapshots  |  "
                    + TimelineService.formatBytes(st.totalDiskBytes());
            context.drawTextWithShadow(this.textRenderer, metaSummary, panelX + 158, panelY + 13, TEXT_MUTED);
        } else {
            context.drawTextWithShadow(this.textRenderer, "Syncing with server...", panelX + 98, panelY + 13, TEXT_MUTED);
        }

        int contentTop = panelY + 62;
        int contentBottom = panelY + panelH - 12;
        int tab = stateHolder.activeTabIndex();

        if (tab == 0) {
            renderTimelineTab(context, contentTop, contentBottom, mouseX, mouseY, stOpt, stateHolder);
        } else if (tab == 1) {
            renderAreaTab(context, contentTop, contentBottom, stOpt);
        } else if (tab == 2) {
            renderScheduleTab(context, contentTop, contentBottom, stOpt);
        } else {
            renderArchivesTab(context, contentTop, contentBottom, stOpt);
        }

        // Notification Banner (bottom of panel)
        stateHolder.activeBanner().ifPresent(banner -> {
            int bannerH = 20;
            int bannerY = panelY + panelH - bannerH - 8;
            int bg = banner.success() ? 0xEE064E3B : 0xEE7F1D1D;
            int accent = banner.success() ? ACCENT_EMERALD : ACCENT_ROSE;
            drawCard(context, panelX + 12, bannerY, panelW - 24, bannerH, bg, accent);
            context.drawTextWithShadow(this.textRenderer, banner.message(), panelX + 20, bannerY + 6, TEXT_PRIMARY);
        });

        super.render(context, mouseX, mouseY, delta);
    }

    private void renderTimelineTab(
            DrawContext context, int top, int bottom, int mouseX, int mouseY,
            Optional<TimelineDtos.TimelineStateDto> stOpt, ClientTimelineState stateHolder) {
        int leftX = panelX + 12;
        int leftW = (int) (panelW * 0.56);
        int rightX = leftX + leftW + 10;
        int rightW = panelX + panelW - 12 - rightX;

        int listTop = top + 24;
        int listH = bottom - listTop;
        drawCard(context, leftX, listTop, leftW, listH, CARD_BG, BORDER_SUBTLE);

        List<TimelineDtos.SnapshotEntryDto> filtered = filteredSnapshots(stOpt);
        if (filtered.isEmpty()) {
            context.drawCenteredTextWithShadow(this.textRenderer,
                    stOpt.isEmpty() ? "Waiting for server data..." : "No snapshots recorded yet.",
                    leftX + leftW / 2, listTop + listH / 2 - 4, TEXT_MUTED);
        } else {
            int rowH = 34;
            int visibleRows = Math.max(1, (listH - 8) / rowH);
            int maxOffset = Math.max(0, filtered.size() - visibleRows);
            scrollOffset = Math.max(0, Math.min(scrollOffset, maxOffset));

            for (int i = 0; i < visibleRows && (scrollOffset + i) < filtered.size(); i++) {
                int idx = scrollOffset + i;
                TimelineDtos.SnapshotEntryDto entry = filtered.get(idx);
                int rowY = listTop + 4 + i * rowH;
                boolean isSelected = (idx == selectedSnapshotIndex);
                boolean isHovered = mouseX >= leftX + 4 && mouseX <= leftX + leftW - 4
                        && mouseY >= rowY && mouseY <= rowY + rowH - 3;

                int rowBg = isSelected ? CARD_SELECTED : (isHovered ? 0xF0223047 : 0xCC162032);
                int border = isSelected ? ACCENT_CYAN : 0xFF283548;
                drawCard(context, leftX + 4, rowY, leftW - 8, rowH - 3, rowBg, border);

                int badgeColor = switch (entry.type()) {
                    case MANUAL_CHECKPOINT -> ACCENT_EMERALD;
                    case PRE_RESTORE_BACKUP -> ACCENT_AMBER;
                    case RESTORATION_CHECKPOINT -> ACCENT_ROSE;
                    default -> ACCENT_CYAN;
                };
                context.fill(leftX + 5, rowY + 1, leftX + 8, rowY + rowH - 4, badgeColor);

                String title = "#" + entry.sequence() + " • " + formatType(entry.type().name())
                        + " (" + entry.kind().name().toLowerCase(Locale.ROOT) + ")";
                context.drawTextWithShadow(this.textRenderer, title, leftX + 13, rowY + 5, TEXT_PRIMARY);

                String sizeStr = TimelineService.formatBytes(entry.sizeBytes());
                context.drawTextWithShadow(this.textRenderer, sizeStr,
                        leftX + leftW - 10 - this.textRenderer.getWidth(sizeStr), rowY + 5, TEXT_MUTED);

                String sub = TIME_FMT.format(Instant.ofEpochMilli(entry.createdAtEpochMillis()))
                        + "  |  " + entry.changedBlocks() + " blk"
                        + (entry.description().isEmpty() ? "" : "  |  " + entry.description());
                String trimmedSub = this.textRenderer.trimToWidth(sub, leftW - 22);
                context.drawTextWithShadow(this.textRenderer, trimmedSub, leftX + 13, rowY + 18, TEXT_MUTED);
            }
        }

        // Right card 1: Manual Checkpoint
        drawCard(context, rightX, top, rightW, 70, CARD_BG, BORDER_SUBTLE);
        context.drawTextWithShadow(this.textRenderer, "Manual Checkpoint", rightX + 8, top + 8, TEXT_PRIMARY);

        // Right card 2: Snapshot Inspector & Restore
        int restoreCardY = top + 76;
        drawCard(context, rightX, restoreCardY, rightW, 120, CARD_BG, BORDER_SUBTLE);
        context.drawTextWithShadow(this.textRenderer, "Snapshot Restore", rightX + 8, restoreCardY + 8, TEXT_PRIMARY);
        if (!filtered.isEmpty() && selectedSnapshotIndex >= 0 && selectedSnapshotIndex < filtered.size()) {
            TimelineDtos.SnapshotEntryDto sel = filtered.get(selectedSnapshotIndex);
            context.drawTextWithShadow(this.textRenderer,
                    "Selected: #" + sel.sequence() + " [" + sel.id().substring(0, 8) + "]",
                    rightX + 8, restoreCardY + 23, ACCENT_CYAN);
            context.drawTextWithShadow(this.textRenderer,
                    "Changes: " + sel.changedBlocks() + " blocks, " + sel.modifiedBlockEntities() + " BEs",
                    rightX + 8, restoreCardY + 36, TEXT_MUTED);
            String scopeTxt = this.textRenderer.trimToWidth("Scope: " + sel.areaSummary(), rightW - 16);
            context.drawTextWithShadow(this.textRenderer, scopeTxt, rightX + 8, restoreCardY + 49, TEXT_MUTED);
        } else {
            context.drawTextWithShadow(this.textRenderer, "Select a snapshot on the left.", rightX + 8, restoreCardY + 28, TEXT_MUTED);
        }

        // Right card 3: Active 3D Restore Preview Summary
        stateHolder.activePreview().ifPresent(prev -> {
            int confirmY = restoreCardY + 124;
            drawCard(context, rightX, confirmY, rightW, 98, 0xF21E2419, ACCENT_AMBER);
            context.drawTextWithShadow(this.textRenderer,
                    "Active 3D Preview (#" + prev.targetSequence() + ")", rightX + 8, confirmY + 7, ACCENT_AMBER);
            if (prev.noOp()) {
                context.drawTextWithShadow(this.textRenderer, "No differences in target area.", rightX + 8, confirmY + 22, TEXT_PRIMARY);
            } else {
                context.drawTextWithShadow(this.textRenderer,
                        "+" + prev.added() + " added  -" + prev.removed() + " removed  ~" + prev.modified() + " mod",
                        rightX + 8, confirmY + 21, TEXT_PRIMARY);
                context.drawTextWithShadow(this.textRenderer,
                        "Chunks: " + prev.chunksChanged() + " | Ops: " + prev.plannedOps()
                                + (prev.skippedUnloadedChunks() > 0 ? " | Skip: " + prev.skippedUnloadedChunks() : ""),
                        rightX + 8, confirmY + 34, TEXT_MUTED);
            }
        });
    }

    private void renderAreaTab(DrawContext context, int top, int bottom, Optional<TimelineDtos.TimelineStateDto> stOpt) {
        int leftX = panelX + 12;
        int colW = (panelW - 34) / 2;
        int rightX = leftX + colW + 10;

        drawCard(context, leftX, top, colW, 92, CARD_BG, BORDER_SUBTLE);
        context.drawTextWithShadow(this.textRenderer, "Active Tracking Scope", leftX + 8, top + 8, TEXT_PRIMARY);
        String activeSummary = stOpt.map(s -> s.area().summary()).orElse("None");
        context.drawTextWithShadow(this.textRenderer,
                this.textRenderer.trimToWidth(activeSummary, colW - 16), leftX + 8, top + 24, ACCENT_CYAN);

        int radY = top + 98;
        drawCard(context, leftX, radY, colW, 90, CARD_BG, BORDER_SUBTLE);
        context.drawTextWithShadow(this.textRenderer, "Player Radius Mode", leftX + 8, radY + 8, TEXT_PRIMARY);

        int chkY = radY + 96;
        drawCard(context, leftX, chkY, colW, 68, CARD_BG, BORDER_SUBTLE);
        int chunkCount = stOpt.filter(s -> s.area().mode() == AreaMode.SELECTED_CHUNKS)
                .map(s -> s.area().chunkCount()).orElse(0);
        context.drawTextWithShadow(this.textRenderer, "Selected Chunks (" + chunkCount + " active)", leftX + 8, chkY + 8, TEXT_PRIMARY);

        drawCard(context, rightX, top, colW, bottom - top - 28, CARD_BG, BORDER_SUBTLE);
        context.drawTextWithShadow(this.textRenderer, "Cuboid Region Selection", rightX + 8, top + 8, TEXT_PRIMARY);
        String cornerInfo = stOpt.map(s -> {
            TimelineDtos.SelectionDto sel = s.selection();
            String p1 = sel.hasPos1() ? (sel.x1() + "," + sel.y1() + "," + sel.z1()) : "unset";
            String p2 = sel.hasPos2() ? (sel.x2() + "," + sel.y2() + "," + sel.z2()) : "unset";
            return "Pos1: " + p1 + "  |  Pos2: " + p2;
        }).orElse("Pos1: unset  |  Pos2: unset");
        context.drawTextWithShadow(this.textRenderer,
                this.textRenderer.trimToWidth(cornerInfo, colW - 16), rightX + 8, top + 24, TEXT_MUTED);
        context.drawTextWithShadow(this.textRenderer, "Direct Coordinates (X1 Y1 Z1 / X2 Y2 Z2)", rightX + 8, top + 118, TEXT_MUTED);
    }

    private void renderScheduleTab(DrawContext context, int top, int bottom, Optional<TimelineDtos.TimelineStateDto> stOpt) {
        int leftX = panelX + 12;
        int colW = (panelW - 34) / 2;
        int rightX = leftX + colW + 10;

        drawCard(context, leftX, top, colW, 184, CARD_BG, BORDER_SUBTLE);
        context.drawTextWithShadow(this.textRenderer, "Auto-Save Schedule & Triggers", leftX + 8, top + 8, TEXT_PRIMARY);
        String timerInfo = stOpt.map(s -> "Timer: " + s.timerStatus().name()
                + (s.millisUntilNext() >= 0 ? " (next in " + DurationParser.format(s.millisUntilNext()) + ")" : ""))
                .orElse("Timer: DISABLED");
        context.drawTextWithShadow(this.textRenderer, timerInfo, leftX + 8, top + 23, ACCENT_CYAN);
        context.drawTextWithShadow(this.textRenderer, "Interval Presets & Custom Duration", leftX + 8, top + 66, TEXT_MUTED);

        drawCard(context, rightX, top, colW, 200, CARD_BG, BORDER_SUBTLE);
        context.drawTextWithShadow(this.textRenderer, "Storage Retention & Cleanup", rightX + 8, top + 8, TEXT_PRIMARY);
        String usage = stOpt.map(s -> "Used: " + TimelineService.formatBytes(s.totalDiskBytes())
                + " across " + s.snapshots().size() + " snapshot(s)").orElse("Used: 0 B");
        context.drawTextWithShadow(this.textRenderer, usage, rightX + 8, top + 23, ACCENT_EMERALD);
        context.drawTextWithShadow(this.textRenderer, "Max Storage (MB, 0 = unlimited)", rightX + 8, top + 40, TEXT_MUTED);
        context.drawTextWithShadow(this.textRenderer, "Max Snapshots (0 = unlimited)", rightX + 8, top + 76, TEXT_MUTED);
        context.drawTextWithShadow(this.textRenderer, "Max Age (Days, 0 = unlimited)", rightX + 8, top + 112, TEXT_MUTED);
    }

    private void renderArchivesTab(DrawContext context, int top, int bottom, Optional<TimelineDtos.TimelineStateDto> stOpt) {
        int leftX = panelX + 12;
        int colW = (panelW - 34) / 2;
        int rightX = leftX + colW + 10;

        drawCard(context, leftX, top, colW, 152, CARD_BG, BORDER_SUBTLE);
        context.drawTextWithShadow(this.textRenderer, "Export / Import Portable .zip", leftX + 8, top + 8, TEXT_PRIMARY);
        context.drawTextWithShadow(this.textRenderer, "Archive File Name (in dimension exports/)", leftX + 8, top + 24, TEXT_MUTED);

        drawCard(context, rightX, top, colW, bottom - top - 28, CARD_BG, BORDER_SUBTLE);
        context.drawTextWithShadow(this.textRenderer, "Available Archives in exports/", rightX + 8, top + 8, TEXT_PRIMARY);
        int fileCount = stOpt.map(s -> s.exportFiles().size()).orElse(0);
        if (fileCount == 0) {
            context.drawTextWithShadow(this.textRenderer, "No .zip archives found in exports/.", rightX + 8, top + 28, TEXT_MUTED);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        ClientTimelineState stateHolder = ClientTimelineState.get();
        if (stateHolder.activeTabIndex() == 0 && button == 0) {
            int leftX = panelX + 12;
            int leftW = (int) (panelW * 0.56);
            int listTop = panelY + 86;
            int listH = (panelY + panelH - 12) - listTop;
            if (mouseX >= leftX + 4 && mouseX <= leftX + leftW - 4 && mouseY >= listTop + 4 && mouseY <= listTop + listH - 4) {
                int rowH = 34;
                int clickedRow = (int) ((mouseY - (listTop + 4)) / rowH);
                List<TimelineDtos.SnapshotEntryDto> filtered = filteredSnapshots(stateHolder.state());
                int idx = scrollOffset + clickedRow;
                if (idx >= 0 && idx < filtered.size()) {
                    selectedSnapshotIndex = idx;
                    rebuildWidgets();
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        ClientTimelineState stateHolder = ClientTimelineState.get();
        if (stateHolder.activeTabIndex() == 0) {
            List<TimelineDtos.SnapshotEntryDto> filtered = filteredSnapshots(stateHolder.state());
            int listH = (panelY + panelH - 12) - (panelY + 86);
            int visibleRows = Math.max(1, (listH - 8) / 34);
            int maxOffset = Math.max(0, filtered.size() - visibleRows);
            if (verticalAmount < 0) {
                scrollOffset = Math.min(maxOffset, scrollOffset + 1);
                return true;
            } else if (verticalAmount > 0) {
                scrollOffset = Math.max(0, scrollOffset - 1);
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private List<TimelineDtos.SnapshotEntryDto> filteredSnapshots(Optional<TimelineDtos.TimelineStateDto> stOpt) {
        if (stOpt.isEmpty()) {
            return List.of();
        }
        List<TimelineDtos.SnapshotEntryDto> all = stOpt.get().snapshots();
        if (searchFilter.isBlank()) {
            return all;
        }
        String q = searchFilter.trim().toLowerCase(Locale.ROOT);
        List<TimelineDtos.SnapshotEntryDto> out = new ArrayList<>();
        for (TimelineDtos.SnapshotEntryDto entry : all) {
            String hay = ("#" + entry.sequence() + " " + entry.type().name() + " " + entry.description() + " " + entry.areaSummary())
                    .toLowerCase(Locale.ROOT);
            if (hay.contains(q)) {
                out.add(entry);
            }
        }
        return out;
    }

    private static void drawCard(DrawContext context, int x, int y, int w, int h, int fillColor, int borderColor) {
        context.fill(x, y, x + w, y + h, fillColor);
        context.fill(x, y, x + w, y + 1, borderColor);
        context.fill(x, y + h - 1, x + w, y + h, borderColor);
        context.fill(x, y, x + 1, y + h, borderColor);
        context.fill(x + w - 1, y, x + w, y + h, borderColor);
    }

    private static String formatType(String raw) {
        return switch (raw) {
            case "AUTO_SNAPSHOT" -> "Auto";
            case "MANUAL_CHECKPOINT" -> "Manual";
            case "PRE_RESTORE_BACKUP" -> "Pre-Restore Backup";
            case "RESTORATION_CHECKPOINT" -> "Restored";
            default -> raw;
        };
    }

    private static int parseIntOr(String raw, int fallback) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long parseLongOr(String raw, long fallback) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
