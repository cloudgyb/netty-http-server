package com.github.cloudgyb.http.server;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.http.DefaultHttpHeaders;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.BinaryWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import org.junit.Assert;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * @author cloudgyb
 */
public class WebSocketHandlerTest {

    @Test
    public void testWebSocketHandshake() {
        EmbeddedChannel channel = new EmbeddedChannel();
        channel.pipeline()
                .addLast(new HttpServerCodec())
                .addLast(new WebSocketServerProtocolHandler("/ws"))
                .addLast(new WebSocketHandler());

        List<WebSocketSession> sessions = new ArrayList<>();
        channel.pipeline().addLast(new ChannelInboundHandlerAdapter() {
            @Override
            public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
                if (evt instanceof WebSocketSession session) {
                    sessions.add(session);
                }
                ctx.fireUserEventTriggered(evt);
            }
        });

        ByteBuf buffer = Unpooled.buffer();
        buffer.writeCharSequence("GET /ws HTTP/1.1\r\n", StandardCharsets.UTF_8);
        buffer.writeCharSequence("Host: test.com\r\n", StandardCharsets.UTF_8);
        buffer.writeCharSequence("Upgrade: websocket\r\n", StandardCharsets.UTF_8);
        buffer.writeCharSequence("Connection: Upgrade\r\n", StandardCharsets.UTF_8);
        buffer.writeCharSequence("Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n", StandardCharsets.UTF_8);
        buffer.writeCharSequence("Sec-WebSocket-Version: 13\r\n", StandardCharsets.UTF_8);
        buffer.writeCharSequence("\r\n", StandardCharsets.UTF_8);
        channel.writeInbound(buffer);

        ByteBuf response = channel.readOutbound();
        Assert.assertNotNull("handshake response should be produced", response);
        Assert.assertTrue("should switch protocol",
                response.toString(StandardCharsets.UTF_8).startsWith("HTTP/1.1 101"));

        Assert.assertEquals("one session should be fired", 1, sessions.size());
        Assert.assertTrue(sessions.get(0).isOpen());

        channel.finishAndReleaseAll();
    }

    @Test
    public void testWebSocketHandlerFrames() {
        EmbeddedChannel channel = new EmbeddedChannel(new WebSocketHandler());

        List<WebSocketMessage> messages = new ArrayList<>();
        channel.pipeline().addLast(new ChannelInboundHandlerAdapter() {
            @Override
            public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
                if (msg instanceof WebSocketMessage message) {
                    messages.add(message);
                } else {
                    ctx.fireChannelRead(msg);
                }
            }
        });

        // 模拟握手完成事件，触发会话创建
        channel.pipeline().fireUserEventTriggered(
                new WebSocketServerProtocolHandler.HandshakeComplete("/ws", new DefaultHttpHeaders(), null));

        channel.writeInbound(new TextWebSocketFrame("hello"));
        channel.writeInbound(new BinaryWebSocketFrame(Unpooled.copiedBuffer("world", StandardCharsets.UTF_8)));

        Assert.assertEquals(2, messages.size());

        WebSocketMessage textMsg = messages.get(0);
        Assert.assertTrue(textMsg.isText());
        Assert.assertEquals("hello", textMsg.text());
        Assert.assertNotNull(textMsg.session());

        WebSocketMessage binaryMsg = messages.get(1);
        Assert.assertFalse(binaryMsg.isText());
        Assert.assertEquals("world", binaryMsg.binary().toString(StandardCharsets.UTF_8));
        Assert.assertSame(textMsg.session(), binaryMsg.session());
        binaryMsg.binary().release();

        // 会话发送
        textMsg.session().sendText("pong");
        TextWebSocketFrame out = channel.readOutbound();
        Assert.assertNotNull(out);
        Assert.assertEquals("pong", out.text());
        out.release();

        channel.finishAndReleaseAll();
    }
}
