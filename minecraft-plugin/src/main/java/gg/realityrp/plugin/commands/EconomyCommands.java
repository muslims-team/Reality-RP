package gg.realityrp.plugin.commands;

import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.economy.EconomyManager;
import gg.realityrp.plugin.economy.EconomyManager.PlayerBalance;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public final class EconomyCommands implements CommandExecutor, TabCompleter {

    private final RealityRPPlugin plugin;

    public EconomyCommands(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can run /" + label + ".", NamedTextColor.RED));
            return true;
        }

        String cmd = command.getName().toLowerCase();
        String symbol = plugin.pluginConfig().currencySymbol();

        if (!plugin.pluginConfig().isConfigured()) {
            player.sendMessage(Component.text("Economy service is not configured yet.", NamedTextColor.RED));
            return true;
        }

        switch (cmd) {
            case "balance" -> handleBalance(player, symbol, true, true);
            case "wallet" -> handleBalance(player, symbol, true, false);
            case "bank" -> handleBalance(player, symbol, false, true);
            case "deposit" -> handleDeposit(player, symbol, args);
            case "withdraw" -> handleWithdraw(player, symbol, args);
            case "pay" -> handlePay(player, symbol, args);
            default -> {
                return false;
            }
        }
        return true;
    }

    private void handleBalance(Player player, String symbol, boolean showWallet, boolean showBank) {
        PlayerBalance cached = plugin.economy().getCachedBalance(player.getUniqueId());
        if (cached == null || !cached.loaded()) {
            player.sendMessage(Component.text("Loading your balance...", NamedTextColor.GRAY));
            plugin.economy().loadPlayerAsync(player);
            return;
        }
        if (showWallet && showBank) {
            player.sendMessage(Component.text("RealityRP Balances:", NamedTextColor.GOLD));
            player.sendMessage(Component.text(" - Wallet: ", NamedTextColor.GRAY)
                    .append(Component.text(EconomyManager.formatCurrency(symbol, cached.walletCents()), NamedTextColor.YELLOW)));
            player.sendMessage(Component.text(" - Bank: ", NamedTextColor.GRAY)
                    .append(Component.text(EconomyManager.formatCurrency(symbol, cached.bankCents()), NamedTextColor.GREEN)));
        } else if (showWallet) {
            player.sendMessage(Component.text("Wallet Balance: ", NamedTextColor.GRAY)
                    .append(Component.text(EconomyManager.formatCurrency(symbol, cached.walletCents()), NamedTextColor.YELLOW)));
        } else {
            player.sendMessage(Component.text("Bank Balance: ", NamedTextColor.GRAY)
                    .append(Component.text(EconomyManager.formatCurrency(symbol, cached.bankCents()), NamedTextColor.GREEN)));
        }
    }

    private void handleDeposit(Player player, String symbol, String[] args) {
        if (args.length != 1) {
            player.sendMessage(Component.text("Usage: /deposit <amount|all>", NamedTextColor.RED));
            return;
        }
        long amountCents = resolveSelfAmount(player, args[0], true);
        if (amountCents <= 0) {
            player.sendMessage(Component.text("Enter a valid positive amount (or 'all' if you have funds).", NamedTextColor.RED));
            return;
        }

        plugin.economy().depositAsync(player, amountCents).thenAccept(outcome ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (!outcome.success()) {
                        player.sendMessage(Component.text("Deposit failed: " + outcome.errorMessage(), NamedTextColor.RED));
                        return;
                    }
                    player.sendMessage(Component.text("Deposited ", NamedTextColor.GREEN)
                            .append(Component.text(EconomyManager.formatCurrency(symbol, outcome.amountCents()), NamedTextColor.YELLOW))
                            .append(Component.text(" into your Bank. Wallet: ", NamedTextColor.GREEN))
                            .append(Component.text(EconomyManager.formatCurrency(symbol, outcome.walletCents()), NamedTextColor.WHITE))
                            .append(Component.text(" | Bank: ", NamedTextColor.GREEN))
                            .append(Component.text(EconomyManager.formatCurrency(symbol, outcome.bankCents()), NamedTextColor.WHITE)));
                })
        );
    }

    private void handleWithdraw(Player player, String symbol, String[] args) {
        if (args.length != 1) {
            player.sendMessage(Component.text("Usage: /withdraw <amount|all>", NamedTextColor.RED));
            return;
        }
        long amountCents = resolveSelfAmount(player, args[0], false);
        if (amountCents <= 0) {
            player.sendMessage(Component.text("Enter a valid positive amount (or 'all' if you have funds).", NamedTextColor.RED));
            return;
        }

        plugin.economy().withdrawAsync(player, amountCents).thenAccept(outcome ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (!outcome.success()) {
                        player.sendMessage(Component.text("Withdrawal failed: " + outcome.errorMessage(), NamedTextColor.RED));
                        return;
                    }
                    player.sendMessage(Component.text("Withdrew ", NamedTextColor.GREEN)
                            .append(Component.text(EconomyManager.formatCurrency(symbol, outcome.amountCents()), NamedTextColor.YELLOW))
                            .append(Component.text(" to your Wallet. Wallet: ", NamedTextColor.GREEN))
                            .append(Component.text(EconomyManager.formatCurrency(symbol, outcome.walletCents()), NamedTextColor.WHITE))
                            .append(Component.text(" | Bank: ", NamedTextColor.GREEN))
                            .append(Component.text(EconomyManager.formatCurrency(symbol, outcome.bankCents()), NamedTextColor.WHITE)));
                })
        );
    }

    private void handlePay(Player player, String symbol, String[] args) {
        if (args.length != 2) {
            player.sendMessage(Component.text("Usage: /pay <player> <amount>", NamedTextColor.RED));
            return;
        }
        String target = args[0].trim();
        long amountCents = EconomyManager.parseAmountCents(args[1]);
        if (amountCents <= 0) {
            player.sendMessage(Component.text("Enter a valid positive amount to pay.", NamedTextColor.RED));
            return;
        }

        plugin.economy().payAsync(player, target, amountCents).thenAccept(outcome ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (!outcome.success()) {
                        player.sendMessage(Component.text("Payment failed: " + outcome.errorMessage(), NamedTextColor.RED));
                        return;
                    }
                    String formattedAmt = EconomyManager.formatCurrency(symbol, outcome.amountCents());
                    player.sendMessage(Component.text("Sent ", NamedTextColor.GREEN)
                            .append(Component.text(formattedAmt, NamedTextColor.YELLOW))
                            .append(Component.text(" to " + outcome.targetUsername() + ".", NamedTextColor.GREEN)));

                    Player onlineTarget = Bukkit.getPlayerExact(outcome.targetUsername());
                    if (onlineTarget != null && onlineTarget.isOnline()) {
                        onlineTarget.sendMessage(Component.text("Received ", NamedTextColor.GREEN)
                                .append(Component.text(formattedAmt, NamedTextColor.YELLOW))
                                .append(Component.text(" from " + player.getName() + ".", NamedTextColor.GREEN)));
                    }
                })
        );
    }

    private long resolveSelfAmount(Player player, String arg, boolean fromWallet) {
        if ("all".equalsIgnoreCase(arg.trim())) {
            PlayerBalance bal = plugin.economy().getCachedBalance(player.getUniqueId());
            if (bal == null || !bal.loaded()) return -1L;
            return fromWallet ? bal.walletCents() : bal.bankCents();
        }
        return EconomyManager.parseAmountCents(arg);
    }

    @Override
    public @NotNull List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        String cmd = command.getName().toLowerCase();
        if (("deposit".equals(cmd) || "withdraw".equals(cmd)) && args.length == 1) {
            return List.of("100", "500", "1000", "all");
        }
        if ("pay".equals(cmd)) {
            if (args.length == 1) {
                String prefix = args[0].toLowerCase();
                List<String> names = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (!p.getName().equalsIgnoreCase(sender.getName()) && p.getName().toLowerCase().startsWith(prefix)) {
                        names.add(p.getName());
                    }
                }
                return names;
            }
            if (args.length == 2) {
                return List.of("100", "500", "1000");
            }
        }
        return List.of();
    }
}
