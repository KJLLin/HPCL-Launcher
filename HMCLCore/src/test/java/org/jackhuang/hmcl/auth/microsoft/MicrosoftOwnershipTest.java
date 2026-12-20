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

import org.jackhuang.hmcl.auth.AuthenticationException;
import org.jackhuang.hmcl.auth.CredentialExpiredException;
import org.jackhuang.hmcl.auth.OAuth;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftService.MinecraftJavaEditionLicenseNotFoundException;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftService.MinecraftLicense;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftService.MinecraftLicenseItem;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/// Exercises the launch checks without calling Microsoft or using real account data.
@NotNullByDefault
class MicrosoftOwnershipTest {
    /// A successful store response alone must never grant a license.
    @Test
    void rejectsMissingEmptyAndUnrelatedItems() {
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class, () -> MicrosoftService.requireOwnership(null));
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class,
                () -> MicrosoftService.requireOwnership(new MinecraftLicense(List.of(), "", "")));
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class,
                () -> MicrosoftService.requireOwnership(license("game_other")));
    }

    /// Verify an explicit Java Edition entitlement.
    @Test
    void acceptsJavaGame() throws AuthenticationException {
        MicrosoftService.requireOwnership(license("game_minecraft"));
    }

    /// A session that succeeded once still has to pass the next live check.
    @Test
    void rejectsRevokedOwnershipAndOfflineFallback() throws AuthenticationException {
        var account = new MicrosoftAccount(new RevokedService(), OAuth.GrantFlow.DEVICE);
        assertThrows(MinecraftJavaEditionLicenseNotFoundException.class, account::verifyForLaunch);
        assertThrows(CredentialExpiredException.class, account::playOffline);
    }

    /// Constructs a store fixture with one item.
    private static MinecraftLicense license(String name) {
        return new MinecraftLicense(List.of(new MinecraftLicenseItem(name, "")), "", "");
    }

    /// Simulates loss of access between login and launching.
    @NotNullByDefault
    private static final class RevokedService extends MicrosoftService {
        /// Authentication and validation are both supplied locally.
        RevokedService() {
            super(new DeviceCallback());
        }

        /// Provide a session whose expiration alone would otherwise allow play.
        @Override
        public MicrosoftSession authenticate(OAuth.GrantFlow flow) {
            return new MicrosoftSession("Bearer", "fixture", Long.MAX_VALUE, "fixture",
                    new MicrosoftSession.User("fixture"), new MicrosoftSession.GameProfile(UUID.randomUUID(), "Player"));
        }

        /// Deny launch even though the token has time left.
        @Override
        boolean validate(MicrosoftSession session) throws AuthenticationException {
            throw new MinecraftJavaEditionLicenseNotFoundException();
        }
    }
}
