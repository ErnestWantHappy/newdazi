package com.ruoyi.business.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.common.exception.ServiceException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StudyCompanionProbeTest
{
    private HttpServer server;
    private URI origin;
    private final StudyCompanionProbe probe = new StudyCompanionProbe(new ObjectMapper());

    @BeforeEach
    void start() throws IOException
    {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stop()
    {
        server.stop(0);
    }

    @Test
    void cachesHealthButReadsEveryClassroomState()
    {
        AtomicInteger health = new AtomicInteger();
        AtomicInteger sessions = new AtomicInteger();
        server.createContext("/api/health", exchange -> {
            health.incrementAndGet();
            send(exchange, "{\"ok\":true}");
        });
        server.createContext("/api/teach-session", exchange -> send(exchange, sessions.incrementAndGet() == 1
                ? "{\"ok\":true,\"active\":null}" : "{\"ok\":true,\"active\":{\"cls\":\"301\"}}"));

        probe.requireHealthy(origin);
        probe.requireHealthy(origin);
        assertEquals(1, health.get());
        assertTrue(probe.activeSession(origin).isNull());
        assertEquals("301", probe.activeSession(origin).path("cls").asText());
    }

    @Test
    void rejectsRedirectsAndMalformedClassroomState()
    {
        server.createContext("/api/health", exchange -> {
            exchange.getResponseHeaders().set("Location", "/ready");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/ready", exchange -> send(exchange, "{\"ok\":true}"));
        server.createContext("/api/teach-session", exchange -> send(exchange, "{\"ok\":true}"));

        assertThrows(ServiceException.class, () -> probe.requireHealthy(origin));
        assertThrows(ServiceException.class, () -> probe.activeSession(origin));
    }

    @Test
    void probesRelativeApiUnderSubpathOrigin()
    {
        AtomicInteger hits = new AtomicInteger();
        server.createContext("/zhinengxueban/api/health", exchange -> {
            hits.incrementAndGet();
            send(exchange, "{\"ok\":true}");
        });
        server.createContext("/zhinengxueban/api/teach-session", exchange ->
                send(exchange, "{\"ok\":true,\"active\":{\"cls\":\"506\"}}"));

        URI subpath = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/zhinengxueban/");
        probe.requireHealthy(subpath);
        assertEquals(1, hits.get());
        assertEquals("506", probe.activeSession(subpath).path("cls").asText());
    }

    private static void send(HttpExchange exchange, String body) throws IOException
    {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
