package com.github.cloudgyb.http.server;

import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.codec.http.*;
import io.netty.util.ReferenceCountUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;

/**
 * http router
 *
 * @author cloudgyb
 * @since 2026/12/6 18:30
 */
public class HttpRouter extends ChannelInboundHandlerAdapter {
    private final Logger logger = LoggerFactory.getLogger(getClass());

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) {
        if (msg instanceof NettyRequest request) {
            logger.info("Received HTTP request: {}", request);
            byte[] bytes = "hello".getBytes(StandardCharsets.UTF_8);
            FullHttpResponse response = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1,
                    HttpResponseStatus.OK, Unpooled.wrappedBuffer(bytes));
            response.headers()
                    .set(HttpHeaderNames.CONTENT_LENGTH, bytes.length)
                    .set(HttpHeaderNames.CONTENT_TYPE, HttpHeaderValues.TEXT_HTML);
            ctx.writeAndFlush(response);
            //ctx.close();
        } else if (msg instanceof WebSocketMessage wsMsg) {
            if (wsMsg.isText()) {
                logger.info("WebSocket[{}] text: {}", wsMsg.session().id(), wsMsg.text());
            } else {
                logger.info("WebSocket[{}] binary: {} bytes",
                        wsMsg.session().id(), wsMsg.binary().readableBytes());
                ReferenceCountUtil.release(wsMsg.binary());
            }
            // WebSocket 连接保持不断开
        }
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) {
        if (evt instanceof WebSocketSession session) {
            logger.info("WebSocket connected: {}", session.id());
        }
        ctx.fireUserEventTriggered(evt);
    }
}
