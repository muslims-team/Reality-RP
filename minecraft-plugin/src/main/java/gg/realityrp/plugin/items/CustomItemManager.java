package gg.realityrp.plugin.items;

import com.google.gson.JsonObject;
import gg.realityrp.plugin.RealityRPPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.UUID;

public final class CustomItemManager implements Listener {

    public static final String ID_IDENTITY_CARD = "realityrp:identity_card";
    public static final String ID_SMARTPHONE = "realityrp:smartphone";

    private final RealityRPPlugin plugin;
    private final NamespacedKey keyItemId;
    private final NamespacedKey keyOwnerUuid;
    private final NamespacedKey keyCharacterId;
    private final NamespacedKey keySerial;

    public CustomItemManager(RealityRPPlugin plugin) {
        this.plugin = plugin;
        this.keyItemId = new NamespacedKey(plugin, "item_id");
        this.keyOwnerUuid = new NamespacedKey(plugin, "owner_uuid");
        this.keyCharacterId = new NamespacedKey(plugin, "character_id");
        this.keySerial = new NamespacedKey(plugin, "serial");
    }

    public void ensureCharacterItems(Player player, JsonObject character) {
        if (player == null || character == null) return;
        String charId = str(character, "characterId", "");
        if (charId.isBlank()) return;

        PlayerInventory inv = player.getInventory();
        boolean hasIdCard = hasMatchingItem(inv, player.getUniqueId(), charId, ID_IDENTITY_CARD);
        boolean hasPhone = hasMatchingItem(inv, player.getUniqueId(), charId, ID_SMARTPHONE);

        if (!hasIdCard) {
            ItemStack card = buildIdentityCard(player, character);
            if (inv.getItem(0) == null || inv.getItem(0).getType().isAir()) {
                inv.setItem(0, card);
            } else {
                inv.addItem(card);
            }
        }

        if (!hasPhone) {
            ItemStack phone = buildSmartphone(player, character);
            if (inv.getItem(1) == null || inv.getItem(1).getType().isAir()) {
                inv.setItem(1, phone);
            } else {
                inv.addItem(phone);
            }
        }
    }

    public ItemStack buildIdentityCard(Player player, JsonObject character) {
        String charId = str(character, "characterId", "");
        String fullName = str(character, "fullName", player.getName());
        String nationality = str(character, "nationality", "Citizen");
        String idNumber = str(character, "identityNumber", "RRP-000000");

        ItemStack stack = new ItemStack(Material.PAPER, 1);
        ItemMeta meta = stack.getItemMeta();
        meta.setMaxStackSize(1);
        meta.setItemModel(NamespacedKey.fromString(ID_IDENTITY_CARD));
        meta.displayName(Component.text("Identity Card", NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Citizen: ", NamedTextColor.GRAY).append(Component.text(fullName, NamedTextColor.WHITE))
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("ID No: ", NamedTextColor.GRAY).append(Component.text(idNumber, NamedTextColor.BLUE))
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("Nationality: ", NamedTextColor.GRAY).append(Component.text(nationality, NamedTextColor.WHITE))
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("Right-click or /identity to inspect", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false)
        ));

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(keyItemId, PersistentDataType.STRING, ID_IDENTITY_CARD);
        pdc.set(keyOwnerUuid, PersistentDataType.STRING, player.getUniqueId().toString());
        pdc.set(keyCharacterId, PersistentDataType.STRING, charId);
        pdc.set(keySerial, PersistentDataType.STRING, idNumber);
        stack.setItemMeta(meta);
        return stack;
    }

    public ItemStack buildSmartphone(Player player, JsonObject character) {
        String charId = str(character, "characterId", "");
        String fullName = str(character, "fullName", player.getName());
        String phoneNumber = str(character, "phoneNumber", "Unassigned");

        ItemStack stack = new ItemStack(Material.CLOCK, 1);
        ItemMeta meta = stack.getItemMeta();
        meta.setMaxStackSize(1);
        meta.setItemModel(NamespacedKey.fromString(ID_SMARTPHONE));
        meta.displayName(Component.text("RealityRP Smartphone", NamedTextColor.BLUE)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Owner: ", NamedTextColor.GRAY).append(Component.text(fullName, NamedTextColor.WHITE))
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("Number: ", NamedTextColor.GRAY).append(Component.text(phoneNumber, NamedTextColor.AQUA))
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("Right-click or /phone to open", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false)
        ));

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(keyItemId, PersistentDataType.STRING, ID_SMARTPHONE);
        pdc.set(keyOwnerUuid, PersistentDataType.STRING, player.getUniqueId().toString());
        pdc.set(keyCharacterId, PersistentDataType.STRING, charId);
        pdc.set(keySerial, PersistentDataType.STRING, phoneNumber);
        stack.setItemMeta(meta);
        return stack;
    }

    public boolean verifyOwnedItem(Player player, ItemStack item, String expectedItemId) {
        if (player == null || item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String itemId = pdc.get(keyItemId, PersistentDataType.STRING);
        String ownerUuid = pdc.get(keyOwnerUuid, PersistentDataType.STRING);
        String charId = pdc.get(keyCharacterId, PersistentDataType.STRING);
        String activeCharId = plugin.characterManager().getActiveCharacterId(player.getUniqueId());

        return expectedItemId.equals(itemId)
                && player.getUniqueId().toString().equalsIgnoreCase(ownerUuid)
                && activeCharId != null
                && activeCharId.equals(charId);
    }

    public boolean playerOwnsItemInInventory(Player player, String expectedItemId) {
        String activeCharId = plugin.characterManager().getActiveCharacterId(player.getUniqueId());
        if (activeCharId == null) return false;
        return hasMatchingItem(player.getInventory(), player.getUniqueId(), activeCharId, expectedItemId);
    }

    private boolean hasMatchingItem(PlayerInventory inv, UUID playerUuid, String charId, String expectedItemId) {
        for (ItemStack item : inv.getContents()) {
            if (item == null || item.getType().isAir() || !item.hasItemMeta()) continue;
            PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
            String id = pdc.get(keyItemId, PersistentDataType.STRING);
            String owner = pdc.get(keyOwnerUuid, PersistentDataType.STRING);
            String cid = pdc.get(keyCharacterId, PersistentDataType.STRING);
            if (expectedItemId.equals(id)
                    && playerUuid.toString().equalsIgnoreCase(owner)
                    && charId.equals(cid)) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return;

        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String itemId = pdc.get(keyItemId, PersistentDataType.STRING);
        if (itemId == null) return;

        if (!ID_IDENTITY_CARD.equals(itemId) && !ID_SMARTPHONE.equals(itemId)) return;
        event.setCancelled(true);

        if (!plugin.characterManager().isInWorld(player.getUniqueId())) {
            player.sendMessage(Component.text("Complete character selection first.", NamedTextColor.RED));
            return;
        }

        if (!verifyOwnedItem(player, item, itemId)) {
            player.sendMessage(Component.text("This item is bound to another citizen and cannot be accessed.", NamedTextColor.RED));
            return;
        }

        if (ID_IDENTITY_CARD.equals(itemId)) {
            openIdentityCardFor(player);
        } else {
            openSmartphoneFor(player);
        }
    }

    public void openIdentityCardFor(Player player) {
        var session = plugin.characterManager().getSession(player.getUniqueId());
        if (session == null || session.activeCharacter() == null) {
            player.sendMessage(Component.text("No active character found.", NamedTextColor.RED));
            return;
        }
        JsonObject charObj = session.activeCharacter();
        JsonObject card = new JsonObject();
        card.addProperty("characterId", str(charObj, "characterId", ""));
        card.addProperty("firstName", str(charObj, "firstName", ""));
        card.addProperty("lastName", str(charObj, "lastName", ""));
        card.addProperty("fullName", str(charObj, "fullName", ""));
        card.addProperty("age", charObj.has("age") ? charObj.get("age").getAsInt() : 18);
        card.addProperty("gender", str(charObj, "gender", "male"));
        card.addProperty("nationality", str(charObj, "nationality", ""));
        card.addProperty("birthMonth", charObj.has("birthMonth") ? charObj.get("birthMonth").getAsInt() : 1);
        card.addProperty("birthDay", charObj.has("birthDay") ? charObj.get("birthDay").getAsInt() : 1);
        card.addProperty("identityNumber", str(charObj, "identityNumber", "RRP-000000"));
        card.addProperty("phoneNumber", str(charObj, "phoneNumber", ""));
        if (charObj.has("appearance")) card.add("appearance", charObj.get("appearance"));
        if (charObj.has("clothing")) card.add("clothing", charObj.get("clothing"));

        plugin.hudSync().sendOpenIdentity(player, card);
    }

    public void openSmartphoneFor(Player player) {
        var session = plugin.characterManager().getSession(player.getUniqueId());
        if (session == null || session.activeCharacter() == null) {
            player.sendMessage(Component.text("No active character found.", NamedTextColor.RED));
            return;
        }
        plugin.phoneManager().syncSnapshotAsync(player);
        plugin.hudSync().sendOpenPhone(player);
    }

    private static String str(JsonObject obj, String key, String def) {
        return obj != null && obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }
}
