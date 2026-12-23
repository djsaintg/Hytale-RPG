package dev.hytalerpg.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContentLoaderTest {
    @TempDir
    Path dir;

    @Test
    void staleWorldCopyIsReplacedAndBackedUp() throws Exception {
        Path copy = dir.resolve("content").resolve("brightvale.json");
        Files.createDirectories(copy.getParent());
        // a world copy from before content versions existed (= version 0)
        Files.writeString(copy, "{\"name\":\"old\",\"npcs\":{},\"quests\":[]}", StandardCharsets.UTF_8);
        List<String> log = new ArrayList<>();
        Content c = ContentLoader.loadOrExport(dir, "brightvale", log::add);
        assertEquals("Brightvale", c.name, "the bundled content is loaded");
        assertTrue(c.contentVersion >= 2);
        assertTrue(Files.exists(dir.resolve("content").resolve("brightvale.json.bak-v0")), "old copy kept");
        assertEquals(1, log.size());

        // same version again: left alone
        log.clear();
        ContentLoader.loadOrExport(dir, "brightvale", log::add);
        assertTrue(log.isEmpty());
    }

    @Test
    void bundledContentValidates() throws Exception {
        Content c = ContentLoader.fromResource("/content/brightvale.json");
        assertEquals(List.of(), ContentLoader.validate(c));
    }
}
