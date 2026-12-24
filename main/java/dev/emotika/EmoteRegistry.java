package dev.emotika;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Loads bundled emotes first, then user files from config/emotika/emotes (which may override them). */
public final class EmoteRegistry {
    private static volatile Map<String, Emote> emotes = Map.of();

    private EmoteRegistry() {}

    public static synchronized void reload() {
        Map<String, Emote> loaded = new TreeMap<>();
        FabricLoader.getInstance().getModContainer(Emotika.ID)
                .flatMap(mod -> mod.findPath("emotika_emotes"))
                .ifPresent(path -> loadFolder(path, loaded));
        Path user = FabricLoader.getInstance().getConfigDir().resolve("emotika/emotes");
        try {
            Files.createDirectories(user);
            loadFolder(user, loaded);
        } catch (IOException e) {
            Emotika.LOGGER.error("Cannot open {}", user, e);
        }
        emotes = loaded;
        Emotika.LOGGER.info("Loaded {} emotes", loaded.size());
    }

    public static Emote get(String id) {
        return emotes.get(id);
    }

    /** Emotes a player can pick (variants are hidden). */
    public static Collection<Emote> visible() {
        return emotes.values().stream().filter(e -> !e.hidden()).toList();
    }

    private static void loadFolder(Path folder, Map<String, Emote> into) {
        try (Stream<Path> files = Files.list(folder)) {
            files.filter(f -> f.getFileName().toString().endsWith(".json")).forEach(file -> {
                String name = file.getFileName().toString();
                String id = name.substring(0, name.length() - 5);
                try (Reader reader = Files.newBufferedReader(file)) {
                    if (!id.matches("[a-z0-9_]{1,48}")) throw new IllegalArgumentException("bad file name");
                    into.put(id, parse(id, JsonParser.parseReader(reader).getAsJsonObject()));
                } catch (IOException | RuntimeException e) {
                    Emotika.LOGGER.warn("Skipping emote {}: {}", file, e.toString());
                }
            });
        } catch (IOException e) {
            Emotika.LOGGER.error("Cannot list {}", folder, e);
        }
    }

    private static Emote parse(String id, JsonObject json) {
        int length = json.get("length").getAsInt();
        if (length <= 0) throw new IllegalArgumentException("length must be positive");
        Map<String, List<float[]>> tracks = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("tracks").entrySet()) {
            List<float[]> keys = new ArrayList<>();
            for (JsonElement element : entry.getValue().getAsJsonArray()) {
                JsonArray array = element.getAsJsonArray();
                float[] key = new float[7];
                for (int i = 0; i < Math.min(7, array.size()); i++) key[i] = array.get(i).getAsFloat();
                keys.add(key);
            }
            keys.sort((a, b) -> Float.compare(a[0], b[0]));
            tracks.put(entry.getKey(), keys);
        }
        List<String> variants = new ArrayList<>();
        if (json.has("variants")) json.getAsJsonArray("variants").forEach(v -> variants.add(v.getAsString()));
        List<Emote.Effect> effects = new ArrayList<>();
        if (json.has("effects")) {
            for (JsonElement element : json.getAsJsonArray("effects")) {
                JsonObject o = element.getAsJsonObject();
                effects.add(new Emote.Effect(o.get("type").getAsString(), o.get("from").getAsInt(),
                        o.get("to").getAsInt(), Math.max(1, o.get("every").getAsInt())));
            }
        }
        return new Emote(id, length, json.has("loop") && json.get("loop").getAsBoolean(),
                json.has("hidden") && json.get("hidden").getAsBoolean(),
                json.has("sound") ? json.get("sound").getAsString() : "", variants, effects, tracks);
    }
}
