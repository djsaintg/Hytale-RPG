package dev.hytalerpg.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/** One JSON file per player under {@code <data>/players/}. Writes go to a temp file first. */
public final class PlayerStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Logger LOG = Logger.getLogger("HytaleRPG");

    private final Path dir;
    private final Map<UUID, PlayerState> loaded = new ConcurrentHashMap<>();

    public PlayerStore(Path dataDir) {
        this.dir = dataDir.resolve("players");
    }

    public PlayerState get(UUID id) {
        return loaded.computeIfAbsent(id, this::read);
    }

    private PlayerState read(UUID id) {
        Path f = dir.resolve(id + ".json");
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                PlayerState s = GSON.fromJson(r, PlayerState.class);
                if (s != null) {
                    return s;
                }
            } catch (IOException | RuntimeException e) {
                LOG.log(Level.WARNING, "Could not read " + f + ", starting fresh", e);
            }
        }
        return new PlayerState();
    }

    public void save(UUID id) {
        PlayerState s = loaded.get(id);
        if (s == null) {
            return;
        }
        try {
            Files.createDirectories(dir);
            Path tmp = dir.resolve(id + ".json.tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(s, w);
            }
            Files.move(tmp, dir.resolve(id + ".json"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Could not save player " + id, e);
        }
    }

    public void saveAll() {
        loaded.keySet().forEach(this::save);
    }

    public void unload(UUID id) {
        save(id);
        loaded.remove(id);
    }

    /** Start over (admin command). */
    public void reset(UUID id) {
        loaded.put(id, new PlayerState());
        save(id);
    }
}
