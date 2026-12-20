/*
 * Hello Minecraft! Launcher
 * Copyright (C) 2026  huangyuhui <huanghongxun2008@126.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.jackhuang.hmcl.game;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/// Exercise the disk index with separate cache instances and no network.
@NotNullByDefault
class MicrosoftSkinCacheTest {
    /// Create an existing texture in the same layout used by the download task.
    private static Path skin(Path root, String hash) throws IOException {
        return Files.createFile(Files.createDirectories(root.resolve(hash.substring(0, 2))).resolve(hash));
    }

    /// Missing profile responses leave each player's last successful skin intact.
    @Test
    void restartAndSwitch(@TempDir Path root) throws IOException {
        var cache = new MicrosoftSkinCache(root);
        var one = UUID.randomUUID();
        var two = UUID.randomUUID();
        var a = skin(root, "a".repeat(64));
        var b = skin(root, "b".repeat(63));
        cache.update(one, a.getFileName().toString());
        cache.update(two, b.getFileName().toString());
        var restarted = new MicrosoftSkinCache(root);
        assertEquals(a, restarted.find(one));
        assertEquals(b, restarted.find(two));
        assertNull(restarted.find(UUID.randomUUID()));
    }

    /// A skin change replaces the prior pointer; reset removes only the index.
    @Test
    void replaceAndReset(@TempDir Path root) throws IOException {
        var cache = new MicrosoftSkinCache(root);
        var id = UUID.randomUUID();
        var a = skin(root, "1".repeat(64));
        var b = skin(root, "2".repeat(64));
        cache.update(id, a.getFileName().toString());
        cache.update(id, b.getFileName().toString());
        assertEquals(b, cache.find(id));
        cache.update(id, null);
        assertNull(cache.find(id));
        assertTrue(Files.exists(b));
    }

    /// Ignore missing files and malformed pointers without trying to resolve a URL.
    @Test
    void damagedIndex(@TempDir Path root) throws IOException {
        var cache = new MicrosoftSkinCache(root);
        var id = UUID.randomUUID();
        cache.update(id, "c".repeat(64));
        assertNull(cache.find(id));
        Files.writeString(root.resolve("microsoft").resolve(id.toString()), "../outside");
        assertNull(cache.find(id));
    }
}
