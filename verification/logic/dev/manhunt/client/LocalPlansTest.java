package dev.manhunt.client;

import com.google.gson.JsonParser;
import dev.manhunt.Setting;
import dev.manhunt.client.LocalPlans.Book;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static dev.manhunt.Setting.*;

/** Standalone Java 21 checks. Book takes an isolated path and never asks NeoForge for an instance. */
public final class LocalPlansTest {
    private static final List<Integer> STANDARD = Setting.preset(Preset.STANDARD);
    private static final List<Integer> BLITZ = Setting.preset(Preset.BLITZ);
    private static final String NAME = "反猎杀 · 组队练习";
    private static final int FILE_LIMIT = 128 * 1024;
    private static int checks;

    @FunctionalInterface
    private interface Action { void run() throws IOException; }

    public static void main(String[] args) throws IOException {
        Path root = Files.createTempDirectory("manhunt-plans-test-");
        Path path = root.resolve("config").resolve("taczmanhunt-plans.json");
        try {
            roundTrip(path);
            validateWrites(path);
            capacity(path);
            migration(path);
            invalidEntries(path);
            damagedBooks(path);
            sizeLimit(path);
            try (var files = Files.list(path.getParent())) {
                check(files.toList().equals(List.of(path)), "unexpected files after save or failed write");
            }
        } finally {
            Files.deleteIfExists(path);
            Files.deleteIfExists(path.getParent());
            Files.deleteIfExists(root);
        }
        System.out.println("PASS LocalPlansTest: 7 scenarios, " + checks + " checks");
    }

    private static void check(boolean result, String reason) {
        if (!result) throw new AssertionError(reason);
        checks++;
    }

    private static void rejects(Class<? extends Exception> expected, Action action) {
        try {
            action.run();
        } catch (Exception ex) {
            if (!expected.isInstance(ex)) throw new AssertionError("Expected " + expected.getSimpleName(), ex);
            checks++;
            return;
        }
        throw new AssertionError("Expected " + expected.getSimpleName());
    }

    private static void roundTrip(Path path) throws IOException {
        Book writer = new Book(path);
        check(writer.names().isEmpty() && Files.notExists(path), "first read created a file");
        rejects(IOException.class, () -> writer.load(NAME));
        rejects(IOException.class, () -> writer.delete(NAME));
        rejects(IOException.class, () -> writer.save(NAME, STANDARD, true));
        check(Files.notExists(path), "invalid request created a file");
        var draft = new ArrayList<>(BLITZ);
        draft.set(COUNTER.ordinal(), 1);
        draft.set(HUNTER_LIVES.ordinal(), 2);
        draft.set(REVERSE_TRACK.ordinal(), 3);
        draft.set(ALERT.ordinal(), 2);
        draft.set(ALERT_RADIUS.ordinal(), 88);
        draft.set(BOTS.ordinal(), 1);
        draft.set(BOT_HUNTERS.ordinal(), 3);
        draft.set(COST.ordinal(), 145);
        draft.set(DAMAGE.ordinal(), 80);
        List<Integer> expected = List.copyOf(draft);
        writer.save(NAME, draft, false);
        draft.clear();
        var root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        check(root.get("format").toString().equals("1"), "format marker");
        var row = root.getAsJsonObject("plans").getAsJsonObject(NAME);
        check(row.size() == Setting.values().length, "missing or additional fields");
        for (Setting key : Setting.values())
            check(row.get(key.key).toString().equals(Integer.toString(key.get(expected))), key.key);

        Book reopened = new Book(path);
        check(reopened.names().equals(List.of(NAME)), "Unicode name after reopen");
        List<Integer> read = reopened.load(NAME);
        check(read.equals(expected), "saved settings after reopen");
        rejects(UnsupportedOperationException.class, () -> read.set(0, 0));
        rejects(UnsupportedOperationException.class, () -> reopened.names().clear());
        reopened.save(NAME, STANDARD, true);
        check(writer.load(NAME).equals(STANDARD), "stale plan cache after another session replaced a plan");
    }

    private static void validateWrites(Path path) throws IOException {
        Book book = new Book(path);
        byte[] before = Files.readAllBytes(path);
        for (String invalid : Arrays.asList(null, "", "  ", " leading", "trailing ", "A".repeat(25),
                "line\nbreak", "§4red", "format\u200bchar")) {
            check(!LocalPlans.validName(invalid), "invalid name allowed");
            rejects(IllegalArgumentException.class, () -> book.save(invalid, STANDARD, false));
        }
        rejects(IllegalArgumentException.class, () -> book.save(NAME, List.of(), true));
        var bad = new ArrayList<>(STANDARD);
        bad.set(COUNTER.ordinal(), 1);
        rejects(IllegalArgumentException.class, () -> book.save(NAME, bad, true));
        rejects(IOException.class, () -> book.save(NAME, BLITZ, false));
        check(Arrays.equals(before, Files.readAllBytes(path)), "failed write changed existing plans");
        String maxName = "练".repeat(24);
        book.save(maxName, STANDARD, false);
        check(book.load(maxName).equals(STANDARD), "24-character name");
        String literal = "practice/round \"A\"";
        book.save(literal, BLITZ, false);
        check(book.load(literal).equals(BLITZ), "names are literal JSON keys");
    }

    private static void capacity(Path path) throws IOException {
        Book book = new Book(path);
        check(LocalPlans.LIMIT == 12, "slot count");
        while (book.names().size() < LocalPlans.LIMIT) book.save("slot-" + book.names().size(), BLITZ, false);
        var order = book.names();
        byte[] before = Files.readAllBytes(path);
        rejects(IOException.class, () -> book.save("extra", STANDARD, false));
        check(Arrays.equals(before, Files.readAllBytes(path)), "full book changed");
        book.save(NAME, BLITZ, true);
        check(new Book(path).load(NAME).equals(BLITZ) && book.names().equals(order), "replace while full");
        book.delete(NAME);
        rejects(IOException.class, () -> book.delete(NAME));
        rejects(IOException.class, () -> book.save(NAME, STANDARD, true));
        book.save("extra", STANDARD, false);
        check(book.names().size() == 12 && book.names().getLast().equals("extra"), "reuse freed slot");
    }

    private static void migration(Path path) throws IOException {
        Files.writeString(path, """
                {"format":1,"plans":{"旧方案":{"futureOption":17,"maxHP":145,"durationSeconds":600}}}
                """);
        Book book = new Book(path);
        var expected = new ArrayList<>(STANDARD);
        expected.set(HEALTH.ordinal(), 145);
        expected.set(DURATION.ordinal(), 600);
        check(book.load("旧方案").equals(expected), "stable keys, new settings use defaults");
        book.save(NAME, STANDARD, false);
        check(Files.readString(path).contains("futureOption"), "unrelated plan lost unknown fields");
    }

    private static void invalidEntries(Path path) throws IOException {
        for (String row : List.of("null", "[]", "1", "{\"maxHP\":null}", "{\"maxHP\":true}",
                "{\"maxHP\":\"100\"}", "{\"maxHP\":100.5}", "{\"maxHP\":2147483648}",
                "{\"maxHP\":19}", "{\"counterHunt\":1}", "{\"hunterAlert\":3}",
                "{\"signalDelaySeconds\":20}", "{\"botsEnabled\":1,\"botHunters\":0}")) {
            String raw = "{\"format\":1,\"plans\":{\"invalid\":" + row + ",\"valid\":{}}}";
            Files.writeString(path, raw);
            Book book = new Book(path);
            rejects(IOException.class, () -> book.load("invalid"));
            check(book.load("valid").equals(STANDARD) && Files.readString(path).equals(raw),
                    "bad entry affected sibling or rewrote file");
        }
    }

    private static void damagedBooks(Path path) throws IOException {
        var tooMany = new com.google.gson.JsonObject();
        for (int i = 0; i <= LocalPlans.LIMIT; i++) tooMany.addProperty("slot-" + i, i);
        for (String raw : List.of("", "{", "null", "[]", "{}", "{\"format\":1}", "{\"plans\":{}}",
                "{\"format\":2,\"plans\":{}}", "{\"format\":\"1\",\"plans\":{}}",
                "{\"format\":1,\"plans\":[]}", "{\"format\":1,\"plans\":{\" \":{}}}",
                "{\"format\":1,\"plans\":" + tooMany + "}")) {
            Files.writeString(path, raw);
            assertProtected(path);
        }
        Files.write(path, new byte[]{(byte)0xff, (byte)0xff});
        assertProtected(path);
        rejects(IOException.class, () -> new Book(path.getParent()).names());
    }

    private static void assertProtected(Path path) throws IOException {
        Book book = new Book(path);
        byte[] before = Files.readAllBytes(path);
        rejects(IOException.class, book::names);
        rejects(IOException.class, () -> book.save(NAME, STANDARD, false));
        rejects(IOException.class, () -> book.delete(NAME));
        check(Arrays.equals(before, Files.readAllBytes(path)), "damaged file was overwritten");
    }

    private static void sizeLimit(Path path) throws IOException {
        String prefix = "{\"format\":1,\"plans\":{\"old\":{\"future\":\"";
        String suffix = "\"}}}";
        String raw = prefix + "x".repeat(FILE_LIMIT - prefix.length() - suffix.length()) + suffix;
        Files.writeString(path, raw);
        Book book = new Book(path);
        check(book.names().equals(List.of("old")), "read at exact byte limit");
        rejects(IOException.class, () -> book.save(NAME, STANDARD, false));
        check(Files.readString(path).equals(raw), "oversized write replaced valid file");
        Files.writeString(path, raw + " ");
        assertProtected(path);
    }
}
