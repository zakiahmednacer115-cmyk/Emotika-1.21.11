package dev.emotika;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

public final class ServerConfig {
    public boolean enabled = true;
    public int cooldownTicks = 10;
    public boolean cancelOnDamage = true;
    public Set<String> disabledEmotes = new HashSet<>();

    public static ServerConfig load() {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        Path file = FabricLoader.getInstance().getConfigDir().resolve("emotika/server.json");
        try {
            if (Files.exists(file)) {
                ServerConfig config = gson.fromJson(Files.readString(file), ServerConfig.class);
                if (config != null) {
                    if (config.disabledEmotes == null) config.disabledEmotes = new HashSet<>();
                    return config;
                }
            } else {
                Files.createDirectories(file.getParent());
                Files.writeString(file, gson.toJson(new ServerConfig()));
            }
        } catch (IOException | RuntimeException e) {
            Emotika.LOGGER.error("Bad server config, using defaults", e);
        }
        return new ServerConfig();
    }
}
