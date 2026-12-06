package com.github.cloudgyb.http.server;

import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.pkitesting.CertificateBuilder;
import io.netty.pkitesting.X509Bundle;

import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.List;

import static java.time.temporal.ChronoUnit.DAYS;

/**
 * http/1.1 channel Initializer.<p>
 * It is shared, so only one global instance is needed.
 *
 * @author cloudgyb
 * @since 2026/12/6 12:30
 */
@ChannelHandler.Sharable
public class Http11ChannelInitializer extends ChannelInitializer<NioSocketChannel> {
    /**
     * 是否使用 tls 安全协议（https）
     */
    private final boolean useTls;
    private X509Certificate cert;
    private PrivateKey privateKey;
    private List<String> websocketPaths;

    /**
     * Instance for http/1.1 without TLS
     */
    public Http11ChannelInitializer() {
        this(false, null, null);
    }

    /**
     * Instance for http/1.1
     *
     * @param useTls useTls if true, use TLS (HTTPS) with an automatically generated
     *               self-signed X.509 certificate;
     *               otherwise, behave the same as Http11ChannelInitializer()
     */
    public Http11ChannelInitializer(boolean useTls) {
        this.useTls = useTls;
        if (useTls) {
            X509Bundle x509Bundle;
            try {
                x509Bundle = generateX509Bundle();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            cert = x509Bundle.getCertificate();
            privateKey = x509Bundle.getKeyPair().getPrivate();
        }
    }

    public Http11ChannelInitializer(boolean useTls, X509Certificate cert, PrivateKey privateKey) {
        this.useTls = useTls;
        this.cert = cert;
        this.privateKey = privateKey;
    }

    public void setWebsocketPaths(String... websocketPaths) {
        this.websocketPaths = List.of(websocketPaths);
    }

    @Override
    protected void initChannel(NioSocketChannel ch) throws Exception {
        // TLS
        if (useTls) {
            SslContext sslContext = SslContextBuilder
                    .forServer(privateKey, cert)
                    .startTls(false)
                    .build();
            ch.pipeline().addLast(sslContext.newHandler(ch.alloc()));
        }
        ch.pipeline().addLast(new HttpServerCodec());
        // websocket
        if (websocketPaths != null && !websocketPaths.isEmpty()) {
            websocketPaths.forEach(path -> ch.pipeline().addLast(new WebSocketServerProtocolHandler(path)));
            ch.pipeline().addLast(new WebSocketHandler());
        }
        // custom http handler
        ch.pipeline().addLast(new HttpServerHandler());
        ch.pipeline().addLast(new HttpRouter());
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
                .subject("CN=leaf, OU=dept, O=your-org")
                .setKeyUsage(true, CertificateBuilder.KeyUsage.digitalSignature)
                .addExtendedKeyUsage(CertificateBuilder.ExtendedKeyUsage.PKIX_KP_SERVER_AUTH)
                .addSanDnsName("san-1.leaf.dept.your-org.com")
                .buildIssuedBy(issuer);
    }
}
