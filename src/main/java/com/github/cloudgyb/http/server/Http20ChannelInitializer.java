package com.github.cloudgyb.http.server;

import io.netty.channel.*;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.HttpServerUpgradeHandler;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.codec.http2.*;
import io.netty.handler.ssl.*;
import io.netty.pkitesting.CertificateBuilder;
import io.netty.pkitesting.X509Bundle;
import io.netty.util.AsciiString;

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
            initH2cPipeline(ch.pipeline());
        }
    }

    /**
     * h2c pipeline supports both:
     * <ul>
     *     <li>HTTP/1.1 upgrade to h2c ("Upgrade: h2c" request header)</li>
     *     <li>prior knowledge (client sends the HTTP/2 connection preface directly)</li>
     * </ul>
     * Plain HTTP/1.1 requests (without upgrade) keep working as well.
     */
    private static void initH2cPipeline(ChannelPipeline pipeline) {
        HttpServerCodec sourceCodec = new HttpServerCodec();
        HttpServerUpgradeHandler.UpgradeCodecFactory upgradeCodecFactory = protocol -> {
            if (AsciiString.contentEquals(Http2CodecUtil.HTTP_UPGRADE_PROTOCOL_NAME, protocol)) {
                return new Http2ServerUpgradeCodec(newFrameCodec(), newMultiplexHandler());
            }
            return null;
        };
        HttpServerUpgradeHandler upgradeHandler =
                new HttpServerUpgradeHandler(sourceCodec, upgradeCodecFactory);
        // used when the client starts HTTP/2 by prior knowledge (connection preface).
        // The h2 handlers must be inserted right after this handler (not appended to the
        // end of the pipeline), so that the buffered preface bytes reach the frame codec.
        ChannelHandler priorKnowledgeHandler = new ChannelInboundHandlerAdapter() {
            @Override
            public void handlerAdded(ChannelHandlerContext ctx) {
                ChannelPipeline p = ctx.pipeline();
                // Http2MultiplexHandler requires the frame codec to be present when added,
                // so add the frame codec first and insert the multiplexer right after it.
                Http2FrameCodec frameCodec = newFrameCodec();
                p.addAfter(ctx.name(), null, frameCodec);
                p.addAfter(p.context(frameCodec).name(), null, newMultiplexHandler());
                p.remove(this);
            }
        };
        // the cleartext handler inserts sourceCodec and upgradeHandler right after itself
        pipeline.addLast(new CleartextHttp2ServerUpgradeHandler(sourceCodec, upgradeHandler, priorKnowledgeHandler));
        // fallback for requests that are not upgraded (plain http/1.1)
        pipeline.addLast(new HttpServerHandler())
                .addLast(new HttpRouter());
    }

    private static void initH2Pipeline(ChannelPipeline pipeline) {
        addH2Handlers(pipeline);
    }

    private static void addH2Handlers(ChannelPipeline pipeline) {
        pipeline.addLast(newFrameCodec())
                .addLast(newMultiplexHandler());
    }

    private static Http2FrameCodec newFrameCodec() {
        return Http2FrameCodecBuilder
                .forServer()
                .autoAckPingFrame(true)
                .build();
    }

    private static Http2MultiplexHandler newMultiplexHandler() {
        return new Http2MultiplexHandler(new ChannelInitializer<>() {
            @Override
            protected void initChannel(Channel ch) {
                ch.pipeline()
                        .addLast(new Http2StreamFrameToHttpObjectCodec(true))
                        .addLast(new HttpServerHandler())
                        .addLast(new HttpRouter());
            }
        });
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
