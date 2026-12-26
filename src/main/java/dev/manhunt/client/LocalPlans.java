package dev.manhunt.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.manhunt.Setting;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Instance-local drafts. A name is a JSON key, never a filename or part of a network packet. */
final class LocalPlans {
    static final int LIMIT = 12;
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int MAX_BYTES = 128 * 1024;
    private LocalPlans() {}

    static boolean validName(String name) {
        return name != null && !name.isBlank() && name.equals(name.strip())
                && name.length() <= 24 && name.codePoints().noneMatch(c ->
                Character.isISOControl(c) || c == '§' || Character.getType(c) == Character.FORMAT);
    }

    private static Book book() {
        return new Book(FMLPaths.CONFIGDIR.get().resolve("taczmanhunt-plans.json"));
    }

    static List<String> names() throws IOException { return book().names(); }
    static List<Integer> load(String name) throws IOException { return book().load(name); }
    static void save(String name, List<Integer> values, boolean replace) throws IOException {
        book().save(name, values, replace);
    }
    static void delete(String name) throws IOException { book().delete(name); }

    record Book(Path path) {
        private JsonObject read() throws IOException {
            if (Files.notExists(path)) return new JsonObject();
            if (!Files.isRegularFile(path) || Files.size(path) > MAX_BYTES) throw new IOException("Invalid plans file");
            try {
                JsonObject root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                JsonObject plans = root.getAsJsonObject("plans");
                if (!root.has("format") || !"1".equals(root.get("format").toString())
                        || plans == null || plans.size() > LIMIT
                        || plans.keySet().stream().anyMatch(k -> !validName(k)))
                    throw new IOException("Unsupported plans file");
                return plans;
            } catch (RuntimeException ex) {
                throw new IOException("Unreadable plans file", ex);
            }
        }

        private void write(JsonObject plans) throws IOException {
            JsonObject root = new JsonObject();
            root.addProperty("format", 1);
            root.add("plans", plans);
            String contents = JSON.toJson(root) + "\n";
            if (contents.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES)
                throw new IOException("Plans file too large");
            Files.createDirectories(path.getParent());
            Path tmp = Files.createTempFile(path.getParent(), "taczmanhunt-plans-", ".tmp");
            try {
                Files.writeString(tmp, contents);
                try {
                    Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
        }

        List<String> names() throws IOException { return List.copyOf(read().keySet()); }

        List<Integer> load(String name) throws IOException {
            JsonElement plan = read().get(name);
            if (plan == null || !plan.isJsonObject()) throw new IOException("Unknown plan");
            // Snapshots store screen units under stable keys, even when enum ordinals change.
            List<Integer> draft = new ArrayList<>();
            for (Setting setting : Setting.values()) {
                JsonElement value = plan.getAsJsonObject().get(setting.key);
                if (value == null) draft.add(setting.def);
                else {
                    if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
                        throw new IOException("Invalid value for " + setting.key);
                    try { draft.add(Integer.parseInt(value.getAsString())); }
                    catch (NumberFormatException ex) { throw new IOException("Expected integer for " + setting.key, ex); }
                }
            }
            if (!Setting.problem(draft).isEmpty()) throw new IOException("Invalid settings");
            return List.copyOf(draft);
        }

        void save(String name, List<Integer> values, boolean replace) throws IOException {
            if (!validName(name) || !Setting.problem(values).isEmpty()) throw new IllegalArgumentException("Invalid plan");
            JsonObject plans = read();
            if (plans.has(name) != replace || !replace && plans.size() >= LIMIT)
                throw new IOException("Plan list changed or full");
            JsonObject data = new JsonObject();
            for (Setting setting : Setting.values()) data.addProperty(setting.key, setting.get(values));
            plans.add(name, data);
            write(plans);
        }

        void delete(String name) throws IOException {
            JsonObject plans = read();
            if (plans.remove(name) == null) throw new IOException("No such plan");
            write(plans);
        }
    }
}
