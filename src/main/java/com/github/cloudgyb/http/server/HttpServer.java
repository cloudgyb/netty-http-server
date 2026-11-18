package com.github.cloudgyb.http.server;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.http.*;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.util.ReferenceCountUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Scanner;
import java.util.concurrent.CountDownLatch;

public class HttpServer {
    private final static Logger logger = LoggerFactory.getLogger(HttpServer.class);
    private final static String WEBSOCKET_PATH = "/ws";

    public static void main(String[] args) {
        String host = "0.0.0.0";
        int port = 80;
        ServerBootstrap serverBootstrap = new ServerBootstrap();
        IoHandlerFactory ioHandlerFactory = NioIoHandler.newFactory();
        int workerThreads = Runtime.getRuntime().availableProcessors() * 2;

        MultiThreadIoEventLoopGroup bossEventLoopGroup = new MultiThreadIoEventLoopGroup(1, ioHandlerFactory);
        MultiThreadIoEventLoopGroup workEventLoopGroup = new MultiThreadIoEventLoopGroup(workerThreads, ioHandlerFactory);

        serverBootstrap.channel(NioServerSocketChannel.class)
                .group(bossEventLoopGroup, workEventLoopGroup)
                .childHandler(new ChannelInitializer<NioSocketChannel>() {
                    @Override
                    protected void initChannel(NioSocketChannel nioSocketChannel) {
                        nioSocketChannel.pipeline()
                                .addLast(new HttpServerCodec())
                                .addLast(new WebSocketServerProtocolHandler(WEBSOCKET_PATH))
                                .addLast(new HttpServerHandler())
                                .addLast(new WebSocketHandler())
                                .addLast(new ChannelInboundHandlerAdapter() {
                                    @Override
                                    public void channelRead(ChannelHandlerContext ctx, Object msg) {
                                        if (msg instanceof NettyRequest request) {
                                            logger.info("Received HTTP request: {}", request);
                                            ctx.close();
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
                                });
                    }
                })
                .option(ChannelOption.SO_BACKLOG, 1024)
                .bind(host, port)
                .addListener(future -> {
                    if (future.isSuccess()) {
                        logger.info("Http Server listen at {}:{}", host, port);
                    } else {
                        Throwable cause = future.cause();
                        logger.error("Http Server start failed!", cause);
                        System.exit(1);
                    }
                });
        Scanner scanner = new Scanner(System.in);
        while (scanner.hasNext()) {
            String next = scanner.next();
            if (next.equals("shutdown")) {
                CountDownLatch countDownLatch = new CountDownLatch(2);
                workEventLoopGroup
                        .shutdownGracefully()
                        .addListener(future -> {
                            if (future.isDone()) {
                                countDownLatch.countDown();
                            }
                        });
                bossEventLoopGroup
                        .shutdownGracefully()
                        .addListener(future -> {
                            if (future.isDone()) {
                                countDownLatch.countDown();
                            }
                        });
                try {
                    countDownLatch.await();
                    logger.info("Http Server stopped!");
                    break;
                } catch (Exception ignore) {
                }
            }
        }
    }
}
