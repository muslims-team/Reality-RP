package gg.realityrp.mod.character.ui;

import gg.realityrp.mod.character.CharacterClientManager;
import gg.realityrp.mod.character.CharacterModels;
import gg.realityrp.mod.character.CharacterModels.CharacterCreationDraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class CharacterCreationIdentityScreen extends CharacterScreenBase {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[A-Za-zÀ-ÖØ-öø-ÿ][A-Za-zÀ-ÖØ-öø-ÿ'-]{1,23}$");
    private static final int NAT_ROW_H = 18;
    private static final int NAT_VISIBLE_ROWS = 7;

    private final CharacterCreationDraft draft;

    private EditBox firstNameBox;
    private EditBox lastNameBox;
    private EditBox ageBox;
    private EditBox natSearchBox;

    private Button maleBtn;
    private Button femaleBtn;
    private Button natTriggerBtn;
    private Button monthPrevBtn;
    private Button monthNextBtn;
    private Button dayPrevBtn;
    private Button dayNextBtn;

    private boolean nationalityOpen = false;
    private int natScrollOffset = 0;
    private List<String> filteredNationalities = CharacterModels.NATIONALITIES;
    private String errorMessage;

    private int cardX;
    private int cardY;
    private int cardW;
    private int cardH;
    private int natDropX;
    private int natDropY;
    private int natDropW;
    private int natDropH;

    public CharacterCreationIdentityScreen(CharacterClientManager manager, CharacterCreationDraft draft) {
        super(manager, Component.literal("RealityRP — Character Identity"));
        this.draft = draft;
    }

    @Override
    protected void init() {
        clearWidgets();
        computeLayout();

        int colGap = 14;
        int innerW = cardW - 36;
        int halfW = (innerW - colGap) / 2;
        int leftX = cardX + 18;
        int rightX = leftX + halfW + colGap;

        int row1Y = cardY + 46;
        this.firstNameBox = new EditBox(this.font, leftX, row1Y, halfW, 20, Component.literal("First Name"));
        this.firstNameBox.setMaxLength(24);
        this.firstNameBox.setHint(Component.literal("e.g. Marcus"));
        this.firstNameBox.setValue(draft.firstName);
        this.firstNameBox.setResponder(v -> {
            draft.firstName = v;
            errorMessage = null;
        });
        addRenderableWidget(firstNameBox);

        this.lastNameBox = new EditBox(this.font, rightX, row1Y, halfW, 20, Component.literal("Last Name"));
        this.lastNameBox.setMaxLength(24);
        this.lastNameBox.setHint(Component.literal("e.g. Vance"));
        this.lastNameBox.setValue(draft.lastName);
        this.lastNameBox.setResponder(v -> {
            draft.lastName = v;
            errorMessage = null;
        });
        addRenderableWidget(lastNameBox);

        // Row 2: Age (left) & Gender selectable options (right)
        int row2Y = row1Y + 40;
        int stepW = 22;
        int ageBoxW = Math.max(44, halfW - stepW * 2 - 8);
        addRenderableWidget(Button.builder(Component.literal("-"), b -> adjustAge(-1))
                .bounds(leftX, row2Y, stepW, 20).build());
        this.ageBox = new EditBox(this.font, leftX + stepW + 4, row2Y, ageBoxW, 20, Component.literal("Age"));
        this.ageBox.setMaxLength(2);
        this.ageBox.setValue(draft.ageText);
        this.ageBox.setResponder(v -> {
            String digits = v.replaceAll("[^0-9]", "");
            if (!digits.equals(v)) {
                ageBox.setValue(digits);
                return;
            }
            draft.ageText = digits;
            errorMessage = null;
        });
        addRenderableWidget(ageBox);
        addRenderableWidget(Button.builder(Component.literal("+"), b -> adjustAge(1))
                .bounds(leftX + stepW + 4 + ageBoxW + 4, row2Y, stepW, 20).build());

        int gGap = 6;
        int gW = (halfW - gGap) / 2;
        this.maleBtn = Button.builder(Component.literal(genderLabel("male", "Male")), b -> selectGender("male"))
                .bounds(rightX, row2Y, gW, 20).build();
        this.femaleBtn = Button.builder(Component.literal(genderLabel("female", "Female")), b -> selectGender("female"))
                .bounds(rightX + gW + gGap, row2Y, gW, 20).build();
        addRenderableWidget(maleBtn);
        addRenderableWidget(femaleBtn);

        // Row 3: Nationality searchable selector (left) & Date of Birth Month/Day (right)
        int row3Y = row2Y + 40;
        this.natTriggerBtn = Button.builder(
                Component.literal(draft.nationality + "  v"),
                b -> toggleNationalityDropdown()
        ).bounds(leftX, row3Y, halfW, 20).build();
        addRenderableWidget(natTriggerBtn);

        // Month & Day selectors (no birth year!)
        int monthPartW = (halfW * 62) / 100;
        int dayPartW = halfW - monthPartW - 6;
        int mBtnW = 18;
        this.monthPrevBtn = Button.builder(Component.literal("<"), b -> adjustMonth(-1))
                .bounds(rightX, row3Y, mBtnW, 20).build();
        this.monthNextBtn = Button.builder(Component.literal(">"), b -> adjustMonth(1))
                .bounds(rightX + monthPartW - mBtnW, row3Y, mBtnW, 20).build();
        addRenderableWidget(monthPrevBtn);
        addRenderableWidget(monthNextBtn);

        int dayStartX = rightX + monthPartW + 6;
        this.dayPrevBtn = Button.builder(Component.literal("<"), b -> adjustDay(-1))
                .bounds(dayStartX, row3Y, mBtnW, 20).build();
        this.dayNextBtn = Button.builder(Component.literal(">"), b -> adjustDay(1))
                .bounds(dayStartX + dayPartW - mBtnW, row3Y, mBtnW, 20).build();
        addRenderableWidget(dayPrevBtn);
        addRenderableWidget(dayNextBtn);

        // Searchable Nationality Overlay Box
        this.natDropX = leftX;
        this.natDropY = row3Y + 23;
        this.natDropW = halfW;
        this.natDropH = 24 + NAT_VISIBLE_ROWS * NAT_ROW_H + 6;

        this.natSearchBox = new EditBox(this.font, natDropX + 6, natDropY + 4, natDropW - 12, 18, Component.literal("Search Nationality"));
        this.natSearchBox.setMaxLength(32);
        this.natSearchBox.setHint(Component.literal("Search country..."));
        this.natSearchBox.visible = nationalityOpen;
        this.natSearchBox.setResponder(this::filterNationalities);
        addRenderableWidget(natSearchBox);

        // Footer buttons
        int footerY = cardY + cardH - 32;
        int navW = Math.min(156, (innerW - 12) / 2);
        addRenderableWidget(Button.builder(Component.literal("<- Back"), b ->
                Minecraft.getInstance().setScreen(new CharacterSelectionScreen(manager)))
                .bounds(leftX, footerY, navW, 22).build());
        addRenderableWidget(Button.builder(Component.literal("Appearance ->"), b -> handleContinue())
                .bounds(cardX + cardW - 18 - navW, footerY, navW, 22).build());

        setInitialFocus(firstNameBox);
    }

    private void computeLayout() {
        this.cardW = Math.min(460, this.width - 28);
        this.cardH = Math.min(254, this.height - 76);
        this.cardX = (this.width - cardW) / 2;
        this.cardY = Math.max(54, (this.height - cardH) / 2 + 12);
    }

    private String genderLabel(String value, String label) {
        return value.equalsIgnoreCase(draft.gender) ? "[" + label + "]" : label;
    }

    private void selectGender(String gender) {
        draft.gender = gender;
        if (maleBtn != null) maleBtn.setMessage(Component.literal(genderLabel("male", "Male")));
        if (femaleBtn != null) femaleBtn.setMessage(Component.literal(genderLabel("female", "Female")));
    }

    private void adjustAge(int delta) {
        int cur = draft.parsedAge();
        if (cur < 18) cur = 24;
        int next = Math.max(18, Math.min(99, cur + delta));
        draft.ageText = String.valueOf(next);
        if (ageBox != null) ageBox.setValue(draft.ageText);
        errorMessage = null;
    }

    private void adjustMonth(int delta) {
        int next = ((draft.birthMonth - 1 + delta + 12) % 12) + 1;
        draft.birthMonth = next;
        int maxDay = CharacterModels.maxDaysInMonth(next);
        if (draft.birthDay > maxDay) {
            draft.birthDay = maxDay;
        }
        errorMessage = null;
    }

    private void adjustDay(int delta) {
        int maxDay = CharacterModels.maxDaysInMonth(draft.birthMonth);
        draft.birthDay = ((draft.birthDay - 1 + delta + maxDay) % maxDay) + 1;
        errorMessage = null;
    }

    private void toggleNationalityDropdown() {
        nationalityOpen = !nationalityOpen;
        if (natSearchBox != null) {
            natSearchBox.visible = nationalityOpen;
            if (nationalityOpen) {
                natSearchBox.setValue("");
                filterNationalities("");
                setFocused(natSearchBox);
            }
        }
    }

    private void filterNationalities(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            filteredNationalities = CharacterModels.NATIONALITIES;
        } else {
            filteredNationalities = CharacterModels.NATIONALITIES.stream()
                    .filter(n -> n.toLowerCase(Locale.ROOT).contains(q))
                    .toList();
        }
        natScrollOffset = 0;
    }

    private void handleContinue() {
        String first = draft.firstName.trim().replaceAll("\\s+", " ");
        String last = draft.lastName.trim().replaceAll("\\s+", " ");
        if (first.length() < 2 || first.length() > 24 || !NAME_PATTERN.matcher(first).matches()) {
            errorMessage = "First name must be 2-24 letters (hyphens/apostrophes only).";
            return;
        }
        if (last.length() < 2 || last.length() > 24 || !NAME_PATTERN.matcher(last).matches()) {
            errorMessage = "Last name must be 2-24 letters (hyphens/apostrophes only).";
            return;
        }
        int age = draft.parsedAge();
        if (age < 18 || age > 99) {
            errorMessage = "Age must be between 18 and 99.";
            return;
        }
        if (!"male".equals(draft.gender) && !"female".equals(draft.gender)) {
            errorMessage = "Please select a gender.";
            return;
        }
        if (!CharacterModels.NATIONALITIES.contains(draft.nationality)) {
            errorMessage = "Please choose a valid nationality.";
            return;
        }
        int maxDay = CharacterModels.maxDaysInMonth(draft.birthMonth);
        if (draft.birthMonth < 1 || draft.birthMonth > 12 || draft.birthDay < 1 || draft.birthDay > maxDay) {
            errorMessage = "Invalid date of birth.";
            return;
        }

        draft.firstName = Character.toUpperCase(first.charAt(0)) + first.substring(1);
        draft.lastName = Character.toUpperCase(last.charAt(0)) + last.substring(1);
        Minecraft.getInstance().setScreen(new CharacterAppearanceScreen(manager, draft));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        renderTopLogoHeader(graphics, this.width / 2, 8, 170, 26, null);
        renderStepBar(graphics, this.width / 2, Math.max(30, cardY - 24), 1);

        drawGlassCard(graphics, cardX, cardY, cardW, cardH, 0xE60B111E, 0xFF28374E, 0xFF38BDF8);
        graphics.text(this.font, "Step 1 — Character Identity", cardX + 18, cardY + 12, 0xFFFFFFFF);
        graphics.text(this.font, "All identity details are verified server-side.", cardX + 18, cardY + 23, 0xFF94A3B8);

        int colGap = 14;
        int innerW = cardW - 36;
        int halfW = (innerW - colGap) / 2;
        int leftX = cardX + 18;
        int rightX = leftX + halfW + colGap;

        int row1Y = cardY + 46;
        graphics.text(this.font, "First Name *", leftX, row1Y - 11, 0xFFCBD5E1);
        graphics.text(this.font, "Last Name *", rightX, row1Y - 11, 0xFFCBD5E1);

        int row2Y = row1Y + 40;
        graphics.text(this.font, "Age (18-99) *", leftX, row2Y - 11, 0xFFCBD5E1);
        graphics.text(this.font, "Gender *", rightX, row2Y - 11, 0xFFCBD5E1);

        int row3Y = row2Y + 40;
        graphics.text(this.font, "Nationality *", leftX, row3Y - 11, 0xFFCBD5E1);
        graphics.text(this.font, "Date of Birth (Month / Day) *", rightX, row3Y - 11, 0xFFCBD5E1);

        // Draw Month & Day readout boxes between < and > buttons
        int monthPartW = (halfW * 62) / 100;
        int dayPartW = halfW - monthPartW - 6;
        int mBoxX = rightX + 19;
        int mBoxW = monthPartW - 38;
        graphics.fill(mBoxX, row3Y, mBoxX + mBoxW, row3Y + 20, 0xCC0F172A);
        graphics.outline(mBoxX, row3Y, mBoxW, 20, 0xFF334155);
        String monthName = CharacterModels.MONTHS.get(draft.birthMonth - 1);
        graphics.centeredText(this.font, this.font.plainSubstrByWidth(monthName, mBoxW - 6), mBoxX + mBoxW / 2, row3Y + 6, 0xFFF8FAFC);

        int dBoxX = rightX + monthPartW + 6 + 19;
        int dBoxW = dayPartW - 38;
        graphics.fill(dBoxX, row3Y, dBoxX + dBoxW, row3Y + 20, 0xCC0F172A);
        graphics.outline(dBoxX, row3Y, dBoxW, 20, 0xFF334155);
        graphics.centeredText(this.font, String.valueOf(draft.birthDay), dBoxX + dBoxW / 2, row3Y + 6, 0xFFF8FAFC);

        if (errorMessage != null) {
            graphics.centeredText(this.font, this.font.plainSubstrByWidth(errorMessage, innerW),
                    cardX + cardW / 2, cardY + cardH - 50, 0xFFFCA5A5);
        } else {
            graphics.centeredText(this.font,
                    "DOB: " + CharacterModels.formatDob(draft.birthMonth, draft.birthDay) + "  |  Age: " + draft.ageText,
                    cardX + cardW / 2, cardY + cardH - 50, 0xFF64748B);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);

        // Draw Searchable Nationality Dropdown Overlay ON TOP of everything else
        if (nationalityOpen) {
            graphics.fill(natDropX, natDropY, natDropX + natDropW, natDropY + natDropH, 0xF8090E1A);
            graphics.outline(natDropX, natDropY, natDropW, natDropH, 0xFF38BDF8);
            natSearchBox.extractRenderState(graphics, mouseX, mouseY, delta);

            int listY = natDropY + 25;
            int maxRows = Math.min(NAT_VISIBLE_ROWS, filteredNationalities.size());
            if (maxRows == 0) {
                graphics.centeredText(this.font, "No matching nationality", natDropX + natDropW / 2, listY + 12, 0xFF64748B);
            } else {
                for (int i = 0; i < maxRows; i++) {
                    int idx = natScrollOffset + i;
                    if (idx >= filteredNationalities.size()) break;
                    String item = filteredNationalities.get(idx);
                    int ry = listY + i * NAT_ROW_H;
                    boolean hovered = mouseX >= natDropX + 4 && mouseX <= natDropX + natDropW - 4
                            && mouseY >= ry && mouseY < ry + NAT_ROW_H;
                    boolean selected = item.equalsIgnoreCase(draft.nationality);

                    if (selected) {
                        graphics.fill(natDropX + 4, ry, natDropX + natDropW - 4, ry + NAT_ROW_H, 0xCC1E3A5F);
                    } else if (hovered) {
                        graphics.fill(natDropX + 4, ry, natDropX + natDropW - 4, ry + NAT_ROW_H, 0xAA172338);
                    }
                    graphics.text(this.font, item, natDropX + 10, ry + 5, selected ? 0xFF7DD3FC : 0xFFE2E8F0);
                }
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (nationalityOpen && event.button() == 0) {
            double mx = event.x();
            double my = event.y();
            if (mx >= natDropX && mx <= natDropX + natDropW && my >= natDropY && my <= natDropY + natDropH) {
                if (natSearchBox.mouseClicked(event, doubleClick)) {
                    setFocused(natSearchBox);
                    return true;
                }
                int listY = natDropY + 25;
                int relY = (int) (my - listY);
                if (relY >= 0) {
                    int row = relY / NAT_ROW_H;
                    int idx = natScrollOffset + row;
                    if (idx >= 0 && idx < filteredNationalities.size()) {
                        draft.nationality = filteredNationalities.get(idx);
                        natTriggerBtn.setMessage(Component.literal(draft.nationality + "  v"));
                        nationalityOpen = false;
                        natSearchBox.visible = false;
                        return true;
                    }
                }
                return true;
            } else if (!natTriggerBtn.isMouseOver(mx, my)) {
                nationalityOpen = false;
                natSearchBox.visible = false;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (nationalityOpen && mouseX >= natDropX && mouseX <= natDropX + natDropW
                && mouseY >= natDropY && mouseY <= natDropY + natDropH) {
            int maxOffset = Math.max(0, filteredNationalities.size() - NAT_VISIBLE_ROWS);
            natScrollOffset = Math.max(0, Math.min(maxOffset, natScrollOffset - (int) Math.signum(scrollY)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(new CharacterSelectionScreen(manager));
    }
}
