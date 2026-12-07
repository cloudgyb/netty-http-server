package com.github.cloudgyb.http.server;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.websocketx.BinaryWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * WebSocket 会话生命周期管理：握手完成时创建 {@link WebSocketSession}，
 * 并把收到的 Text/Binary 帧转换为 {@link WebSocketMessage} 传给下游。
 * <p>
 * Ping/Pong/Close 帧已由上游的 {@link WebSocketServerProtocolHandler} 消费，
 * 这里只会收到 Text/Binary/Continuation 帧。
 *
 * @author cloudgyb
 */
public class WebSocketHandler extends SimpleChannelInboundHandler<WebSocketFrame> {
    private static final Logger log = LoggerFactory.getLogger(WebSocketHandler.class);
    private WebSocketSession session;

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) {
        if (evt instanceof WebSocketServerProtocolHandler.HandshakeComplete) {
            String uri = ((WebSocketServerProtocolHandler.HandshakeComplete) evt).requestUri();
            if (log.isDebugEnabled()) {
                log.debug("WebSocket connected! uri:{}", uri);
            }
            session = new WebSocketSession(uri, ctx.channel());
            ctx.fireUserEventTriggered(session);
            return;
        }
        ctx.fireUserEventTriggered(evt);
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, WebSocketFrame frame) {
        if (frame instanceof TextWebSocketFrame textFrame) {
            ctx.fireChannelRead(new WebSocketMessage(session, textFrame.text()));
        } else if (frame instanceof BinaryWebSocketFrame binaryFrame) {
            ctx.fireChannelRead(new WebSocketMessage(session, binaryFrame.content().retain()));
        }
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        if (session != null) {
            session.markClosed();
            if (log.isDebugEnabled()) {
                log.debug("WebSocket disconnected! sessionId:{}", session.id());
            }
        }
        ctx.fireChannelInactive();
    }
}
