package com.github.cloudgyb.http.server;

/**
 *
 * @author cloudgyb
 * @since 2026/12/6 11:15
 */
public enum HttpVersionEnum {
    H2("h2"),
    H2C("h2c"),
    HTTP1_1("http/1.1"),
    HTTP1_0("http/1.0");

    private final String protocol;

    HttpVersionEnum(String protocol) {
        this.protocol = protocol;
    }

    @Override
    public String toString() {
        return protocol;
    }
}
