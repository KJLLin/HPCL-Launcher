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

import org.jackhuang.hmcl.setting.GameDirectoryID;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/// Regression checks for shell-safe, authenticated launch shortcuts.
@NotNullByDefault
class LaunchShortcutTest {
    /// Preserve Chinese names and shell punctuation without passing credentials.
    @Test
    void roundTripsWorldAndVersion() {
        var directory = GameDirectoryID.generate();
        var target = new LaunchShortcut(directory, "中文 1.20", "世界 $(touch bad) & ' %PATH%");
        assertEquals(target, LaunchShortcut.parse(target.argument()));
        var plain = new LaunchShortcut(directory, "1.20", null);
        assertEquals(plain, LaunchShortcut.parse(plain.argument()));
        Path base = Path.of("测试 100% & it's");
        for (String format : List.of("bat", "ps1", "sh", "command")) {
            String script = target.script(format, base, base.resolve("java"), base.resolve("HPCL.jar"));
            assertTrue(script.contains("--hpcl-launch=" + target.argument()));
            assertFalse(script.contains("touch bad"));
            assertFalse(script.contains("accessToken"));
            assertTrue(script.contains("HPCL.jar"));
        }
    }

    /// A command-line target cannot name an arbitrary path.
    @Test
    void rejectsPathTraversal() {
        var directory = GameDirectoryID.generate();
        for (String invalid : List.of("..", "a/b", "a\\b", "C:world", "name\nworld"))
            assertThrows(IllegalArgumentException.class, () -> new LaunchShortcut(directory, "game", invalid));
        assertThrows(IllegalArgumentException.class, () -> LaunchShortcut.parse("broken"));
    }
}
