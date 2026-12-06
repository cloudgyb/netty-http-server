package com.github.cloudgyb.http.server;

import java.util.Scanner;

/**
 * @author cloudgyb
 * @since 2026/12/6 20:47
 */
public class Main {
    public static void main(String[] args) {
        HttpServer httpServer = new HttpServer("0.0.0.0", 8080, HttpVersionEnum.H2);
        httpServer.start();
        Scanner scanner = new Scanner(System.in);

        while (scanner.hasNext()) {
            String next = scanner.next();
            if ("shutdown".equals(next)) {
                httpServer.shutdown();
                break;
            }
        }
    }
}
