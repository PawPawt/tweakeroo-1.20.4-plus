package fi.dy.masa.tweakeroo.config;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import fi.dy.masa.tweakeroo.Tweakeroo;

/** Migrate without replacing existing new-style values or unknown addon settings. */
final class ConfigMigration {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static JsonObject group(JsonObject root, String name) {
        if (!root.has(name)) root.add(name, new JsonObject());
        return root.getAsJsonObject(name);
    }
    private static void alias(JsonObject root, String section, String oldKey, String key) {
        JsonObject data = group(root,section);
        if (data.has(oldKey) && !data.has(key)) data.add(key,data.get(oldKey).deepCopy());
    }
    static JsonObject load(JsonObject root, Path path) {
        JsonObject g = group(root,"Generic");
        if (g.has("carpetAccuratePlacementProtocol") && !g.has("accuratePlacementProtocol")) {
            alias(root,"Generic","carpetAccuratePlacementProtocol","accuratePlacementProtocol");
            if (!g.has("accuratePlacementProtocolMode")) g.addProperty("accuratePlacementProtocolMode","v2");
        }
        alias(root,"GenericHotkeys","toggleCarpetAccuratePlacementProtocol","toggleAccuratePlacementProtocol");
        return root;
    }
    // Merge section by section. Removed options, other mods' keys and future sections survive.
    static void write(JsonObject current, Path path) {
        Path tmp = null;
        try {
            JsonObject merged = new JsonObject();
            if (Files.exists(path)) {
                String raw = Files.readString(path, StandardCharsets.UTF_8);
                merged = JsonParser.parseString(raw).getAsJsonObject();
                if (!merged.has("_tweakerooPortFormat")) {
                    String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
                    Files.copy(path, path.resolveSibling("tweakeroo.json.before-0.23.6-"+time+".bak"));
                }
            }
            for (var section : current.entrySet()) {
                var saved = group(merged, section.getKey());
                for (var item : section.getValue().getAsJsonObject().entrySet()) saved.add(item.getKey(),item.getValue());
            }
            // If this is an upgraded file, keep legacy names usable when returning to 0.19.4.
            for (String[] alias : new String[][]{
                {"Generic","carpetAccuratePlacementProtocol","accuratePlacementProtocol"},
                {"GenericHotkeys","toggleCarpetAccuratePlacementProtocol","toggleAccuratePlacementProtocol"}}) {
                JsonObject section=group(merged,alias[0]);
                if (section.has(alias[1]) && section.has(alias[2])) section.add(alias[1],section.get(alias[2]).deepCopy());
            }
            merged.addProperty("_tweakerooPortFormat",1);
            tmp = Files.createTempFile(path.getParent(), "tweakeroo-", ".tmp");
            Files.writeString(tmp,JSON.toJson(merged)+"\n",StandardCharsets.UTF_8);
            try { Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) {Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}
        } catch (Exception e) {
            Tweakeroo.LOGGER.error("Refusing to overwrite failed or unreadable configuration {}",path,e);
        } finally {
            if (tmp!=null) try {Files.deleteIfExists(tmp);} catch (IOException ignored) {}
        }
    }
}
