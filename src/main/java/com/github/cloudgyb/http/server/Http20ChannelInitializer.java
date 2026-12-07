package com.github.cloudgyb.http.server;

import io.netty.channel.*;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.codec.http2.Http2FrameCodec;
import io.netty.handler.codec.http2.Http2FrameCodecBuilder;
import io.netty.handler.codec.http2.Http2MultiplexHandler;
import io.netty.handler.codec.http2.Http2StreamFrameToHttpObjectCodec;
import io.netty.handler.ssl.*;
import io.netty.pkitesting.CertificateBuilder;
import io.netty.pkitesting.X509Bundle;

import javax.net.ssl.SSLException;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.List;

import static java.time.temporal.ChronoUnit.DAYS;

/**
 * h2 channel Initializer.<p>
 * It is shared, so only one global instance is needed.
 *
 * @author cloudgyb
 * @since 2026/12/6 17:30
 */
@ChannelHandler.Sharable
public class Http20ChannelInitializer extends ChannelInitializer<NioSocketChannel> {
    /**
     * 是否使用 h2 安全协议（https）
     */
    private final boolean isH2;
    private X509Certificate cert;
    private PrivateKey privateKey;
    private List<String> websocketPaths;
    private final ApplicationProtocolConfig apn = new ApplicationProtocolConfig(
            ApplicationProtocolConfig.Protocol.ALPN,
            ApplicationProtocolConfig.SelectorFailureBehavior.NO_ADVERTISE,
            ApplicationProtocolConfig.SelectedListenerFailureBehavior.ACCEPT,
            ApplicationProtocolNames.HTTP_2, ApplicationProtocolNames.HTTP_1_1
    );

    private SslContext sslContext;

    /**
     * Instance for http2(h2) with an automatically generated
     * self-signed X.509 certificate
     */
    public Http20ChannelInitializer() {
        this(true);
    }

    /**
     * Instance for http2 (h2 or h2c)
     *
     * @param isH2 if true, use h2 with an automatically generated
     *             self-signed X.509 certificate;
     *             otherwise, use h2c
     */
    public Http20ChannelInitializer(boolean isH2) {
        this.isH2 = isH2;
        if (isH2) {
            X509Bundle x509Bundle;
            try {
                x509Bundle = generateX509Bundle();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            cert = x509Bundle.getCertificate();
            privateKey = x509Bundle.getKeyPair().getPrivate();
            initSslContext();
        }
    }

    public Http20ChannelInitializer(boolean isH2, X509Certificate cert, PrivateKey privateKey) {
        this.isH2 = isH2;
        this.cert = cert;
        this.privateKey = privateKey;
        initSslContext();
    }

    public void setWebsocketPaths(String... websocketPaths) {
        this.websocketPaths = List.of(websocketPaths);
    }

    @Override
    protected void initChannel(NioSocketChannel ch) {
        // h2
        if (isH2) {
            ch.pipeline().addLast(sslContext.newHandler(ch.alloc()));
            ch.pipeline().addLast(new ApplicationProtocolNegotiationHandler(ApplicationProtocolNames.HTTP_1_1) {
                @Override
                protected void configurePipeline(ChannelHandlerContext ctx, String protocol) {
                    if (ApplicationProtocolNames.HTTP_2.equalsIgnoreCase(protocol)) {
                        initH2Pipeline(ctx.pipeline());
                    } else if (ApplicationProtocolNames.HTTP_1_1.equalsIgnoreCase(protocol)) {
                        ch.pipeline().addLast(new HttpServerCodec());
                        // websocket
                        if (websocketPaths != null && !websocketPaths.isEmpty()) {
                            websocketPaths.forEach(path -> ch.pipeline().addLast(new WebSocketServerProtocolHandler(path)));
                            ch.pipeline().addLast(new WebSocketHandler());
                        }
                        // custom http handler
                        ch.pipeline().addLast(new HttpServerHandler())
                                .addLast(new HttpRouter());
                    }
                }
            });
        } else { // h2c
            initH2Pipeline(ch.pipeline());
        }
    }

    private static void initH2Pipeline(ChannelPipeline pipeline) {
        Http2FrameCodec http2FrameCodec = Http2FrameCodecBuilder
                .forServer()
                .autoAckPingFrame(true)
                .build();
        Http2MultiplexHandler http2MultiplexHandler = new Http2MultiplexHandler(new ChannelInitializer<>() {
            @Override
            protected void initChannel(Channel ch) {
                ch.pipeline()
                        .addLast(new Http2StreamFrameToHttpObjectCodec(true))
                        .addLast(new HttpServerHandler())
                        .addLast(new HttpRouter());
            }
        });
        pipeline.addLast(http2FrameCodec)
                .addLast(http2MultiplexHandler);
    }

    private void initSslContext() {
        try {
            sslContext = SslContextBuilder
                    .forServer(privateKey, cert)
                    .startTls(false)
                    .applicationProtocolConfig(apn)
                    .build();
        } catch (SSLException e) {
            throw new RuntimeException(e);
        }
    }

    private static X509Bundle generateX509Bundle() throws Exception {
        Instant now = Instant.now();
        CertificateBuilder template = new CertificateBuilder()
                .notBefore(now.minus(1, DAYS))
                .notAfter(now.plus(1, DAYS));
        X509Bundle issuer = template.copy()
                .subject("CN=testca, OU=dept, O=your-org")
                .setKeyUsage(true, CertificateBuilder.KeyUsage.digitalSignature, CertificateBuilder.KeyUsage.keyCertSign)
                .setIsCertificateAuthority(true)
                .buildSelfSigned();
        return template.copy()
                .subject("CN=localhost, OU=dept, O=your-org")
                .setKeyUsage(true, CertificateBuilder.KeyUsage.digitalSignature)
                .addExtendedKeyUsage(CertificateBuilder.ExtendedKeyUsage.PKIX_KP_SERVER_AUTH)
                .addSanDnsName("localhost")
                .buildIssuedBy(issuer);
    }
}
