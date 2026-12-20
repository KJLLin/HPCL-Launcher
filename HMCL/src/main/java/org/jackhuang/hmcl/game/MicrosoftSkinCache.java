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
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Index the last usable public texture by player, without retaining a URL or session.
@NotNullByDefault
final class MicrosoftSkinCache {
    /// Minecraft texture identifiers can omit leading zeroes.
    private static final Pattern HASH = Pattern.compile("[a-f0-9]{32,64}");
    /// Root shared with the launcher's content-addressed skin store.
    private final Path root;

    /// Use the same storage location as texture downloads.
    MicrosoftSkinCache(Path root) {
        this.root = root;
    }

    /// Each Microsoft profile has its own pointer, separate from offline and third-party skins.
    private Path index(UUID id) {
        return root.resolve("microsoft").resolve(id.toString());
    }

    /// Only resolve existing local skin files. A damaged pointer must never trigger a download.
    @Nullable Path find(UUID id) {
        try {
            Path file = index(id);
            if (!Files.isRegularFile(file) || Files.size(file) > 64) return null;
            String hash = Files.readString(file);
            if (!HASH.matcher(hash).matches()) return null;
            Path skin = root.resolve(hash.substring(0, 2)).resolve(hash);
            return Files.isRegularFile(skin) ? skin : null;
        } catch (IOException e) {
            return null;
        }
    }

    /// Publish a verified skin atomically, or forget it after an explicit reset.
    void update(UUID id, @Nullable String hash) {
        Path file = index(id);
        try {
            if (hash == null) {
                Files.deleteIfExists(file);
                return;
            }
            if (!HASH.matcher(hash).matches()) return;
            if (Files.isRegularFile(file) && Files.size(file) <= 64 && hash.equals(Files.readString(file))) return;
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), "skin", ".tmp");
            try {
                Files.writeString(temp, hash);
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            LOG.warning("Could not update Microsoft avatar cache", e);
        }
    }
}
