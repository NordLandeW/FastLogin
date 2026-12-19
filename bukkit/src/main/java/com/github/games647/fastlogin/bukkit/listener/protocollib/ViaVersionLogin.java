/*
 * SPDX-License-Identifier: MIT
 *
 * The MIT License (MIT)
 *
 * Copyright (c) 2015-2024 games647 and contributors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package com.github.games647.fastlogin.bukkit.listener.protocollib;

import com.comphenix.protocol.wrappers.WrappedGameProfile;
import com.github.games647.craftapi.model.auth.Verification;
import com.github.games647.craftapi.model.skin.SkinProperty;
import com.github.games647.craftapi.model.skin.Textures;
import com.github.games647.craftapi.resolver.MojangResolver;
import com.github.games647.fastlogin.core.ProxyAgnosticMojangResolver;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.ProtocolInfo;
import com.viaversion.viaversion.api.platform.ViaChannelHandler;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import org.bukkit.Server;

import java.io.IOException;
import java.net.InetAddress;
import java.util.Optional;

final class ViaVersionLogin {

    private ViaVersionLogin() {
    }

    static boolean isSupported() {
        // Older installations need neither this hook nor the new Via API types.
        try {
            Class.forName("com.viaversion.viaversion.api.protocol.version.ProtocolVersion").getField("v26_4");
            return true;
        } catch (ClassNotFoundException | NoSuchFieldException unavailable) {
            return false;
        }
    }

    static boolean isTranslated(Channel channel) {
        // Login has no player UUID yet. ProtocolLib sees the server version, not the original handshake.
        ChannelHandler decoder = channel.pipeline().get(Via.getManager().getInjector().getDecoderName());
        if (!(decoder instanceof ViaChannelHandler)) {
            return false;
        }

        ProtocolInfo info = ((ViaChannelHandler) decoder).connection().getProtocolInfo();
        return info.protocolVersion().newerThanOrEqualTo(ProtocolVersion.v26_4)
                && info.serverProtocolVersion().olderThan(ProtocolVersion.v26_4);
    }

    static Optional<Verification> hasJoined(Server server, MojangResolver resolver, String username,
                                            String serverId, InetAddress address) throws IOException {
        // ViaVersion redirects the server's hasJoinedServer call to the session the client actually joined.
        // It installs that service lazily during login, so never cache the service or retry via a direct lookup.
        try {
            Object minecraft = server.getClass().getMethod("getServer").invoke(server);
            Object service = minecraft.getClass().getMethod("getSessionService").invoke(minecraft);
            InetAddress checkAddress = resolver instanceof ProxyAgnosticMojangResolver ? null : address;
            Object result = service.getClass()
                    .getMethod("hasJoinedServer", String.class, String.class, InetAddress.class)
                    .invoke(service, username, serverId, checkAddress);
            if (result == null) {
                return Optional.empty();
            }

            WrappedGameProfile profile = WrappedGameProfile.fromHandle(result.getClass().getMethod("profile")
                    .invoke(result));
            if (profile.getUUID() == null || !username.equalsIgnoreCase(profile.getName())) {
                return Optional.empty();
            }

            SkinProperty[] skins = profile.getProperties().get(Textures.KEY).stream()
                    .map(property -> new SkinProperty(property.getValue(), property.getSignature()))
                    .toArray(SkinProperty[]::new);
            return Optional.of(new Verification(profile.getUUID(), profile.getName(), skins));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            throw new IOException("Failed to verify the translated login using the server session service", ex);
        }
    }
}
