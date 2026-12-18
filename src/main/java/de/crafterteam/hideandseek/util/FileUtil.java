package de.crafterteam.hideandseek.util;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class FileUtil {

    private FileUtil() {
    }

    /** Welt-Ordner kopieren – ohne Welt-IDs und Sperrdateien (sonst „doppelte Welt“). */
    public static void copyWorld(Path src, Path dst) throws IOException {
        try (Stream<Path> s = Files.walk(src)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String n = p.getFileName().toString();
                String rel = src.relativize(p).toString().replace('\\', '/');
                if (n.equals("uid.dat") || n.equals("session.lock") || rel.endsWith("data/paper/metadata.dat")) continue;
                Path target = dst.resolve(src.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    public static void delete(File folder) {
        if (folder == null || !folder.exists()) return;
        try (Stream<Path> s = Files.walk(folder.toPath())) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    /**
     * Entpackt alle Einträge unterhalb von prefix ("hello-neighbor/") nach dst. prefix leer = alles.
     * @return Anzahl Dateien
     */
    public static int unzip(InputStream in, String prefix, Path dst) throws IOException {
        int count = 0;
        Path root = dst.toAbsolutePath().normalize();
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName().replace('\\', '/');
                if (name.startsWith("__MACOSX/") || !name.startsWith(prefix)) continue;
                String rel = name.substring(prefix.length());
                if (rel.isEmpty()) continue;
                Path target = root.resolve(rel).normalize();
                if (!target.startsWith(root)) continue; // Zip-Slip
                if (e.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                Files.copy(zip, target, StandardCopyOption.REPLACE_EXISTING);
                count++;
            }
        }
        return count;
    }
}
