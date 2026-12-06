package com.github.cloudgyb.http.server;

import org.junit.Assert;
import org.junit.Test;

import java.io.InputStream;

/**
 * @author cloudgyb
 * @since 2026/12/6 10:35
 */
public class CrtLoadTest {

    @Test
    public void testCrtLoad() {
        try (InputStream keyCertChainInputStream = CrtLoadTest.class.getClassLoader().getResourceAsStream("server.crt");
             InputStream keyInputStream = CrtLoadTest.class.getClassLoader().getResourceAsStream("server.key")) {
            Assert.assertNotNull(keyCertChainInputStream);
            String cert = new String(keyCertChainInputStream.readAllBytes());
            Assert.assertNotNull(keyInputStream);
            String key = new String(keyInputStream.readAllBytes());
            Assert.assertTrue(cert.startsWith("-----BEGIN CERTIFICATE-----")
                    && cert.endsWith("-----END CERTIFICATE-----"));
            Assert.assertTrue(key.startsWith("-----BEGIN RSA PRIVATE KEY-----") &&
                    key.endsWith("-----END RSA PRIVATE KEY-----"));
        } catch (Exception e) {
            Assert.fail("Exception:" + e.getMessage());
        }
    }
}
