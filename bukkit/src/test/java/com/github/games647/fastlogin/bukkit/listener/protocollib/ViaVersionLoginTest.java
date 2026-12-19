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

import com.github.games647.craftapi.resolver.MojangResolver;
import com.github.games647.fastlogin.core.ProxyAgnosticMojangResolver;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.ViaManager;
import com.viaversion.viaversion.api.connection.ProtocolInfo;
import com.viaversion.viaversion.api.platform.ViaChannelHandler;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import org.bukkit.Server;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.net.InetAddress;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ViaVersionLoginTest {

    @Test
    void onlyInterceptWhenCrossingTheLoginProtocolBoundary() {
        try (MockedStatic<Via> via = mockStatic(Via.class)) {
            ViaManager manager = mock(ViaManager.class, RETURNS_DEEP_STUBS);
            via.when(Via::getManager).thenReturn(manager);
            when(manager.getInjector().getDecoderName()).thenReturn("test-decoder");
            Channel channel = mock(Channel.class, RETURNS_DEEP_STUBS);
            when(channel.pipeline().get("test-decoder")).thenReturn(null);
            assertFalse(ViaVersionLogin.isTranslated(channel));

            Decoder decoder = mock(Decoder.class, RETURNS_DEEP_STUBS);
            when(channel.pipeline().get("test-decoder")).thenReturn(decoder);
            ProtocolInfo info = decoder.connection().getProtocolInfo();
            when(info.serverProtocolVersion()).thenReturn(ProtocolVersion.v1_21_4);
            when(info.protocolVersion()).thenReturn(ProtocolVersion.v26_3);
            assertFalse(ViaVersionLogin.isTranslated(channel));
            when(info.protocolVersion()).thenReturn(ProtocolVersion.v26_4);
            assertTrue(ViaVersionLogin.isTranslated(channel));
            when(info.protocolVersion()).thenReturn(ProtocolVersion.v26_4_1);
            assertTrue(ViaVersionLogin.isTranslated(channel));
            when(info.serverProtocolVersion()).thenReturn(ProtocolVersion.v26_4);
            assertFalse(ViaVersionLogin.isTranslated(channel));
        }
    }

    @Test
    void useCurrentSessionServiceAndRespectAddressPolicyWithoutRetryingRejectedLogins() throws IOException {
        TestServer server = mock(TestServer.class);
        TestMinecraft minecraft = mock(TestMinecraft.class);
        when(server.getServer()).thenReturn(minecraft);
        TestService first = mock(TestService.class);
        TestService second = mock(TestService.class);
        when(minecraft.getSessionService()).thenReturn(first, second);
        InetAddress address = InetAddress.getLoopbackAddress();
        MojangResolver direct = mock(MojangResolver.class);
        MojangResolver proxied = mock(ProxyAgnosticMojangResolver.class);

        assertFalse(ViaVersionLogin.hasJoined(server, direct, "Alice", "one", address).isPresent());
        verify(first).hasJoinedServer("Alice", "one", address);
        assertFalse(ViaVersionLogin.hasJoined(server, proxied, "Bob", "two", address).isPresent());
        verify(second).hasJoinedServer("Bob", "two", null);
        when(second.hasJoinedServer("Carol", "three", address)).thenThrow(new IOException());
        assertThrows(IOException.class, () -> ViaVersionLogin.hasJoined(server, direct, "Carol", "three", address));
        verifyNoInteractions(direct, proxied);
    }

    private interface Decoder extends ChannelHandler, ViaChannelHandler {
    }

    public interface TestServer extends Server {
        TestMinecraft getServer();
    }

    public interface TestMinecraft {
        TestService getSessionService();
    }

    public interface TestService {
        Object hasJoinedServer(String username, String serverId, InetAddress address) throws IOException;
    }
}
