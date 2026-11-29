package com.chithira.fierydesk.fiery;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Several files uploaded at once on virtual threads: when the Fiery session has expired, only one upload logs in
 * again and the others reuse that session (a Fiery may end the older session on every new login).
 */
class FieryClientParallelTest {

    private static final int UPLOADS = 8;

    private HttpServer server;
    private final AtomicInteger logins = new AtomicInteger();
    private volatile String validSession = "none";

    @BeforeEach
    void startFakeFiery() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/live/api/v5/login", exchange -> {
            validSession = "s" + logins.incrementAndGet();          // a new login ends the previous session
            exchange.getResponseHeaders().add("Set-Cookie", "session=" + validSession + "; Path=/");
            respond(exchange, 200, "{}");
        });
        server.createContext("/live/api/v5/jobs", exchange -> {
            exchange.getRequestBody().readAllBytes();
            String cookie = exchange.getRequestHeaders().getFirst("Cookie");
            if (!("session=" + validSession).equals(cookie)) respond(exchange, 401, "{}");
            else respond(exchange, 200, "{\"data\":{\"item\":{\"id\":\"job-1\"}}}");
        });
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
    }

    @AfterEach
    void stopFakeFiery() { server.stop(0); }

    @Test
    void expiredSessionIsRenewedOnceForAllParallelUploads() throws Exception {
        FieryClient fiery = new FieryClient("http://127.0.0.1:" + server.getAddress().getPort(), "key", "user", "pw", false);
        fiery.login();
        validSession = "expired";                                   // the Fiery dropped the session meanwhile
        int loginsBefore = logins.get();

        CountDownLatch start = new CountDownLatch(1);
        List<Future<FieryClient.UploadResult>> results = new ArrayList<>();
        try (ExecutorService uploads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < UPLOADS; i++) {
                int number = i;
                results.add(uploads.submit(() -> {
                    start.await();
                    return fiery.uploadJob("%PDF-1.4".getBytes(StandardCharsets.US_ASCII), "file" + number + ".pdf",
                            "application/pdf", new JobOptions().queue("hold"));
                }));
            }
            start.countDown();
            for (Future<FieryClient.UploadResult> result : results) result.get();   // throws if any upload failed
        }
        assertEquals(1, logins.get() - loginsBefore, "one login for all uploads");
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
