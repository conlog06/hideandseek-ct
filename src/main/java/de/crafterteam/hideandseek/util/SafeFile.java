package de.crafterteam.hideandseek.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Dateien sicher schreiben: erst in eine .tmp-Datei, dann austauschen – ein Absturz mitten im Schreiben zerstört nichts.
 * Zwei gleichzeitige Speichervorgänge kommen sich nicht in die Quere, und ein älterer Stand überschreibt nie einen neueren.
 */
public final class SafeFile {

    private static final AtomicLong SEQ = new AtomicLong();
    private static final Map<Path, Long> WRITTEN = new HashMap<>();

    private SafeFile() {
    }

    /** Beim Erzeugen der Daten (Hauptthread) holen – bestimmt die Reihenfolge. */
    public static long ticket() {
        return SEQ.incrementAndGet();
    }

    public static void write(Path file, String data, long ticket) throws IOException {
        Path target = file.toAbsolutePath();
        synchronized (WRITTEN) {
            if (WRITTEN.getOrDefault(target, 0L) > ticket) return;
            Files.createDirectories(target.getParent());
            Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
            Files.writeString(tmp, data, StandardCharsets.UTF_8);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            WRITTEN.put(target, ticket);
        }
    }
}
