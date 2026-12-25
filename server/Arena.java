import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Properties;
import java.util.zip.*;

import static java.nio.file.StandardOpenOption.*;

/** Offline-only maintenance. Never removes a world or overwrites a backup. */
public final class Arena {
    public static void main(String[] args) throws IOException {
        if (args.length != 1 || !(args[0].equals("backup") || args[0].equals("new"))) {
            throw new IllegalArgumentException("Usage: java Arena.java backup | new");
        }
        Path root = Path.of("").toRealPath();
        Path properties = root.resolve("server.properties");
        Properties config = new Properties();
        if (Files.isSymbolicLink(properties)) throw new IOException("Unexpected properties link");
        try (var in = Files.newInputStream(properties)) { config.load(in); }
        String name = config.getProperty("level-name", "world");
        if (!name.matches("[A-Za-z0-9_-]{1,80}")) throw new IOException("Use a simple level-name");
        Path world = root.resolve(name);
        if (!Files.isRegularFile(world.resolve("level.dat")) || !world.toRealPath().equals(world)
                || Files.isSymbolicLink(world.resolve("session.lock")))
            throw new IOException("Not a local Minecraft world: " + name);
        try (var channel = FileChannel.open(world.resolve("session.lock"), WRITE);
             var lock = channel.tryLock()) {
            if (lock == null) throw new IOException("Stop the server first");
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            Path backups = Files.createDirectories(root.resolve("backups"));
            if (!backups.toRealPath().equals(backups)) throw new IOException("Unexpected backup location");
            Path dest = backups.resolve(name + "-" + stamp + ".zip");
            Path partial = backups.resolve(name + "-" + stamp + ".partial");
            try (var zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(partial, CREATE_NEW)))) {
                add(zip, root, world);
                add(zip, root, properties);
                add(zip, root, root.resolve("config/taczmanhunt-server.toml"));
            }
            try (var check = new ZipFile(partial.toFile())) {
                if (check.getEntry(name + "/level.dat") == null) throw new IOException("Incomplete backup");
                var entries = check.entries();
                byte[] buffer = new byte[65536];
                while (entries.hasMoreElements()) {
                    var entry = entries.nextElement();
                    CRC32 crc = new CRC32();
                    try (var stream = check.getInputStream(entry)) {
                        int n;
                        while ((n = stream.read(buffer)) != -1) crc.update(buffer, 0, n);
                    }
                    if (crc.getValue() != entry.getCrc()) throw new IOException("CRC failed: " + entry.getName());
                }
            }
            Files.move(partial, dest);
            System.out.println("Backup verified: " + dest);
            if (args[0].equals("new")) {
                String next = "arena-" + stamp;
                if (Files.exists(root.resolve(next), LinkOption.NOFOLLOW_LINKS)) throw new IOException("World exists");
                config.setProperty("level-name", next);
                Path temp = Files.createTempFile(root, "arena-", ".properties");
                try (var out = Files.newOutputStream(temp)) { config.store(out, "TaCZ Manhunt"); }
                Files.move(temp, properties, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                System.out.println("Next world: " + next + ". Original preserved: " + name);
            }
        }
    }

    static void add(ZipOutputStream zip, Path root, Path path) throws IOException {
        try (var files = Files.walk(path)) {
            for (Path f : (Iterable<Path>)files::iterator) {
                if (Files.isSymbolicLink(f) || !f.toRealPath().startsWith(root)) throw new IOException("Unexpected link: " + f);
                if (!Files.isRegularFile(f) || f.getFileName().toString().equals("session.lock")) continue;
                zip.putNextEntry(new ZipEntry(root.relativize(f).toString().replace(File.separatorChar, '/')));
                Files.copy(f, zip);
                zip.closeEntry();
            }
        }
    }
}
