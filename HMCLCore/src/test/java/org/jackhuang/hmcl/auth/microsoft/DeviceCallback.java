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
package org.jackhuang.hmcl.auth.microsoft;

import org.jackhuang.hmcl.auth.OAuth;
import org.jetbrains.annotations.NotNullByDefault;

/// Records device-flow events without opening a real browser.
@NotNullByDefault
final class DeviceCallback implements OAuth.Callback {
    /// The address presented for manual code entry.
    String verification = "";
    /// The address supplied to the browser.
    String browser = "";
    /// Whether the token exchange succeeded.
    boolean completed;

    /// Device authorization must not request a browser callback server.
    @Override
    public OAuth.Session startServer() {
        throw new AssertionError();
    }

    /// Capture the verification URL issued by the fixture.
    @Override
    public void grantDeviceCode(String code, String uri) {
        verification = uri;
    }

    /// Capture successful authorization.
    @Override
    public void loginCompletedDeviceCode() {
        completed = true;
    }

    /// Capture the browser target.
    @Override
    public void openBrowser(OAuth.GrantFlow flow, String url) {
        browser = url;
    }

    /// Synthetic value for the loopback test server.
    @Override
    public String getClientId() {
        return "fixture";
    }
}
