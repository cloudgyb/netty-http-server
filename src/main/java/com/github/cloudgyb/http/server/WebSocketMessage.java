package com.github.cloudgyb.http.server;

import io.netty.buffer.ByteBuf;

/**
 * WebSocket 收到的一条消息（文本或二进制），携带来源 {@link WebSocketSession}。
 * <p>
 * 文本消息通过 {@link #text()} 获取内容；二进制消息通过 {@link #binary()} 获取
 * 其 {@link ByteBuf}（该缓冲由本条消息持有，消费方用完需 {@code release()}）。
 *
 * @author cloudgyb
 */
public final class WebSocketMessage {
    public enum Type {
        TEXT, BINARY
    }

    private final WebSocketSession session;
    private final Type type;
    private final String text;
    private final ByteBuf binary;

    WebSocketMessage(WebSocketSession session, String text) {
        this.session = session;
        this.type = Type.TEXT;
        this.text = text;
        this.binary = null;
    }

    WebSocketMessage(WebSocketSession session, ByteBuf binary) {
        this.session = session;
        this.type = Type.BINARY;
        this.text = null;
        this.binary = binary;
    }

    public WebSocketSession session() {
        return session;
    }

    public Type type() {
        return type;
    }

    public boolean isText() {
        return type == Type.TEXT;
    }

    public String text() {
        return text;
    }

    public ByteBuf binary() {
        return binary;
    }
}
