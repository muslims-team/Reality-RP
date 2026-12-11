package gg.realityrp.mod.character;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import gg.realityrp.mod.character.appearance.CharacterAppearance;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class CharacterModels {

    private CharacterModels() {}

    public static final int CENTER_SLOT_INDEX = 1;

    public static final List<String> NATIONALITIES = List.of(
            "Afghan", "Albanian", "Algerian", "American", "Argentine", "Australian", "Austrian",
            "Bangladeshi", "Belgian", "Bolivian", "Bosnian", "Brazilian", "British", "Bulgarian",
            "Cambodian", "Canadian", "Chilean", "Chinese", "Colombian", "Costa Rican", "Croatian",
            "Cuban", "Czech", "Danish", "Dominican", "Dutch", "Ecuadorian", "Egyptian", "Emirati",
            "Estonian", "Ethiopian", "Filipino", "Finnish", "French", "Georgian", "German", "Ghanaian",
            "Greek", "Guatemalan", "Honduran", "Hungarian", "Icelandic", "Indian", "Indonesian",
            "Iranian", "Iraqi", "Irish", "Israeli", "Italian", "Jamaican", "Japanese", "Jordanian",
            "Kazakh", "Kenyan", "Kuwaiti", "Latvian", "Lebanese", "Lithuanian", "Malaysian", "Mexican",
            "Moroccan", "Nepalese", "New Zealander", "Nigerian", "Norwegian", "Pakistani", "Panamanian",
            "Peruvian", "Polish", "Portuguese", "Puerto Rican", "Qatari", "Romanian", "Russian",
            "Saudi", "Scottish", "Serbian", "Singaporean", "Slovak", "Slovenian", "South African",
            "South Korean", "Spanish", "Sri Lankan", "Swedish", "Swiss", "Syrian", "Taiwanese",
            "Thai", "Tunisian", "Turkish", "Ukrainian", "Uruguayan", "Venezuelan", "Vietnamese", "Welsh"
    );

    public static final List<String> MONTHS = List.of(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
    );

    private static final Map<Integer, Integer> DAYS_IN_MONTH = Map.ofEntries(
            Map.entry(1, 31), Map.entry(2, 29), Map.entry(3, 31), Map.entry(4, 30),
            Map.entry(5, 31), Map.entry(6, 30), Map.entry(7, 31), Map.entry(8, 31),
            Map.entry(9, 30), Map.entry(10, 31), Map.entry(11, 30), Map.entry(12, 31)
    );

    public static int maxDaysInMonth(int month) {
        return DAYS_IN_MONTH.getOrDefault(month, 31);
    }

    public static String formatDob(int month, int day) {
        String monthName = (month >= 1 && month <= 12) ? MONTHS.get(month - 1) : "January";
        return monthName + " " + day;
    }

    public record CharacterProfile(
            String characterId,
            String playerUuid,
            int slotIndex,
            String firstName,
            String lastName,
            String fullName,
            int age,
            String gender,
            String nationality,
            int birthMonth,
            int birthDay,
            String status,
            long walletCents,
            long bankCents,
            String phoneNumber,
            String identityNumber,
            CharacterAppearance appearance
    ) {
        public static CharacterProfile fromJson(JsonObject obj) {
            if (obj == null) return null;
            JsonObject appObj = obj.has("appearance") && obj.get("appearance").isJsonObject()
                    ? obj.getAsJsonObject("appearance") : null;
            JsonObject clothObj = obj.has("clothing") && obj.get("clothing").isJsonObject()
                    ? obj.getAsJsonObject("clothing") : null;
            String first = str(obj, "firstName", "");
            String last = str(obj, "lastName", "");
            String full = str(obj, "fullName", (first + " " + last).trim());
            return new CharacterProfile(
                    str(obj, "characterId", ""),
                    str(obj, "playerUuid", ""),
                    obj.has("slotIndex") ? obj.get("slotIndex").getAsInt() : CENTER_SLOT_INDEX,
                    first,
                    last,
                    full,
                    obj.has("age") ? obj.get("age").getAsInt() : 21,
                    str(obj, "gender", "male"),
                    str(obj, "nationality", "American"),
                    obj.has("birthMonth") ? obj.get("birthMonth").getAsInt() : 1,
                    obj.has("birthDay") ? obj.get("birthDay").getAsInt() : 1,
                    str(obj, "status", "active"),
                    obj.has("walletCents") ? obj.get("walletCents").getAsLong() : 0L,
                    obj.has("bankCents") ? obj.get("bankCents").getAsLong() : 0L,
                    str(obj, "phoneNumber", ""),
                    str(obj, "identityNumber", ""),
                    CharacterAppearance.fromJson(appObj, clothObj)
            );
        }
    }

    public record CharacterSlot(
            int slotIndex,
            boolean locked,
            String label,
            CharacterProfile character
    ) {}

    public record SelectionState(
            String playerUuid,
            boolean hasCharacter,
            List<CharacterSlot> slots
    ) {
        public static SelectionState fromJson(JsonObject obj) {
            String uuid = str(obj, "playerUuid", "");
            List<CharacterSlot> parsedSlots = new ArrayList<>();
            CharacterProfile centerChar = null;

            if (obj != null && obj.has("slots") && obj.get("slots").isJsonArray()) {
                JsonArray arr = obj.getAsJsonArray("slots");
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) continue;
                    JsonObject s = el.getAsJsonObject();
                    int idx = s.has("slotIndex") ? s.get("slotIndex").getAsInt() : -1;
                    if (idx == CENTER_SLOT_INDEX) {
                        JsonObject charObj = s.has("character") && s.get("character").isJsonObject()
                                ? s.getAsJsonObject("character") : null;
                        centerChar = CharacterProfile.fromJson(charObj);
                    }
                }
            }

            // Always enforce exact 3-slot invariant: 0=LOCKED, 1=CENTER, 2=LOCKED
            for (int i = 0; i < 3; i++) {
                if (i == CENTER_SLOT_INDEX) {
                    parsedSlots.add(new CharacterSlot(i, false, centerChar != null ? "READY" : "AVAILABLE", centerChar));
                } else {
                    parsedSlots.add(new CharacterSlot(i, true, "LOCKED", null));
                }
            }
            return new SelectionState(uuid, centerChar != null, List.copyOf(parsedSlots));
        }

        public static SelectionState empty(String uuid) {
            return new SelectionState(uuid, false, List.of(
                    new CharacterSlot(0, true, "LOCKED", null),
                    new CharacterSlot(1, false, "AVAILABLE", null),
                    new CharacterSlot(2, true, "LOCKED", null)
            ));
        }

        public CharacterSlot centerSlot() {
            return slots.get(CENTER_SLOT_INDEX);
        }
    }

    public static final class CharacterCreationDraft {
        public String firstName = "";
        public String lastName = "";
        public String ageText = "24";
        public String gender = "male";
        public String nationality = "American";
        public int birthMonth = 1;
        public int birthDay = 15;
        public CharacterAppearance appearance = new CharacterAppearance();

        public int parsedAge() {
            try {
                return Integer.parseInt(ageText.trim());
            } catch (Exception e) {
                return -1;
            }
        }

        public JsonObject toCreatePayload() {
            JsonObject obj = new JsonObject();
            obj.addProperty("slotIndex", CENTER_SLOT_INDEX);
            obj.addProperty("firstName", firstName.trim());
            obj.addProperty("lastName", lastName.trim());
            obj.addProperty("age", parsedAge());
            obj.addProperty("gender", gender);
            obj.addProperty("nationality", nationality);
            obj.addProperty("birthMonth", birthMonth);
            obj.addProperty("birthDay", birthDay);
            obj.add("appearance", appearance.appearanceToJson());
            obj.add("clothing", appearance.clothingToJson());
            return obj;
        }
    }

    private static String str(JsonObject obj, String key, String def) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return def;
        return obj.get(key).getAsString();
    }
}
