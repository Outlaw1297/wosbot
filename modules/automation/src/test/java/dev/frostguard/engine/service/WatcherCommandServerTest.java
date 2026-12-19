package dev.frostguard.engine.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.frostguard.api.runtime.WorkspacePaths;

class WatcherCommandServerTest {

    @TempDir
    Path tempDir;

    @Test
    void rejectsCommandsFromAnotherWorkspaceAndIdentifiesItsPid() throws Exception {
        String previous = System.getProperty(WorkspacePaths.WORKSPACE_PROPERTY);
        WatcherCommandServer server = null;
        try {
            System.setProperty(WorkspacePaths.WORKSPACE_PROPERTY, tempDir.toString());
            int port;
            try (ServerSocket availablePort = new ServerSocket(0)) {
                port = availablePort.getLocalPort();
            }

            server = new WatcherCommandServer(port, null);
            server.start();
            HttpClient client = HttpClient.newHttpClient();

            HttpResponse<String> mismatch = client.send(HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/command"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"type\":\"ping\",\"workspaceId\":\"another-workspace\"}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(409, mismatch.statusCode());

            String workspaceId = WorkspacePaths.current().identity();
            HttpResponse<String> matching = client.send(HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/command"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"type\":\"ping\",\"workspaceId\":\"" + workspaceId + "\"}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, matching.statusCode());

            HttpResponse<String> pid = client.send(HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/pid"))
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, pid.statusCode());
            assertTrue(pid.body().contains("\"workspaceId\":\"" + workspaceId + "\""));
            assertTrue(pid.body().contains("\"botRunning\""));

            HttpResponse<String> statusDenied = client.send(HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/status?workspaceId=wrong"))
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(409, statusDenied.statusCode());
            assertTrue(statusDenied.body().contains("workspace mismatch"));

            HttpResponse<String> statsDenied = client.send(HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/history/stats?workspaceId=wrong"))
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(409, statsDenied.statusCode());

            HttpResponse<String> badWindow = client.send(HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/history/stats?window=30d"))
                    .header("X-Frostguard-Workspace", workspaceId)
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(400, badWindow.statusCode());
        } finally {
            if (server != null) {
                server.stop();
            }
            if (previous == null) {
                System.clearProperty(WorkspacePaths.WORKSPACE_PROPERTY);
            } else {
                System.setProperty(WorkspacePaths.WORKSPACE_PROPERTY, previous);
            }
        }
    }

    @Test
    void servesDashboardAssetsWithStrictHeadersAndNothingElse() throws Exception {
        String previous = System.getProperty(WorkspacePaths.WORKSPACE_PROPERTY);
        WatcherCommandServer server = null;
        try {
            System.setProperty(WorkspacePaths.WORKSPACE_PROPERTY, tempDir.toString());
            int port;
            try (ServerSocket availablePort = new ServerSocket(0)) {
                port = availablePort.getLocalPort();
            }
            server = new WatcherCommandServer(port, null);
            server.start();
            HttpClient client = HttpClient.newHttpClient();

            HttpResponse<String> page = client.send(HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/dashboard"))
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, page.statusCode());
            assertTrue(page.body().contains("/dashboard/dashboard.js"));
            assertEquals("text/html; charset=utf-8", page.headers().firstValue("Content-Type").orElseThrow());
            assertTrue(page.headers().firstValue("Content-Security-Policy").orElseThrow().startsWith("default-src 'self'"));
            assertEquals("no-store", page.headers().firstValue("Cache-Control").orElseThrow());

            HttpResponse<String> script = client.send(HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/dashboard/dashboard.js"))
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, script.statusCode());
            assertTrue(script.headers().firstValue("Content-Type").orElseThrow().startsWith("text/javascript"));

            HttpResponse<String> unknown = client.send(HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/dashboard/../frostguard.db"))
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(404, unknown.statusCode());
        } finally {
            if (server != null) {
                server.stop();
            }
            if (previous == null) {
                System.clearProperty(WorkspacePaths.WORKSPACE_PROPERTY);
            } else {
                System.setProperty(WorkspacePaths.WORKSPACE_PROPERTY, previous);
            }
        }
    }

    @Test
    void dashboardOnlyAnswersRequestsAddressedToTheLoopbackPort() {
        assertTrue(WatcherCommandServer.isLoopbackHost("127.0.0.1:8765", 8765));
        assertTrue(WatcherCommandServer.isLoopbackHost("LOCALHOST:8765", 8765));
        assertFalse(WatcherCommandServer.isLoopbackHost("attacker.example:8765", 8765));
        assertFalse(WatcherCommandServer.isLoopbackHost("127.0.0.1:9999", 8765));
        assertFalse(WatcherCommandServer.isLoopbackHost("127.0.0.1", 8765));
        assertFalse(WatcherCommandServer.isLoopbackHost(null, 8765));
    }
}
