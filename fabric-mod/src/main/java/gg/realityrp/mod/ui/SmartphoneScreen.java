package gg.realityrp.mod.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.config.RealitySettings;
import gg.realityrp.mod.phone.PhoneClientManager;
import gg.realityrp.mod.phone.PhoneClientManager.ActiveCallState;
import gg.realityrp.mod.phone.PhoneClientManager.CallHistoryEntry;
import gg.realityrp.mod.phone.PhoneClientManager.ContactEntry;
import gg.realityrp.mod.phone.PhoneClientManager.ConversationSummary;
import gg.realityrp.mod.phone.PhoneClientManager.DirectoryEntry;
import gg.realityrp.mod.phone.PhoneClientManager.MemberEntry;
import gg.realityrp.mod.phone.PhoneClientManager.PhoneMessage;
import gg.realityrp.mod.ui.theme.RealityButton;
import gg.realityrp.mod.ui.theme.RealityTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SmartphoneScreen extends Screen {

    public enum App {
        HOME,
        TELEPHONE,
        MESSAGES,
        CONTACTS,
        DISCORD_RP,
        SETTINGS
    }

    private enum TelTab {
        DIALER,
        RECENTS,
        CALL
    }

    private enum MsgView {
        LIST,
        THREAD,
        NEW_GROUP,
        GROUP_INFO
    }

    private enum DiscordTab {
        CHANNELS,
        DMS,
        CITIZENS
    }

    private static final DateTimeFormatter CLOCK_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final PhoneClientManager phone;
    private final long openedAtMs = System.currentTimeMillis();
    private long appTransitionAtMs = System.currentTimeMillis();

    private App currentApp = App.HOME;
    private TelTab telTab = TelTab.DIALER;
    private MsgView msgView = MsgView.LIST;
    private DiscordTab discordTab = DiscordTab.CHANNELS;

    private String selectedConversationId = null;
    private String msgChannelApp = "messages"; // "messages" | "discord_rp"
    private int listScroll = 0;
    private int threadScroll = 0;

    // Layout geometry
    private int phoneX, phoneY, phoneW, phoneH;
    private int screenX, screenY, screenW, screenH;
    private int statusH = 18;
    private int navH = 24;
    private int contentY, contentH;

    // App interactive text fields (preserved across refresh rebuilds)
    private String dialBuffer = "";
    private String draftDmTarget = "";
    private String draftMsgBody = "";
    private String draftContactSearch = "";
    private String draftContactName = "";
    private String draftContactPhone = "";
    private String draftGroupTitle = "";
    private String draftGroupMembers = "";
    private String draftGroupAddMember = "";

    private EditBox activeBox1;
    private EditBox activeBox2;
    private EditBox activeBox3;

    public SmartphoneScreen() {
        this(App.HOME);
    }

    public SmartphoneScreen(App initialApp) {
        super(Component.literal("RealityRP — Smartphone"));
        this.phone = RealityRPClientMod.phoneManager();
        if (initialApp != null) {
            this.currentApp = initialApp;
        }
        if (this.phone != null && this.phone.activeCall() != null) {
            this.currentApp = App.TELEPHONE;
            this.telTab = TelTab.CALL;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        captureDraftFields();
        clearWidgets();
        activeBox1 = null;
        activeBox2 = null;
        activeBox3 = null;
        computeGeometry();

        if (phone != null && phone.activeCall() != null && phone.activeCall().isRinging() && currentApp == App.HOME) {
            currentApp = App.TELEPHONE;
            telTab = TelTab.CALL;
        }

        // Bottom OS Navigation Bar
        int navY = screenY + screenH - navH;
        int navBtnW = (screenW - 12) / 3;
        addRenderableWidget(RealityButton.ghost(screenX + 4, navY + 3, navBtnW, 18, "< Back", this::handleBackAction));
        addRenderableWidget(RealityButton.secondary(screenX + 6 + navBtnW, navY + 3, navBtnW, 18, "Home", () -> switchApp(App.HOME)));
        addRenderableWidget(RealityButton.ghost(screenX + 8 + navBtnW * 2, navY + 3, navBtnW, 18, "Prefs",
                () -> Minecraft.getInstance().setScreen(new GlobalSettingsScreen(this))));

        // Build current app widgets
        switch (currentApp) {
            case HOME -> initHomeApp();
            case TELEPHONE -> initTelephoneApp();
            case MESSAGES -> initMessagesApp();
            case CONTACTS -> initContactsApp();
            case DISCORD_RP -> initDiscordApp();
            case SETTINGS -> initSettingsApp();
        }
    }

    private void computeGeometry() {
        this.phoneW = Math.min(260, Math.max(210, this.width - 20));
        this.phoneH = Math.min(342, Math.max(236, this.height - 10));
        this.phoneX = (this.width - phoneW) / 2;
        this.phoneY = (this.height - phoneH) / 2;

        int bezel = 7;
        this.screenX = phoneX + bezel;
        this.screenY = phoneY + bezel + 6; // space for top speaker slit
        this.screenW = phoneW - bezel * 2;
        this.screenH = phoneH - bezel * 2 - 8;

        this.contentY = screenY + statusH + 2;
        this.contentH = screenH - statusH - navH - 4;
    }

    private void switchApp(App next) {
        captureDraftFields();
        this.currentApp = next;
        this.listScroll = 0;
        this.threadScroll = 0;
        this.appTransitionAtMs = System.currentTimeMillis();
        if (next == App.MESSAGES) {
            this.msgChannelApp = "messages";
            this.msgView = MsgView.LIST;
        } else if (next == App.DISCORD_RP) {
            this.msgChannelApp = "discord_rp";
            this.msgView = MsgView.LIST;
        }
        if (phone != null) {
            phone.sendAction("refresh", null);
        }
        rebuildWidgets();
    }

    private void handleBackAction() {
        if (currentApp == App.HOME) {
            onClose();
            return;
        }
        if ((currentApp == App.MESSAGES || currentApp == App.DISCORD_RP) && msgView != MsgView.LIST) {
            msgView = msgView == MsgView.GROUP_INFO ? MsgView.THREAD : MsgView.LIST;
            listScroll = 0;
            threadScroll = 0;
            rebuildWidgets();
            return;
        }
        switchApp(App.HOME);
    }

    public void onPhoneStateUpdated() {
        if (Minecraft.getInstance().screen == this) {
            rebuildWidgets();
        }
    }

    public void onCallStateUpdated() {
        if (phone != null && phone.activeCall() != null && (phone.activeCall().isRinging() || phone.activeCall().isActive())) {
            this.currentApp = App.TELEPHONE;
            this.telTab = TelTab.CALL;
        }
        if (Minecraft.getInstance().screen == this) {
            rebuildWidgets();
        }
    }

    public void onConversationMessagesLoaded(String conversationId) {
        if (conversationId != null && !conversationId.isBlank()) {
            this.selectedConversationId = conversationId;
            if (currentApp == App.MESSAGES || currentApp == App.DISCORD_RP) {
                this.msgView = MsgView.THREAD;
                this.threadScroll = 0;
            }
        }
        if (Minecraft.getInstance().screen == this) {
            rebuildWidgets();
        }
    }

    // ==================== APP INIT METHODS ====================

    private void initHomeApp() {
        int gx = screenX + 10;
        int gy = contentY + 46;
        int colGap = 8;
        int rowGap = 8;
        int tileW = (screenW - 20 - colGap) / 2;
        int tileH = Math.min(46, Math.max(34, (contentH - 60) / 3 - rowGap));

        addAppTile(gx, gy, tileW, tileH, "Telephone", () -> {
            telTab = (phone != null && phone.activeCall() != null) ? TelTab.CALL : TelTab.DIALER;
            switchApp(App.TELEPHONE);
        });
        addAppTile(gx + tileW + colGap, gy, tileW, tileH, "Messages", () -> switchApp(App.MESSAGES));

        addAppTile(gx, gy + tileH + rowGap, tileW, tileH, "Contacts", () -> switchApp(App.CONTACTS));
        addAppTile(gx + tileW + colGap, gy + tileH + rowGap, tileW, tileH, "Discord RP", () -> switchApp(App.DISCORD_RP));

        addAppTile(gx, gy + (tileH + rowGap) * 2, tileW, tileH, "Settings", () -> switchApp(App.SETTINGS));

        // Quick Dial / Emergency / Sync button in remaining tile slot
        addAppTile(gx + tileW + colGap, gy + (tileH + rowGap) * 2, tileW, tileH, "Sync Phone", () -> {
            if (phone != null) phone.sendAction("refresh", null);
        });
    }

    private void addAppTile(int x, int y, int w, int h, String label, Runnable onClick) {
        addRenderableWidget(RealityButton.secondary(x, y, w, h, "", onClick));
    }

    private void initTelephoneApp() {
        int tabW = (screenW - 14) / 3;
        int tabY = contentY + 4;
        addRenderableWidget(new RealityButton(screenX + 4, tabY, tabW, 18, Component.literal("Dialer"),
                telTab == TelTab.DIALER ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                () -> { telTab = TelTab.DIALER; rebuildWidgets(); }));
        addRenderableWidget(new RealityButton(screenX + 7 + tabW, tabY, tabW, 18, Component.literal("Recents"),
                telTab == TelTab.RECENTS ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                () -> { telTab = TelTab.RECENTS; listScroll = 0; rebuildWidgets(); }));
        addRenderableWidget(new RealityButton(screenX + 10 + tabW * 2, tabY, tabW, 18, Component.literal("Active"),
                telTab == TelTab.CALL ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                () -> { telTab = TelTab.CALL; rebuildWidgets(); }));

        int bodyY = tabY + 24;
        ActiveCallState call = phone != null ? phone.activeCall() : null;

        if (telTab == TelTab.CALL) {
            if (call == null || "ENDED".equals(call.state())) {
                addRenderableWidget(RealityButton.secondary(screenX + 36, bodyY + 95, screenW - 72, 20, "Open Dialer", () -> {
                    telTab = TelTab.DIALER;
                    rebuildWidgets();
                }));
                return;
            }
            if ("incoming".equals(call.direction()) && call.isRinging()) {
                int bw = (screenW - 24) / 2;
                addRenderableWidget(RealityButton.success(screenX + 8, bodyY + 132, bw, 22, "Accept", () -> {
                    if (phone != null) phone.sendAction("call_accept", null);
                }));
                addRenderableWidget(RealityButton.danger(screenX + 16 + bw, bodyY + 132, bw, 22, "Decline", () -> {
                    if (phone != null) phone.sendAction("call_decline", null);
                }));
            } else {
                RealitySettings settings = RealityRPClientMod.settings();
                boolean muted = settings != null && settings.micMuted();
                int bw = (screenW - 24) / 2;
                addRenderableWidget(new RealityButton(screenX + 8, bodyY + 132, bw, 22,
                        Component.literal(muted ? "Unmute Mic" : "Mute Mic"),
                        muted ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                        () -> {
                            if (settings != null) {
                                settings.setMicMuted(!settings.micMuted());
                                settings.save(true);
                                rebuildWidgets();
                            }
                        }));
                addRenderableWidget(RealityButton.danger(screenX + 16 + bw, bodyY + 132, bw, 22, "End Call", () -> {
                    if (phone != null) phone.sendAction("call_end", null);
                }));
            }
            return;
        }

        if (telTab == TelTab.DIALER) {
            EditBox dialField = new EditBox(this.font, screenX + 10, bodyY + 18, screenW - 20, 18, Component.literal("Phone number"));
            dialField.setMaxLength(20);
            dialField.setValue(dialBuffer);
            dialField.setHint(Component.literal("555-XXX-XXXX"));
            dialField.setResponder(v -> dialBuffer = v);
            addRenderableWidget(dialField);
            activeBox1 = dialField;

            // Compact 3x4 keypad
            String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "-", "0", "<"};
            int kw = (screenW - 36) / 3;
            int kh = Math.max(18, Math.min(24, (contentH - 122) / 4));
            int ky0 = bodyY + 42;
            for (int i = 0; i < keys.length; i++) {
                int col = i % 3;
                int row = i / 3;
                String k = keys[i];
                int kx = screenX + 14 + col * (kw + 4);
                int ky = ky0 + row * (kh + 3);
                addRenderableWidget(RealityButton.secondary(kx, ky, kw, kh, k, () -> {
                    if ("<".equals(k)) {
                        if (!dialBuffer.isEmpty()) dialBuffer = dialBuffer.substring(0, dialBuffer.length() - 1);
                    } else if (dialBuffer.length() < 16) {
                        dialBuffer += k;
                    }
                    if (activeBox1 != null) activeBox1.setValue(dialBuffer);
                }));
            }

            int callY = Math.min(screenY + screenH - navH - 28, ky0 + 4 * (kh + 3) + 4);
            int half = (screenW - 24) / 2;
            addRenderableWidget(RealityButton.success(screenX + 8, callY, half + 20, 20, "Call Number", () -> {
                String target = dialBuffer.trim();
                if (phone != null && !target.isEmpty()) {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("targetPhoneNumber", target);
                    phone.sendAction("call_dial", obj);
                }
            }));
            addRenderableWidget(RealityButton.ghost(screenX + 12 + half + 20, callY, screenW - 20 - (half + 20), 20, "Clear", () -> {
                dialBuffer = "";
                if (activeBox1 != null) activeBox1.setValue("");
            }));
            return;
        }

        // TelTab.RECENTS
        List<CallHistoryEntry> calls = phone != null ? phone.calls() : List.of();
        int rowH = 30;
        int listH = screenY + screenH - navH - bodyY - 4;
        int visible = Math.max(1, listH / (rowH + 3));
        int start = Math.max(0, Math.min(listScroll, Math.max(0, calls.size() - visible)));
        int y = bodyY + 2;
        for (int i = start; i < Math.min(calls.size(), start + visible); i++) {
            CallHistoryEntry c = calls.get(i);
            int btnY = y + 6;
            addRenderableWidget(RealityButton.success(screenX + screenW - 70, btnY, 30, 16, "Call", () -> {
                if (phone != null && c.otherNumber() != null && !c.otherNumber().isBlank()) {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("targetPhoneNumber", c.otherNumber());
                    phone.sendAction("call_dial", obj);
                }
            }));
            addRenderableWidget(RealityButton.primary(screenX + screenW - 36, btnY, 28, 16, "Msg", () -> startDmByNumber(c.otherNumber(), "messages")));
            y += rowH + 3;
        }
    }

    private void initMessagesApp() {
        if (msgView == MsgView.LIST) {
            EditBox dmField = new EditBox(this.font, screenX + 6, contentY + 4, screenW - 96, 18, Component.literal("Number"));
            dmField.setMaxLength(20);
            dmField.setValue(draftDmTarget);
            dmField.setHint(Component.literal("Number for DM..."));
            dmField.setResponder(v -> draftDmTarget = v);
            addRenderableWidget(dmField);
            activeBox1 = dmField;

            addRenderableWidget(RealityButton.primary(screenX + screenW - 86, contentY + 4, 36, 18, "DM", () -> {
                if (!draftDmTarget.isBlank()) {
                    startDmByNumber(draftDmTarget.trim(), msgChannelApp);
                }
            }));
            addRenderableWidget(RealityButton.secondary(screenX + screenW - 47, contentY + 4, 41, 18, "+Grp", () -> {
                msgView = MsgView.NEW_GROUP;
                rebuildWidgets();
            }));

            List<ConversationSummary> list = filteredConversations(msgChannelApp, null);
            int y = contentY + 28;
            int rowH = 30;
            int visible = Math.max(1, (screenY + screenH - navH - y - 4) / (rowH + 3));
            int start = Math.max(0, Math.min(listScroll, Math.max(0, list.size() - visible)));
            for (int i = start; i < Math.min(list.size(), start + visible); i++) {
                ConversationSummary conv = list.get(i);
                addRenderableWidget(RealityButton.secondary(screenX + screenW - 46, y + 6, 40, 17, "Open", () -> openConversation(conv.id())));
                y += rowH + 3;
            }
        } else if (msgView == MsgView.NEW_GROUP) {
            int y = contentY + 20;
            EditBox titleBox = new EditBox(this.font, screenX + 8, y, screenW - 16, 18, Component.literal("Group Name"));
            titleBox.setMaxLength(40);
            titleBox.setValue(draftGroupTitle);
            titleBox.setHint(Component.literal("Group / Channel Name"));
            titleBox.setResponder(v -> draftGroupTitle = v);
            addRenderableWidget(titleBox);
            activeBox1 = titleBox;

            EditBox membersBox = new EditBox(this.font, screenX + 8, y + 36, screenW - 16, 18, Component.literal("Member Numbers"));
            membersBox.setMaxLength(160);
            membersBox.setValue(draftGroupMembers);
            membersBox.setHint(Component.literal("555-101-1001, 555-101-1002"));
            membersBox.setResponder(v -> draftGroupMembers = v);
            addRenderableWidget(membersBox);
            activeBox2 = membersBox;

            // Quick contact chips to append to group member numbers
            List<ContactEntry> contacts = phone != null ? phone.contacts() : List.of();
            int chipY = y + 64;
            int chipX = screenX + 8;
            for (int i = 0; i < Math.min(4, contacts.size()); i++) {
                ContactEntry c = contacts.get(i);
                String lbl = "+ " + truncate(c.contactName(), 9);
                int cw = Math.min((screenW - 24) / 2, this.font.width(lbl) + 12);
                if (chipX + cw > screenX + screenW - 8) {
                    chipX = screenX + 8;
                    chipY += 20;
                }
                addRenderableWidget(RealityButton.ghost(chipX, chipY, cw, 17, lbl, () -> {
                    if (!draftGroupMembers.contains(c.phoneNumber())) {
                        draftGroupMembers = draftGroupMembers.isBlank()
                                ? c.phoneNumber()
                                : (draftGroupMembers.trim() + ", " + c.phoneNumber());
                        if (activeBox2 != null) activeBox2.setValue(draftGroupMembers);
                    }
                }));
                chipX += cw + 4;
            }

            addRenderableWidget(RealityButton.primary(screenX + 8, screenY + screenH - navH - 26, screenW - 16, 20, "Create Group", () -> {
                if (phone == null || draftGroupTitle.isBlank()) return;
                JsonObject payload = new JsonObject();
                payload.addProperty("title", draftGroupTitle.trim());
                payload.addProperty("channelApp", msgChannelApp);
                JsonArray nums = new JsonArray();
                for (String token : draftGroupMembers.split("[,\\s]+")) {
                    String t = token.trim();
                    if (!t.isEmpty()) nums.add(t);
                }
                payload.add("memberPhoneNumbers", nums);
                phone.sendAction("group_create", payload);
                draftGroupTitle = "";
                draftGroupMembers = "";
                msgView = MsgView.LIST;
                rebuildWidgets();
            }));
        } else if (msgView == MsgView.THREAD) {
            ConversationSummary active = findConversation(selectedConversationId);
            if (active != null && "group".equals(active.kind())) {
                addRenderableWidget(RealityButton.secondary(screenX + screenW - 48, contentY + 3, 42, 16, "Info", () -> {
                    msgView = MsgView.GROUP_INFO;
                    listScroll = 0;
                    rebuildWidgets();
                }));
            }
            int inputY = screenY + screenH - navH - 24;
            EditBox msgField = new EditBox(this.font, screenX + 6, inputY, screenW - 56, 18, Component.literal("Message"));
            msgField.setMaxLength(320);
            msgField.setValue(draftMsgBody);
            msgField.setHint(Component.literal("Write message..."));
            msgField.setResponder(v -> draftMsgBody = v);
            addRenderableWidget(msgField);
            activeBox1 = msgField;
            setInitialFocus(msgField);

            addRenderableWidget(RealityButton.primary(screenX + screenW - 46, inputY, 40, 18, "Send", this::submitCurrentMessage));
        } else if (msgView == MsgView.GROUP_INFO) {
            ConversationSummary active = findConversation(selectedConversationId);
            EditBox addBox = new EditBox(this.font, screenX + 8, contentY + 28, screenW - 60, 18, Component.literal("Phone Number"));
            addBox.setMaxLength(20);
            addBox.setValue(draftGroupAddMember);
            addBox.setHint(Component.literal("Add 555-XXX-XXXX"));
            addBox.setResponder(v -> draftGroupAddMember = v);
            addRenderableWidget(addBox);
            activeBox1 = addBox;

            addRenderableWidget(RealityButton.primary(screenX + screenW - 48, contentY + 28, 40, 18, "Add", () -> {
                if (phone != null && active != null && !draftGroupAddMember.isBlank()) {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("conversationId", active.id());
                    obj.addProperty("targetPhoneNumber", draftGroupAddMember.trim());
                    phone.sendAction("group_add", obj);
                    draftGroupAddMember = "";
                    rebuildWidgets();
                }
            }));

            List<MemberEntry> members = active != null ? active.members() : List.of();
            boolean isOwner = active != null && "owner".equalsIgnoreCase(active.myRole());
            int y = contentY + 54;
            int rowH = 22;
            int visible = Math.max(1, (screenY + screenH - navH - 30 - y) / (rowH + 2));
            int start = Math.max(0, Math.min(listScroll, Math.max(0, members.size() - visible)));
            for (int i = start; i < Math.min(members.size(), start + visible); i++) {
                MemberEntry m = members.get(i);
                boolean isSelf = phone != null && m.characterId().equals(phone.ownCharacterId());
                if (isOwner && !isSelf) {
                    addRenderableWidget(RealityButton.danger(screenX + screenW - 42, y + 3, 34, 15, "Kick", () -> {
                        if (phone != null && active != null) {
                            JsonObject obj = new JsonObject();
                            obj.addProperty("conversationId", active.id());
                            obj.addProperty("targetCharacterId", m.characterId());
                            phone.sendAction("group_remove", obj);
                        }
                    }));
                }
                y += rowH + 2;
            }

            addRenderableWidget(RealityButton.danger(screenX + 8, screenY + screenH - navH - 24, screenW - 16, 18, "Leave Group", () -> {
                if (phone != null && active != null) {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("conversationId", active.id());
                    phone.sendAction("group_leave", obj);
                    msgView = MsgView.LIST;
                    selectedConversationId = null;
                    rebuildWidgets();
                }
            }));
        }
    }

    private void initContactsApp() {
        int y = contentY + 4;
        EditBox searchBox = new EditBox(this.font, screenX + 6, y, screenW - 12, 17, Component.literal("Search contacts"));
        searchBox.setMaxLength(40);
        searchBox.setValue(draftContactSearch);
        searchBox.setHint(Component.literal("Search contacts..."));
        searchBox.setResponder(v -> {
            if (!v.equals(draftContactSearch)) {
                draftContactSearch = v;
                listScroll = 0;
                rebuildWidgets();
            }
        });
        addRenderableWidget(searchBox);
        activeBox1 = searchBox;

        // Add/Edit bar
        int formY = y + 22;
        int nameW = (screenW - 60) / 2;
        EditBox nameBox = new EditBox(this.font, screenX + 6, formY, nameW, 17, Component.literal("Name"));
        nameBox.setMaxLength(32);
        nameBox.setValue(draftContactName);
        nameBox.setHint(Component.literal("Contact Name"));
        nameBox.setResponder(v -> draftContactName = v);
        addRenderableWidget(nameBox);
        activeBox2 = nameBox;

        EditBox numBox = new EditBox(this.font, screenX + 8 + nameW, formY, nameW, 17, Component.literal("Number"));
        numBox.setMaxLength(20);
        numBox.setValue(draftContactPhone);
        numBox.setHint(Component.literal("555-XXX-XXXX"));
        numBox.setResponder(v -> draftContactPhone = v);
        addRenderableWidget(numBox);
        activeBox3 = numBox;

        addRenderableWidget(RealityButton.primary(screenX + screenW - 48, formY, 42, 17, "Save", () -> {
            if (phone != null && !draftContactName.isBlank() && !draftContactPhone.isBlank()) {
                JsonObject obj = new JsonObject();
                obj.addProperty("contactName", draftContactName.trim());
                obj.addProperty("phoneNumber", draftContactPhone.trim());
                phone.sendAction("contact_upsert", obj);
                draftContactName = "";
                draftContactPhone = "";
                rebuildWidgets();
            }
        }));

        List<ContactEntry> filtered = filteredContacts();
        int rowY = formY + 24;
        int rowH = 29;
        int visible = Math.max(1, (screenY + screenH - navH - rowY - 4) / (rowH + 3));
        int start = Math.max(0, Math.min(listScroll, Math.max(0, filtered.size() - visible)));
        for (int i = start; i < Math.min(filtered.size(), start + visible); i++) {
            ContactEntry c = filtered.get(i);
            int bx = screenX + screenW - 102;
            int by = rowY + 6;
            addRenderableWidget(RealityButton.success(bx, by, 28, 16, "Call", () -> {
                if (phone != null) {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("targetPhoneNumber", c.phoneNumber());
                    phone.sendAction("call_dial", obj);
                }
            }));
            addRenderableWidget(RealityButton.primary(bx + 30, by, 26, 16, "Msg", () -> startDmByNumber(c.phoneNumber(), "messages")));
            addRenderableWidget(RealityButton.secondary(bx + 58, by, 20, 16, "Ed", () -> {
                draftContactName = c.contactName();
                draftContactPhone = c.phoneNumber();
                rebuildWidgets();
            }));
            addRenderableWidget(RealityButton.danger(bx + 80, by, 18, 16, "X", () -> {
                if (phone != null) {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("contactId", c.id());
                    phone.sendAction("contact_delete", obj);
                }
            }));
            rowY += rowH + 3;
        }
    }

    private void initDiscordApp() {
        this.msgChannelApp = "discord_rp";
        if (msgView == MsgView.THREAD || msgView == MsgView.NEW_GROUP || msgView == MsgView.GROUP_INFO) {
            initMessagesApp();
            return;
        }

        int tabW = (screenW - 14) / 3;
        int tabY = contentY + 4;
        addRenderableWidget(new RealityButton(screenX + 4, tabY, tabW, 18, Component.literal("Channels"),
                discordTab == DiscordTab.CHANNELS ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                () -> { discordTab = DiscordTab.CHANNELS; listScroll = 0; rebuildWidgets(); }));
        addRenderableWidget(new RealityButton(screenX + 7 + tabW, tabY, tabW, 18, Component.literal("DMs"),
                discordTab == DiscordTab.DMS ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                () -> { discordTab = DiscordTab.DMS; listScroll = 0; rebuildWidgets(); }));
        addRenderableWidget(new RealityButton(screenX + 10 + tabW * 2, tabY, tabW, 18, Component.literal("Citizens"),
                discordTab == DiscordTab.CITIZENS ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                () -> { discordTab = DiscordTab.CITIZENS; listScroll = 0; rebuildWidgets(); }));

        int y = tabY + 24;
        if (discordTab == DiscordTab.CITIZENS) {
            List<DirectoryEntry> dir = phone != null ? phone.directory() : List.of();
            int rowH = 28;
            int visible = Math.max(1, (screenY + screenH - navH - y - 4) / (rowH + 3));
            int start = Math.max(0, Math.min(listScroll, Math.max(0, dir.size() - visible)));
            for (int i = start; i < Math.min(dir.size(), start + visible); i++) {
                DirectoryEntry d = dir.get(i);
                addRenderableWidget(RealityButton.primary(screenX + screenW - 50, y + 6, 42, 16, "RP DM",
                        () -> startDmByCharacter(d.characterId(), "discord_rp")));
                y += rowH + 3;
            }
            return;
        }

        if (discordTab == DiscordTab.CHANNELS) {
            addRenderableWidget(RealityButton.primary(screenX + 6, y, screenW - 12, 18, "+ Create RP Channel / Group", () -> {
                msgView = MsgView.NEW_GROUP;
                rebuildWidgets();
            }));
            y += 22;
        }

        String requiredKind = discordTab == DiscordTab.CHANNELS ? "group" : "dm";
        List<ConversationSummary> list = filteredConversations("discord_rp", requiredKind);
        int rowH = 29;
        int visible = Math.max(1, (screenY + screenH - navH - y - 4) / (rowH + 3));
        int start = Math.max(0, Math.min(listScroll, Math.max(0, list.size() - visible)));
        for (int i = start; i < Math.min(list.size(), start + visible); i++) {
            ConversationSummary conv = list.get(i);
            addRenderableWidget(RealityButton.secondary(screenX + screenW - 46, y + 6, 40, 17, "Open", () -> openConversation(conv.id())));
            y += rowH + 3;
        }
    }

    private void initSettingsApp() {
        RealitySettings settings = RealityRPClientMod.settings();
        if (settings == null) return;

        int x = screenX + 8;
        int w = screenW - 16;
        int y = contentY + 26;
        int row = 24;

        String themeLabel = switch (settings.phoneTheme()) {
            case "midnight_navy" -> "Theme: Midnight Navy";
            case "ice_cyan" -> "Theme: Ice Cyan";
            case "cobalt" -> "Theme: Cobalt Indigo";
            default -> "Theme: Ocean Blue";
        };
        addRenderableWidget(RealityButton.primary(x, y, w, 20, themeLabel, () -> {
            String next = switch (settings.phoneTheme()) {
                case "ocean_blue" -> "midnight_navy";
                case "midnight_navy" -> "ice_cyan";
                case "ice_cyan" -> "cobalt";
                default -> "ocean_blue";
            };
            settings.setPhoneTheme(next);
            settings.save(true);
            rebuildWidgets();
        }));
        y += row;

        addRenderableWidget(new RealityButton(x, y, w, 20,
                Component.literal("Ringtone & Alerts: " + (settings.phoneRingtone() ? "ON" : "OFF")),
                settings.phoneRingtone() ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                () -> {
                    settings.setPhoneRingtone(!settings.phoneRingtone());
                    settings.save(true);
                    rebuildWidgets();
                }));
        y += row;

        addRenderableWidget(new RealityButton(x, y, w, 20,
                Component.literal("Do Not Disturb: " + (settings.phoneDoNotDisturb() ? "ON" : "OFF")),
                settings.phoneDoNotDisturb() ? RealityButton.Variant.DANGER : RealityButton.Variant.SECONDARY,
                () -> {
                    settings.setPhoneDoNotDisturb(!settings.phoneDoNotDisturb());
                    settings.save(true);
                    rebuildWidgets();
                }));
        y += row;

        addRenderableWidget(new RealityButton(x, y, w, 20,
                Component.literal("Online Presence: " + (settings.phoneShowOnlineStatus() ? "VISIBLE" : "HIDDEN")),
                settings.phoneShowOnlineStatus() ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                () -> {
                    settings.setPhoneShowOnlineStatus(!settings.phoneShowOnlineStatus());
                    settings.save(true);
                    rebuildWidgets();
                }));
        y += row;

        addRenderableWidget(new RealityButton(x, y, w, 20,
                Component.literal("Call Microphone: " + (settings.micMuted() ? "MUTED" : "ACTIVE")),
                settings.micMuted() ? RealityButton.Variant.DANGER : RealityButton.Variant.SUCCESS,
                () -> {
                    settings.setMicMuted(!settings.micMuted());
                    settings.save(true);
                    rebuildWidgets();
                }));
        y += row + 4;

        addRenderableWidget(RealityButton.secondary(x, y, w, 20, "Open Global Settings (Right Shift)", () ->
                Minecraft.getInstance().setScreen(new GlobalSettingsScreen(this))));
    }

    // ==================== ACTIONS ====================

    private void startDmByNumber(String number, String channelApp) {
        if (phone == null || number == null || number.isBlank()) return;
        this.msgChannelApp = channelApp;
        this.currentApp = "discord_rp".equals(channelApp) ? App.DISCORD_RP : App.MESSAGES;
        JsonObject obj = new JsonObject();
        obj.addProperty("targetPhoneNumber", number.trim());
        obj.addProperty("channelApp", channelApp);
        phone.sendAction("dm_start", obj);
    }

    private void startDmByCharacter(String charId, String channelApp) {
        if (phone == null || charId == null || charId.isBlank()) return;
        this.msgChannelApp = channelApp;
        this.currentApp = "discord_rp".equals(channelApp) ? App.DISCORD_RP : App.MESSAGES;
        JsonObject obj = new JsonObject();
        obj.addProperty("targetCharacterId", charId);
        obj.addProperty("channelApp", channelApp);
        phone.sendAction("dm_start", obj);
    }

    private void openConversation(String convId) {
        this.selectedConversationId = convId;
        this.msgView = MsgView.THREAD;
        this.threadScroll = 0;
        if (phone != null) {
            JsonObject obj = new JsonObject();
            obj.addProperty("conversationId", convId);
            phone.sendAction("messages_fetch", obj);
        }
        rebuildWidgets();
    }

    private void submitCurrentMessage() {
        captureDraftFields();
        if (phone == null || selectedConversationId == null || draftMsgBody.isBlank()) return;
        JsonObject obj = new JsonObject();
        obj.addProperty("conversationId", selectedConversationId);
        obj.addProperty("body", draftMsgBody.trim());
        obj.addProperty("echoToChat", false);
        phone.sendAction("message_send", obj);
        draftMsgBody = "";
        if (activeBox1 != null) activeBox1.setValue("");
    }

    private void captureDraftFields() {
        if (currentApp == App.TELEPHONE && telTab == TelTab.DIALER && activeBox1 != null) {
            dialBuffer = activeBox1.getValue();
        } else if ((currentApp == App.MESSAGES || currentApp == App.DISCORD_RP)) {
            if (msgView == MsgView.LIST && activeBox1 != null) draftDmTarget = activeBox1.getValue();
            else if (msgView == MsgView.THREAD && activeBox1 != null) draftMsgBody = activeBox1.getValue();
            else if (msgView == MsgView.NEW_GROUP) {
                if (activeBox1 != null) draftGroupTitle = activeBox1.getValue();
                if (activeBox2 != null) draftGroupMembers = activeBox2.getValue();
            } else if (msgView == MsgView.GROUP_INFO && activeBox1 != null) {
                draftGroupAddMember = activeBox1.getValue();
            }
        } else if (currentApp == App.CONTACTS) {
            if (activeBox1 != null) draftContactSearch = activeBox1.getValue();
            if (activeBox2 != null) draftContactName = activeBox2.getValue();
            if (activeBox3 != null) draftContactPhone = activeBox3.getValue();
        }
    }

    // ==================== RENDERING ====================

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, this.width, this.height, 0x66020611);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        computeGeometry();
        RealitySettings settings = RealityRPClientMod.settings();
        int accentRgb = settings != null ? settings.phoneAccentRgb() : 0x2563EB;
        int accent = 0xFF000000 | accentRgb;
        float opacity = settings != null ? settings.uiOpacity() : 0.94f;

        float anim = Math.min(1.0f, (System.currentTimeMillis() - openedAtMs) / 170.0f);
        float eased = 1.0f - (float) Math.pow(1.0f - anim, 3.0);
        int slideY = Math.round((1.0f - eased) * 18.0f);
        if (slideY != 0) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(0.0f, slideY);
        }

        // Outer Phone Chassis
        RealityTheme.drawPanel(graphics, phoneX, phoneY, phoneW, phoneH, 0.98f, accent, RealityTheme.CYAN_ACCENT);
        graphics.outline(phoneX - 1, phoneY - 1, phoneW + 2, phoneH + 2, 0x5538BDF8);
        // Speaker notch
        int notchW = 48;
        graphics.fill(phoneX + (phoneW - notchW) / 2, phoneY + 4, phoneX + (phoneW + notchW) / 2, phoneY + 7, 0xFF030712);

        // Inner Screen Surface
        RealityTheme.drawPanel(graphics, screenX, screenY, screenW, screenH, opacity, RealityTheme.BORDER_SUBTLE, 0);

        // Status Bar
        graphics.fillGradient(screenX + 1, screenY + 1, screenX + screenW - 1, screenY + statusH, 0xFF071429, 0xFF0A1D3B);
        graphics.fill(screenX + 1, screenY + statusH, screenX + screenW - 1, screenY + statusH + 1, accent);
        String clock = LocalTime.now().format(CLOCK_FMT);
        graphics.text(this.font, clock, screenX + 6, screenY + 5, 0xFFFFFFFF);

        ActiveCallState call = phone != null ? phone.activeCall() : null;
        if (call != null && (call.isRinging() || call.isActive())) {
            String callPill = call.isActive() ? "ON CALL" : "RINGING";
            graphics.fill(screenX + 42, screenY + 3, screenX + 94, screenY + 15, call.isActive() ? 0xCC065F46 : 0xCC92400E);
            graphics.text(this.font, callPill, screenX + 46, screenY + 5, 0xFFFFFFFF);
        }

        String rightStatus = "";
        if (settings != null && settings.phoneDoNotDisturb()) rightStatus += "DND ";
        if (settings != null && settings.micMuted()) rightStatus += "MUTE ";
        if (rightStatus.isEmpty()) rightStatus = "5G RP";
        int rsw = this.font.width(rightStatus);
        graphics.text(this.font, rightStatus, screenX + screenW - 6 - rsw, screenY + 5, RealityTheme.ICE_BLUE);

        // Bottom nav divider
        int navY = screenY + screenH - navH;
        graphics.fill(screenX + 1, navY, screenX + screenW - 1, navY + 1, RealityTheme.BORDER_SUBTLE);
        graphics.fill(screenX + 1, navY + 1, screenX + screenW - 1, screenY + screenH - 1, 0xCC060E1D);

        // Current App Content
        switch (currentApp) {
            case HOME -> renderHomeApp(graphics, accent);
            case TELEPHONE -> renderTelephoneApp(graphics);
            case MESSAGES -> renderMessagesApp(graphics);
            case CONTACTS -> renderContactsApp(graphics);
            case DISCORD_RP -> renderDiscordApp(graphics);
            case SETTINGS -> renderSettingsApp(graphics);
        }

        // Status banner toast inside phone
        if (phone != null && phone.statusBanner() != null && !phone.statusBanner().isBlank()) {
            int by = screenY + statusH + 2;
            int bg = phone.statusIsError() ? 0xEE7F1D1D : 0xEE064E3B;
            int br = phone.statusIsError() ? RealityTheme.RED : RealityTheme.GREEN;
            graphics.fill(screenX + 6, by, screenX + screenW - 6, by + 16, bg);
            graphics.outline(screenX + 6, by, screenW - 12, 16, br);
            graphics.centeredText(this.font, truncate(phone.statusBanner(), 34), screenX + screenW / 2, by + 4, 0xFFFFFFFF);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);

        // Overlay vector icons & badges onto Home App tiles AFTER buttons render
        if (currentApp == App.HOME) {
            renderHomeAppOverlay(graphics);
        }

        if (slideY != 0) {
            graphics.pose().popMatrix();
        }
    }

    private void renderHomeApp(GuiGraphicsExtractor g, int accent) {
        String name = phone != null && !phone.ownFullName().isBlank() ? phone.ownFullName() : "Citizen";
        String num = phone != null && !phone.ownPhoneNumber().isBlank() ? phone.ownPhoneNumber() : "Assigning...";
        int cardY = contentY + 6;
        RealityTheme.drawPanel(g, screenX + 8, cardY, screenW - 16, 34, 0.92f, accent, RealityTheme.CYAN_ACCENT);
        g.text(this.font, truncate(name, 22), screenX + 16, cardY + 7, 0xFFFFFFFF);
        g.text(this.font, "Number: " + num, screenX + 16, cardY + 19, RealityTheme.ICE_BLUE);
    }

    private void renderHomeAppOverlay(GuiGraphicsExtractor g) {
        int gx = screenX + 10;
        int gy = contentY + 46;
        int colGap = 8;
        int rowGap = 8;
        int tileW = (screenW - 20 - colGap) / 2;
        int tileH = Math.min(46, Math.max(34, (contentH - 60) / 3 - rowGap));

        int unread = phone != null ? phone.totalUnreadMessages() : 0;
        int missed = phone != null ? phone.missedCallsCount() : 0;

        // Tile 0: Telephone
        int cx0 = gx + tileW / 2;
        int cy0 = gy + tileH / 2 - 5;
        RealityTheme.drawPhoneIcon(g, cx0, cy0, RealityTheme.GREEN);
        g.centeredText(this.font, "Telephone", cx0, gy + tileH - 13, RealityTheme.TEXT_PRIMARY);
        if (missed > 0) drawTileCountBadge(g, gx + tileW - 16, gy + 3, missed, RealityTheme.RED);

        // Tile 1: Messages
        int cx1 = gx + tileW + colGap + tileW / 2;
        RealityTheme.drawChatIcon(g, cx1, cy0, RealityTheme.CYAN_ACCENT);
        g.centeredText(this.font, "Messages", cx1, gy + tileH - 13, RealityTheme.TEXT_PRIMARY);
        if (unread > 0) drawTileCountBadge(g, gx + tileW * 2 + colGap - 16, gy + 3, unread, RealityTheme.BLUE_PRIMARY);

        // Tile 2: Contacts
        int cy1 = gy + tileH + rowGap + tileH / 2 - 5;
        RealityTheme.drawContactsIcon(g, cx0, cy1, RealityTheme.ICE_BLUE);
        g.centeredText(this.font, "Contacts", cx0, gy + tileH * 2 + rowGap - 13, RealityTheme.TEXT_PRIMARY);

        // Tile 3: Discord RP
        RealityTheme.drawDiscordRpIcon(g, cx1, cy1, RealityTheme.PURPLE);
        g.centeredText(this.font, "Discord RP", cx1, gy + tileH * 2 + rowGap - 13, RealityTheme.TEXT_PRIMARY);

        // Tile 4: Settings
        int cy2 = gy + (tileH + rowGap) * 2 + tileH / 2 - 5;
        RealityTheme.drawGearIcon(g, cx0, cy2, RealityTheme.TEXT_SECONDARY);
        g.centeredText(this.font, "Settings", cx0, gy + tileH * 3 + rowGap * 2 - 13, RealityTheme.TEXT_PRIMARY);

        // Tile 5: Sync Phone
        RealityTheme.drawPinIcon(g, cx1, cy2, RealityTheme.AMBER);
        g.centeredText(this.font, "Sync Data", cx1, gy + tileH * 3 + rowGap * 2 - 13, RealityTheme.TEXT_PRIMARY);
    }

    private void drawTileCountBadge(GuiGraphicsExtractor g, int x, int y, int count, int bgCol) {
        String s = count > 9 ? "9+" : String.valueOf(count);
        int w = this.font.width(s) + 6;
        g.fill(x - w + 12, y, x + 12, y + 11, bgCol);
        g.text(this.font, s, x - w + 15, y + 2, 0xFFFFFFFF);
    }

    private void renderTelephoneApp(GuiGraphicsExtractor g) {
        int bodyY = contentY + 28;
        if (telTab == TelTab.DIALER) {
            String myNum = phone != null && !phone.ownPhoneNumber().isBlank() ? phone.ownPhoneNumber() : "Unassigned";
            g.text(this.font, "My Number: " + myNum, screenX + 10, bodyY + 4, RealityTheme.ICE_BLUE);
            return;
        }
        if (telTab == TelTab.CALL) {
            ActiveCallState call = phone != null ? phone.activeCall() : null;
            if (call == null || "ENDED".equals(call.state())) {
                g.centeredText(this.font, "No Active Voice Call", screenX + screenW / 2, bodyY + 55, RealityTheme.TEXT_SECONDARY);
                if (call != null && call.reason() != null && !call.reason().isBlank()) {
                    g.centeredText(this.font, call.reason(), screenX + screenW / 2, bodyY + 70, RealityTheme.AMBER);
                }
                return;
            }
            String display = phone.resolveDisplayName(call.peerNumber(), call.peerName());
            RealityTheme.drawPanel(g, screenX + 8, bodyY + 6, screenW - 16, 112, 0.9f, RealityTheme.BORDER_BLUE, RealityTheme.CYAN_ACCENT);
            g.centeredText(this.font, truncate(display, 24), screenX + screenW / 2, bodyY + 18, 0xFFFFFFFF);
            g.centeredText(this.font, call.peerNumber(), screenX + screenW / 2, bodyY + 32, RealityTheme.ICE_BLUE);

            String stateTxt;
            int stateCol;
            if (call.isRinging()) {
                stateTxt = "incoming".equals(call.direction()) ? "INCOMING VOICE CALL" : "DIALING / RINGING...";
                stateCol = RealityTheme.AMBER;
            } else {
                long sec = Math.max(0L, (System.currentTimeMillis() - call.answeredAtMs()) / 1000L);
                stateTxt = String.format("CONNECTED  %02d:%02d", sec / 60, sec % 60);
                stateCol = RealityTheme.GREEN;
            }
            g.centeredText(this.font, stateTxt, screenX + screenW / 2, bodyY + 52, stateCol);

            // Live Mic Audio Meter
            float lvl = phone.voiceEngine().micLevel();
            boolean muted = RealityRPClientMod.settings() != null && RealityRPClientMod.settings().micMuted();
            int meterW = screenW - 44;
            int meterX = screenX + 22;
            int meterY = bodyY + 76;
            g.fill(meterX, meterY, meterX + meterW, meterY + 6, 0xFF0A1426);
            g.outline(meterX, meterY, meterW, 6, RealityTheme.BORDER_SUBTLE);
            if (!muted && call.isActive()) {
                int fillW = Math.round(meterW * Math.min(1.0f, lvl));
                g.fill(meterX + 1, meterY + 1, meterX + fillW, meterY + 5, RealityTheme.GREEN);
            }
            String audioTxt = muted ? "Microphone Muted" : phone.voiceEngine().audioStatus();
            g.centeredText(this.font, truncate(audioTxt, 28), screenX + screenW / 2, bodyY + 90, RealityTheme.TEXT_MUTED);
            return;
        }

        // Recents
        List<CallHistoryEntry> calls = phone != null ? phone.calls() : List.of();
        if (calls.isEmpty()) {
            g.centeredText(this.font, "No call history yet.", screenX + screenW / 2, bodyY + 50, RealityTheme.TEXT_MUTED);
            return;
        }
        int rowH = 30;
        int listH = screenY + screenH - navH - bodyY - 4;
        int visible = Math.max(1, listH / (rowH + 3));
        int start = Math.max(0, Math.min(listScroll, Math.max(0, calls.size() - visible)));
        int y = bodyY + 2;
        for (int i = start; i < Math.min(calls.size(), start + visible); i++) {
            CallHistoryEntry c = calls.get(i);
            RealityTheme.drawPanel(g, screenX + 6, y, screenW - 12, rowH, 0.88f, RealityTheme.BORDER_SUBTLE, 0);
            String who = phone.resolveDisplayName(c.otherNumber(), c.otherName());
            String prefix = "incoming".equals(c.direction()) ? "[IN] " : "[OUT] ";
            int titleCol = "missed".equalsIgnoreCase(c.status()) ? RealityTheme.RED : RealityTheme.TEXT_PRIMARY;
            g.text(this.font, truncate(prefix + who, 20), screenX + 11, y + 5, titleCol);
            String sub = c.status().toUpperCase(Locale.ROOT) + (c.durationSeconds() > 0 ? " (" + c.durationSeconds() + "s)" : "");
            g.text(this.font, truncate(sub + " • " + shortTimestamp(c.startedAt()), 24), screenX + 11, y + 17, RealityTheme.TEXT_MUTED);
            y += rowH + 3;
        }
    }

    private void renderMessagesApp(GuiGraphicsExtractor g) {
        if (msgView == MsgView.LIST) {
            List<ConversationSummary> list = filteredConversations(msgChannelApp, null);
            renderConversationRows(g, contentY + 28, list);
        } else if (msgView == MsgView.NEW_GROUP) {
            g.text(this.font, "New Group Conversation", screenX + 8, contentY + 6, RealityTheme.CYAN_ACCENT);
            g.text(this.font, "Participants (numbers):", screenX + 8, contentY + 43, RealityTheme.TEXT_SECONDARY);
        } else if (msgView == MsgView.THREAD) {
            ConversationSummary active = findConversation(selectedConversationId);
            String title = active != null ? phone.conversationTitle(active) : "Conversation";
            g.fill(screenX + 4, contentY + 2, screenX + screenW - 4, contentY + 20, 0xAA0C1D3A);
            g.text(this.font, truncate(title, 22), screenX + 8, contentY + 7, 0xFFFFFFFF);

            int msgTop = contentY + 24;
            int msgBot = screenY + screenH - navH - 28;
            List<PhoneMessage> msgs = phone != null && selectedConversationId != null
                    ? phone.messagesFor(selectedConversationId) : List.of();
            if (msgs.isEmpty()) {
                g.centeredText(this.font, "No messages yet. Say hello!", screenX + screenW / 2, (msgTop + msgBot) / 2, RealityTheme.TEXT_MUTED);
            } else {
                renderMessageBubbles(g, msgs, msgTop, msgBot);
            }
        } else if (msgView == MsgView.GROUP_INFO) {
            ConversationSummary active = findConversation(selectedConversationId);
            String title = active != null ? active.title() : "Group";
            g.text(this.font, truncate(title, 24), screenX + 8, contentY + 6, 0xFFFFFFFF);
            g.text(this.font, "Add member by number:", screenX + 8, contentY + 17, RealityTheme.ICE_BLUE);

            List<MemberEntry> members = active != null ? active.members() : List.of();
            int y = contentY + 54;
            int rowH = 22;
            int visible = Math.max(1, (screenY + screenH - navH - 30 - y) / (rowH + 2));
            int start = Math.max(0, Math.min(listScroll, Math.max(0, members.size() - visible)));
            for (int i = start; i < Math.min(members.size(), start + visible); i++) {
                MemberEntry m = members.get(i);
                RealityTheme.drawPanel(g, screenX + 8, y, screenW - 16, rowH, 0.85f, RealityTheme.BORDER_SUBTLE, 0);
                g.fill(screenX + 13, y + 8, screenX + 18, y + 13, m.online() ? RealityTheme.GREEN : RealityTheme.TEXT_MUTED);
                String name = phone != null ? phone.resolveDisplayName(m.phoneNumber(), m.fullName()) : m.fullName();
                g.text(this.font, truncate(name + " [" + m.role() + "]", 22), screenX + 22, y + 7, RealityTheme.TEXT_PRIMARY);
                y += rowH + 2;
            }
        }
    }

    private void renderConversationRows(GuiGraphicsExtractor g, int startY, List<ConversationSummary> list) {
        if (list.isEmpty()) {
            g.centeredText(this.font, "No conversations yet.", screenX + screenW / 2, startY + 42, RealityTheme.TEXT_MUTED);
            return;
        }
        int rowH = 30;
        int visible = Math.max(1, (screenY + screenH - navH - startY - 4) / (rowH + 3));
        int start = Math.max(0, Math.min(listScroll, Math.max(0, list.size() - visible)));
        int y = startY;
        for (int i = start; i < Math.min(list.size(), start + visible); i++) {
            ConversationSummary conv = list.get(i);
            RealityTheme.drawPanel(g, screenX + 6, y, screenW - 12, rowH, 0.88f,
                    conv.unreadCount() > 0 ? RealityTheme.BORDER_BLUE : RealityTheme.BORDER_SUBTLE, 0);
            String title = phone != null ? phone.conversationTitle(conv) : "Chat";
            String prefix = "group".equals(conv.kind()) ? "# " : "";
            g.text(this.font, truncate(prefix + title, 21), screenX + 11, y + 5, 0xFFFFFFFF);
            String preview = conv.lastMessage() != null ? conv.lastMessage().body() : "Tap Open to view";
            g.text(this.font, truncate(preview, 24), screenX + 11, y + 17, RealityTheme.TEXT_MUTED);
            if (conv.unreadCount() > 0) {
                drawTileCountBadge(g, screenX + screenW - 62, y + 9, conv.unreadCount(), RealityTheme.CYAN_ACCENT);
            }
            y += rowH + 3;
        }
    }

    private void renderMessageBubbles(GuiGraphicsExtractor g, List<PhoneMessage> msgs, int top, int bot) {
        String myCharId = phone != null ? phone.ownCharacterId() : "";
        int maxTextW = Math.max(80, screenW - 54);

        List<BubbleBlock> blocks = new ArrayList<>();
        for (PhoneMessage m : msgs) {
            boolean mine = myCharId.equals(m.senderCharacterId());
            String sender = mine ? "You" : phone.resolveDisplayName(m.senderPhoneNumber(), m.senderName());
            List<FormattedCharSequence> lines = this.font.split(Component.literal(m.body()), maxTextW);
            int h = 16 + lines.size() * (this.font.lineHeight + 2);
            blocks.add(new BubbleBlock(mine, sender, shortTimestamp(m.createdAt()), lines, h));
        }

        // Scroll from bottom upward
        int totalVisible = blocks.size();
        int skipBottom = Math.max(0, Math.min(threadScroll, Math.max(0, totalVisible - 1)));
        int y = bot;
        for (int i = totalVisible - 1 - skipBottom; i >= 0; i--) {
            BubbleBlock b = blocks.get(i);
            int by = y - b.height();
            if (by < top) break;

            int bw = screenW - 30;
            int bx = b.mine() ? (screenX + screenW - bw - 8) : (screenX + 8);
            int bg = b.mine() ? 0xDD17386E : 0xDD0F1F3A;
            int br = b.mine() ? RealityTheme.CYAN_ACCENT : RealityTheme.BORDER_SUBTLE;
            g.fill(bx, by, bx + bw, by + b.height() - 3, bg);
            g.outline(bx, by, bw, b.height() - 3, br);

            g.text(this.font, truncate(b.sender(), 18), bx + 5, by + 3, b.mine() ? RealityTheme.ICE_BLUE : RealityTheme.CYAN_ACCENT);
            int tw = this.font.width(b.time());
            g.text(this.font, b.time(), bx + bw - tw - 5, by + 3, RealityTheme.TEXT_MUTED);

            int ly = by + 13;
            for (FormattedCharSequence line : b.lines()) {
                g.text(this.font, line, bx + 5, ly, RealityTheme.TEXT_PRIMARY);
                ly += this.font.lineHeight + 2;
            }
            y = by - 3;
        }
    }

    private record BubbleBlock(boolean mine, String sender, String time, List<FormattedCharSequence> lines, int height) {}

    private void renderContactsApp(GuiGraphicsExtractor g) {
        List<ContactEntry> filtered = filteredContacts();
        int rowY = contentY + 50;
        if (filtered.isEmpty()) {
            g.centeredText(this.font, "No saved contacts.", screenX + screenW / 2, rowY + 38, RealityTheme.TEXT_MUTED);
            return;
        }
        int rowH = 29;
        int visible = Math.max(1, (screenY + screenH - navH - rowY - 4) / (rowH + 3));
        int start = Math.max(0, Math.min(listScroll, Math.max(0, filtered.size() - visible)));
        int y = rowY;
        for (int i = start; i < Math.min(filtered.size(), start + visible); i++) {
            ContactEntry c = filtered.get(i);
            RealityTheme.drawPanel(g, screenX + 6, y, screenW - 12, rowH, 0.88f, RealityTheme.BORDER_SUBTLE, 0);
            g.text(this.font, truncate(c.contactName(), 15), screenX + 10, y + 5, 0xFFFFFFFF);
            g.text(this.font, truncate(c.phoneNumber(), 15), screenX + 10, y + 17, RealityTheme.ICE_BLUE);
            y += rowH + 3;
        }
    }

    private void renderDiscordApp(GuiGraphicsExtractor g) {
        if (msgView == MsgView.THREAD || msgView == MsgView.NEW_GROUP || msgView == MsgView.GROUP_INFO) {
            renderMessagesApp(g);
            return;
        }
        int y = contentY + 28;
        if (discordTab == DiscordTab.CITIZENS) {
            List<DirectoryEntry> dir = phone != null ? phone.directory() : List.of();
            if (dir.isEmpty()) {
                g.centeredText(this.font, "No citizens loaded yet.", screenX + screenW / 2, y + 40, RealityTheme.TEXT_MUTED);
                return;
            }
            int rowH = 28;
            int visible = Math.max(1, (screenY + screenH - navH - y - 4) / (rowH + 3));
            int start = Math.max(0, Math.min(listScroll, Math.max(0, dir.size() - visible)));
            for (int i = start; i < Math.min(dir.size(), start + visible); i++) {
                DirectoryEntry d = dir.get(i);
                RealityTheme.drawPanel(g, screenX + 6, y, screenW - 12, rowH, 0.88f, RealityTheme.BORDER_SUBTLE, 0);
                g.fill(screenX + 11, y + 8, screenX + 15, y + 12, d.online() ? RealityTheme.GREEN : RealityTheme.TEXT_MUTED);
                g.text(this.font, truncate(d.fullName(), 19), screenX + 19, y + 5, 0xFFFFFFFF);
                g.text(this.font, (d.online() ? "Online" : "Offline") + " • " + d.phoneNumber(), screenX + 19, y + 16, RealityTheme.TEXT_MUTED);
                y += rowH + 3;
            }
            return;
        }

        if (discordTab == DiscordTab.CHANNELS) {
            y += 22;
        }
        String requiredKind = discordTab == DiscordTab.CHANNELS ? "group" : "dm";
        renderConversationRows(g, y, filteredConversations("discord_rp", requiredKind));
    }

    private void renderSettingsApp(GuiGraphicsExtractor g) {
        g.text(this.font, "Smartphone Settings", screenX + 10, contentY + 8, RealityTheme.CYAN_ACCENT);
        g.text(this.font, "Device preferences sync persistently", screenX + 10, contentY + 180, RealityTheme.TEXT_MUTED);
    }

    // ==================== INPUT & HELPERS ====================

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)
                && (currentApp == App.MESSAGES || currentApp == App.DISCORD_RP)
                && msgView == MsgView.THREAD) {
            submitCurrentMessage();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (currentApp != App.HOME) {
                handleBackAction();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0.0) {
            if ((currentApp == App.MESSAGES || currentApp == App.DISCORD_RP) && msgView == MsgView.THREAD) {
                threadScroll = Math.max(0, threadScroll + (scrollY > 0 ? 1 : -1));
            } else {
                listScroll = Math.max(0, listScroll + (scrollY > 0 ? -1 : 1));
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private List<ConversationSummary> filteredConversations(String app, String kind) {
        if (phone == null) return List.of();
        List<ConversationSummary> out = new ArrayList<>();
        for (ConversationSummary c : phone.conversations()) {
            if (app != null && !app.equals(c.channelApp())) continue;
            if (kind != null && !kind.equals(c.kind())) continue;
            out.add(c);
        }
        return out;
    }

    private ConversationSummary findConversation(String id) {
        if (phone == null || id == null) return null;
        for (ConversationSummary c : phone.conversations()) {
            if (id.equals(c.id())) return c;
        }
        return null;
    }

    private List<ContactEntry> filteredContacts() {
        if (phone == null) return List.of();
        String q = draftContactSearch.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return phone.contacts();
        List<ContactEntry> out = new ArrayList<>();
        for (ContactEntry c : phone.contacts()) {
            if (c.contactName().toLowerCase(Locale.ROOT).contains(q) || c.phoneNumber().toLowerCase(Locale.ROOT).contains(q)) {
                out.add(c);
            }
        }
        return out;
    }

    private static String shortTimestamp(String iso) {
        if (iso == null || iso.length() < 16) return "";
        int t = iso.indexOf('T');
        if (t >= 0 && iso.length() >= t + 6) {
            return iso.substring(t + 1, t + 6);
        }
        return iso.length() > 16 ? iso.substring(11, 16) : iso;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, Math.max(1, max - 2)) + "..";
    }
}
