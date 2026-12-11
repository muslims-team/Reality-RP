package gg.realityrp.mod.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.auth.AccountSnapshot;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class SessionStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "realityrp-session.json";
    private static final String LEGACY_FILE_NAME = "vespera-discord-session.json";

    public static final class StoredSession {
        public String jwtToken;
        public AccountSnapshot cachedAccount;
    }

    private final Path path;
    private final Path legacyPath;

    public SessionStore() {
        Path dir = FabricLoader.getInstance().getConfigDir();
        this.path = dir.resolve(FILE_NAME);
        this.legacyPath = dir.resolve(LEGACY_FILE_NAME);
    }

    public synchronized StoredSession load() {
        Path source = Files.exists(path) ? path : (Files.exists(legacyPath) ? legacyPath : null);
        if (source == null) {
            return null;
        }
        try {
            String json = Files.readString(source, StandardCharsets.UTF_8);
            StoredSession data = GSON.fromJson(json, StoredSession.class);
            if (data == null || data.jwtToken == null || data.jwtToken.isBlank()) {
                return null;
            }
            if (!Files.exists(path)) {
                save(data.jwtToken, data.cachedAccount);
            }
            return data;
        } catch (Exception e) {
            RealityRPClientMod.LOGGER.warn("Could not read saved Discord auth session: {}", e.getMessage());
            return null;
        }
    }

    public synchronized void save(String jwtToken, AccountSnapshot account) {
        if (jwtToken == null || jwtToken.isBlank()) return;
        StoredSession data = new StoredSession();
        data.jwtToken = jwtToken;
        data.cachedAccount = account;
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (IOException e) {
            RealityRPClientMod.LOGGER.warn("Could not persist Discord auth session: {}", e.getMessage());
        }
    }

    public synchronized void clear() {
        try {
            Files.deleteIfExists(path);
            Files.deleteIfExists(legacyPath);
        } catch (IOException e) {
            RealityRPClientMod.LOGGER.warn("Could not remove Discord auth session file: {}", e.getMessage());
        }
    }
}
