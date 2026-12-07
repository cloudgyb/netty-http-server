package com.github.cloudgyb.http.server;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.http.*;
import io.netty.handler.ssl.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.CountDownLatch;

public class HttpServer {
    private final static Logger logger = LoggerFactory.getLogger(HttpServer.class);
    private final static String WEBSOCKET_PATH = "/ws";
    private final int port;
    private final String host;
    private volatile boolean isRunning = false;
    private final boolean useTls;
    private final HttpVersionEnum httpVersion;
    private MultiThreadIoEventLoopGroup bossEventLoopGroup;
    private MultiThreadIoEventLoopGroup workEventLoopGroup;
    private final ChannelInitializer<NioSocketChannel> channelInitializer;

    public HttpServer(int port) {
        this("0.0.0.0", port, HttpVersionEnum.HTTP1_1);
    }

    public HttpServer(String host, int port, HttpVersionEnum httpVersion) {
        this(host, port, httpVersion.equals(HttpVersionEnum.H2), httpVersion);
    }


    public HttpServer(String host, int port, boolean useTls, HttpVersionEnum httpVersion) {
        this.useTls = useTls;
        this.host = host;
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("The legal range of the port is from 1 to 65535.");
        }
        this.port = port;
        this.httpVersion = httpVersion;

        ChannelInitializer<NioSocketChannel> channelInitializer;
        if (httpVersion.equals(HttpVersionEnum.HTTP1_1)) {
            Http11ChannelInitializer http11ChannelInitializer = new Http11ChannelInitializer(useTls);
            http11ChannelInitializer.setWebsocketPaths(WEBSOCKET_PATH);
            channelInitializer = http11ChannelInitializer;
        } else if (httpVersion.equals(HttpVersionEnum.H2C)) {
            Http20ChannelInitializer http20ChannelInitializer = new Http20ChannelInitializer(false);
            http20ChannelInitializer.setWebsocketPaths(WEBSOCKET_PATH);
            channelInitializer = http20ChannelInitializer;
        } else if (httpVersion.equals(HttpVersionEnum.H2)) {
            Http20ChannelInitializer http20ChannelInitializer = new Http20ChannelInitializer(true);
            http20ChannelInitializer.setWebsocketPaths(WEBSOCKET_PATH);
            channelInitializer = http20ChannelInitializer;
        } else {
            throw new RuntimeException("Unsupported Http Version!");
        }
        this.channelInitializer = channelInitializer;
    }

    public void start() {
        if (isRunning) {
            return;
        }
        synchronized (this) {
            if (isRunning) {
                return;
            }
            isRunning = true;
            IoHandlerFactory ioHandlerFactory = NioIoHandler.newFactory();
            int workerThreads = Runtime.getRuntime().availableProcessors() * 2;
            bossEventLoopGroup = new MultiThreadIoEventLoopGroup(1, ioHandlerFactory);
            workEventLoopGroup = new MultiThreadIoEventLoopGroup(workerThreads, ioHandlerFactory);

            ServerBootstrap serverBootstrap = new ServerBootstrap();
            serverBootstrap.channel(NioServerSocketChannel.class)
                    .group(bossEventLoopGroup, workEventLoopGroup)
                    .childHandler(this.channelInitializer)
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

        }
    }

    public void shutdown() {
        if (isRunning) {
            synchronized (this) {
                if (isRunning) {
                    isRunning = false;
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
                    } catch (Exception ignore) {
                    }
                }
            }
        }
    }

    public HttpVersionEnum getHttpVersion() {
        return httpVersion;
    }

    public boolean isUseTls() {
        return useTls;
    }

    public boolean isRunning() {
        return isRunning;
    }
}
