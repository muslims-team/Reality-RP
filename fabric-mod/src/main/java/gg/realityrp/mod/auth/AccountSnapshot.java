package gg.realityrp.mod.auth;

public record AccountSnapshot(
        String discordId,
        String discordUsername,
        String discordGlobalName,
        String avatarUrl,
        String minecraftUuid,
        String minecraftUsername,
        String linkingStatus,
        String linkedVia,
        String verifiedAt,
        String verificationStatus,
        String lastVerifiedAt,
        Boolean inGuild,
        boolean liveRefreshed,
        boolean botOnline
) {
    public boolean isLinked() {
        return "LINKED".equalsIgnoreCase(linkingStatus) || "BLOCKED".equalsIgnoreCase(linkingStatus);
    }

    public String displayMinecraftName(String fallbackName) {
        if (minecraftUsername != null && !minecraftUsername.isBlank()) {
            return minecraftUsername;
        }
        return fallbackName != null && !fallbackName.isBlank() ? fallbackName : discordUsername;
    }

    public String displayDiscordName() {
        if (discordGlobalName != null && !discordGlobalName.isBlank()) {
            return discordGlobalName;
        }
        return discordUsername != null ? discordUsername : "Unknown";
    }

    public String compactStatusLabel() {
        if (!isLinked()) {
            return "Not Linked";
        }
        if ("BLOCKED".equalsIgnoreCase(linkingStatus)) {
            return "Blocked";
        }
        return switch (verificationStatus == null ? "unknown" : verificationStatus.toLowerCase()) {
            case "verified" -> "Verified";
            case "missing_role" -> "Missing Role";
            case "not_in_guild" -> "Join Discord";
            case "not_linked" -> "Not Linked";
            case "blocked" -> "Blocked";
            default -> "Linked";
        };
    }

    public int statusAccentColor() {
        if (!isLinked()) return 0xFFF59E0B;
        if ("BLOCKED".equalsIgnoreCase(linkingStatus)) return 0xFFEF4444;
        return switch (verificationStatus == null ? "unknown" : verificationStatus.toLowerCase()) {
            case "verified" -> 0xFF34D399;
            case "missing_role", "not_in_guild" -> 0xFFF59E0B;
            case "blocked" -> 0xFFEF4444;
            default -> 0xFF60A5FA;
        };
    }

    public static String abbreviateId(String raw) {
        if (raw == null || raw.isBlank()) return "—";
        if (raw.length() <= 12) return raw;
        return raw.substring(0, 6) + "..." + raw.substring(raw.length() - 4);
    }
}
