package gg.realityrp.plugin.economy;

import com.google.gson.JsonObject;
import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.config.PluginConfig;
import gg.realityrp.plugin.http.BackendClient.ApiResult;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class EconomyManager {

    public record PlayerBalance(long walletCents, long bankCents, boolean loaded) {}

    public record TransactionOutcome(
            boolean success,
            String errorMessage,
            long walletCents,
            long bankCents,
            long amountCents,
            String targetUsername
    ) {}

    private final RealityRPPlugin plugin;
    private final Map<UUID, PlayerBalance> balances = new ConcurrentHashMap<>();
    private final Map<UUID, String> activeCharacterIds = new ConcurrentHashMap<>();
    private final Set<UUID> pendingTransactions = ConcurrentHashMap.newKeySet();

    public EconomyManager(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    public PlayerBalance getCachedBalance(UUID uuid) {
        return balances.get(uuid);
    }

    public void removeCached(UUID uuid) {
        balances.remove(uuid);
        activeCharacterIds.remove(uuid);
        pendingTransactions.remove(uuid);
    }

    public void loadCharacterAsync(Player player, String characterId) {
        if (characterId != null && !characterId.isBlank()) {
            activeCharacterIds.put(player.getUniqueId(), characterId);
        }
        loadPlayerAsync(player, characterId);
    }

    public void loadPlayerAsync(Player player) {
        loadPlayerAsync(player, activeCharacterIds.get(player.getUniqueId()));
    }

    private void loadPlayerAsync(Player player, String characterId) {
        UUID uuid = player.getUniqueId();
        String username = player.getName();
        PluginConfig cfg = plugin.pluginConfig();

        if (!cfg.isConfigured()) {
            balances.put(uuid, new PlayerBalance(0L, 0L, false));
            return;
        }

        JsonObject body = new JsonObject();
        body.addProperty("uuid", uuid.toString());
        body.addProperty("username", username);
        if (characterId != null && !characterId.isBlank()) {
            body.addProperty("characterId", characterId);
        }
        body.addProperty("startingWalletCents", cfg.startingWalletCents());
        body.addProperty("startingBankCents", cfg.startingBankCents());

        plugin.backend().postAsync("/api/plugin/economy/account", body, false).thenAccept(res -> {
            if (!res.isOk()) {
                plugin.getLogger().warning("Failed loading economy balance for " + username + ": " + res.errorMessage());
                return;
            }
            long wallet = res.body().has("walletCents") ? res.body().get("walletCents").getAsLong() : 0L;
            long bank = res.body().has("bankCents") ? res.body().get("bankCents").getAsLong() : 0L;
            balances.put(uuid, new PlayerBalance(wallet, bank, true));

            Bukkit.getScheduler().runTask(plugin, () -> {
                Player online = Bukkit.getPlayer(uuid);
                if (online != null && online.isOnline()) {
                    plugin.hudSync().sendFullSync(online);
                }
            });
        });
    }

    public CompletableFuture<TransactionOutcome> depositAsync(Player player, long amountCents) {
        return executeSelfTransfer(player, "/api/plugin/economy/deposit", amountCents, true);
    }

    public CompletableFuture<TransactionOutcome> withdrawAsync(Player player, long amountCents) {
        return executeSelfTransfer(player, "/api/plugin/economy/withdraw", amountCents, false);
    }

    private CompletableFuture<TransactionOutcome> executeSelfTransfer(
            Player player,
            String endpoint,
            long amountCents,
            boolean isDeposit
    ) {
        UUID uuid = player.getUniqueId();
        String username = player.getName();
        PluginConfig cfg = plugin.pluginConfig();

        String validationErr = validateAmountRange(cfg, amountCents);
        if (validationErr != null) {
            return CompletableFuture.completedFuture(new TransactionOutcome(false, validationErr, 0L, 0L, amountCents, null));
        }

        PlayerBalance cached = balances.get(uuid);
        if (cached != null && cached.loaded()) {
            if (isDeposit && cached.walletCents() < amountCents) {
                return CompletableFuture.completedFuture(new TransactionOutcome(false, "Insufficient funds in your wallet.", cached.walletCents(), cached.bankCents(), amountCents, null));
            }
            if (!isDeposit && cached.bankCents() < amountCents) {
                return CompletableFuture.completedFuture(new TransactionOutcome(false, "Insufficient funds in your bank.", cached.walletCents(), cached.bankCents(), amountCents, null));
            }
        }

        if (!pendingTransactions.add(uuid)) {
            return CompletableFuture.completedFuture(new TransactionOutcome(false, "Another transaction is already in progress. Please wait.", 0L, 0L, amountCents, null));
        }

        JsonObject body = new JsonObject();
        body.addProperty("uuid", uuid.toString());
        body.addProperty("username", username);
        String charId = activeCharacterIds.get(uuid);
        if (charId != null && !charId.isBlank()) {
            body.addProperty("characterId", charId);
        }
        body.addProperty("amountCents", amountCents);
        body.addProperty("transactionId", UUID.randomUUID().toString());

        return plugin.backend().postAsync(endpoint, body, false).thenApply(res -> {
            pendingTransactions.remove(uuid);
            return handleSelfResult(uuid, amountCents, res);
        }).exceptionally(ex -> {
            pendingTransactions.remove(uuid);
            return new TransactionOutcome(false, "Transaction service unavailable.", 0L, 0L, amountCents, null);
        });
    }

    public CompletableFuture<TransactionOutcome> payAsync(Player sender, String targetIdentifier, long amountCents) {
        UUID uuid = sender.getUniqueId();
        String username = sender.getName();
        PluginConfig cfg = plugin.pluginConfig();

        String validationErr = validateAmountRange(cfg, amountCents);
        if (validationErr != null) {
            return CompletableFuture.completedFuture(new TransactionOutcome(false, validationErr, 0L, 0L, amountCents, null));
        }

        if (targetIdentifier.equalsIgnoreCase(username) || targetIdentifier.equalsIgnoreCase(uuid.toString())) {
            return CompletableFuture.completedFuture(new TransactionOutcome(false, "You cannot pay yourself.", 0L, 0L, amountCents, null));
        }

        PlayerBalance cached = balances.get(uuid);
        if (cached != null && cached.loaded() && cached.walletCents() < amountCents) {
            return CompletableFuture.completedFuture(new TransactionOutcome(false, "Insufficient funds in your wallet.", cached.walletCents(), cached.bankCents(), amountCents, null));
        }

        if (!pendingTransactions.add(uuid)) {
            return CompletableFuture.completedFuture(new TransactionOutcome(false, "Another transaction is already in progress. Please wait.", 0L, 0L, amountCents, null));
        }

        JsonObject body = new JsonObject();
        body.addProperty("fromUuid", uuid.toString());
        body.addProperty("fromUsername", username);
        String charId = activeCharacterIds.get(uuid);
        if (charId != null && !charId.isBlank()) {
            body.addProperty("fromCharacterId", charId);
        }
        body.addProperty("targetIdentifier", targetIdentifier.trim());
        body.addProperty("amountCents", amountCents);
        body.addProperty("transactionId", UUID.randomUUID().toString());

        return plugin.backend().postAsync("/api/plugin/economy/pay", body, false).thenApply(res -> {
            pendingTransactions.remove(uuid);
            if (!res.isOk()) {
                return new TransactionOutcome(false, res.errorMessage(), 0L, 0L, amountCents, null);
            }

            JsonObject sObj = res.body().getAsJsonObject("sender");
            JsonObject rObj = res.body().getAsJsonObject("recipient");

            long sWallet = sObj.get("walletCents").getAsLong();
            long sBank = sObj.get("bankCents").getAsLong();
            balances.put(uuid, new PlayerBalance(sWallet, sBank, true));

            UUID targetUuid = UUID.fromString(rObj.get("uuid").getAsString());
            String targetName = rObj.get("username").getAsString();
            long rWallet = rObj.get("walletCents").getAsLong();
            long rBank = rObj.get("bankCents").getAsLong();
            balances.put(targetUuid, new PlayerBalance(rWallet, rBank, true));

            Bukkit.getScheduler().runTask(plugin, () -> {
                Player onlineSender = Bukkit.getPlayer(uuid);
                if (onlineSender != null && onlineSender.isOnline()) {
                    plugin.hudSync().sendFullSync(onlineSender);
                }
                Player onlineTarget = Bukkit.getPlayer(targetUuid);
                if (onlineTarget != null && onlineTarget.isOnline()) {
                    plugin.hudSync().sendFullSync(onlineTarget);
                }
            });

            return new TransactionOutcome(true, null, sWallet, sBank, amountCents, targetName);
        }).exceptionally(ex -> {
            pendingTransactions.remove(uuid);
            return new TransactionOutcome(false, "Transaction service unavailable.", 0L, 0L, amountCents, null);
        });
    }

    private TransactionOutcome handleSelfResult(UUID uuid, long amountCents, ApiResult res) {
        if (!res.isOk()) {
            return new TransactionOutcome(false, res.errorMessage(), 0L, 0L, amountCents, null);
        }
        long wallet = res.body().get("walletCents").getAsLong();
        long bank = res.body().get("bankCents").getAsLong();
        balances.put(uuid, new PlayerBalance(wallet, bank, true));

        Bukkit.getScheduler().runTask(plugin, () -> {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline()) {
                plugin.hudSync().sendFullSync(online);
            }
        });

        return new TransactionOutcome(true, null, wallet, bank, amountCents, null);
    }

    private String validateAmountRange(PluginConfig cfg, long amountCents) {
        if (amountCents <= 0) {
            return "Amount must be greater than zero.";
        }
        if (amountCents < cfg.minTransactionCents()) {
            return "Minimum transaction amount is " + formatCurrency(cfg.currencySymbol(), cfg.minTransactionCents()) + ".";
        }
        if (amountCents > cfg.maxTransactionCents()) {
            return "Maximum transaction amount is " + formatCurrency(cfg.currencySymbol(), cfg.maxTransactionCents()) + ".";
        }
        return null;
    }

    public static long parseAmountCents(String raw) {
        if (raw == null || raw.isBlank()) return -1L;
        String clean = raw.trim().replace(",", "").replace("$", "");
        try {
            double val = Double.parseDouble(clean);
            if (!Double.isFinite(val) || val <= 0.0) return -1L;
            long cents = Math.round(val * 100.0);
            return cents > 0 ? cents : -1L;
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    public static String formatCurrency(String symbol, long cents) {
        DecimalFormatSymbols syms = DecimalFormatSymbols.getInstance(Locale.US);
        if (cents % 100L == 0L) {
            DecimalFormat fmt = new DecimalFormat("#,##0", syms);
            return symbol + fmt.format(cents / 100L);
        }
        DecimalFormat fmt = new DecimalFormat("#,##0.00", syms);
        return symbol + fmt.format(cents / 100.0);
    }
}
