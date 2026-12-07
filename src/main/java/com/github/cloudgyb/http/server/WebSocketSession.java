package com.github.cloudgyb.http.server;

import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.handler.codec.http.websocketx.BinaryWebSocketFrame;
import io.netty.handler.codec.http.websocketx.CloseWebSocketFrame;
import io.netty.handler.codec.http.websocketx.PingWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketCloseStatus;
import io.netty.util.AttributeKey;

/**
 * 一条 WebSocket 连接会话，供下游业务 handler 使用。
 * <p>
 * 会话在握手完成时由 {@link WebSocketHandler} 创建，并通过 user event 传给下游；
 * 下游也可通过 {@code channel.attr(WebSocketSession.KEY).get()} 获取。
 *
 * @author cloudgyb
 */
public class WebSocketSession {
    public static final AttributeKey<WebSocketSession> KEY =
            AttributeKey.valueOf(WebSocketSession.class, "session");

    private final Channel channel;
    private volatile boolean open = true;
    private final String uri;

    public WebSocketSession(String uri, Channel channel) {
        this.channel = channel;
        this.uri = uri;
        channel.attr(KEY).set(this);
    }

    public String id() {
        return channel.id().asShortText();
    }

    public String getUri() {
        return uri;
    }

    public String remoteAddress() {
        return channel.remoteAddress().toString();
    }

    public boolean isOpen() {
        return open && channel.isOpen();
    }

    public ChannelFuture sendText(String text) {
        return channel.writeAndFlush(new TextWebSocketFrame(text));
    }

    /**
     * 发送二进制消息；传入缓冲的所有权会转移给帧，调用方此后不应再读写该缓冲。
     */
    public ChannelFuture sendBinary(ByteBuf data) {
        return channel.writeAndFlush(new BinaryWebSocketFrame(data));
    }

    public ChannelFuture ping() {
        return channel.writeAndFlush(new PingWebSocketFrame());
    }

    public ChannelFuture close() {
        return close(WebSocketCloseStatus.NORMAL_CLOSURE.code(),
                WebSocketCloseStatus.NORMAL_CLOSURE.reasonText());
    }

    public ChannelFuture close(int statusCode, String reason) {
        open = false;
        return channel.writeAndFlush(new CloseWebSocketFrame(statusCode, reason))
                .addListener(ChannelFutureListener.CLOSE);
    }

    void markClosed() {
        open = false;
    }
}
