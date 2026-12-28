package com.skyroute.search.adapters.out.http;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** A server that takes one request, begins an answer it never ends, and sees when the client closes the connection. */
final class OpenServer implements AutoCloseable {

    @FunctionalInterface
    interface Answer {
        void write(OutputStream output) throws IOException;
    }

    private final ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
    private final CountDownLatch requested = new CountDownLatch(1);
    private final CountDownLatch closed = new CountDownLatch(1);

    OpenServer(ExecutorService executor, Answer answer) throws IOException {
        executor.submit(() -> serve(answer));
    }

    private Void serve(Answer answer) throws IOException {
        try (Socket socket = server.accept()) {
            byte[] buffer = new byte[64 * 1024];
            StringBuilder request = new StringBuilder();
            // The body is one JSON object, so the request is complete with its closing brace.
            while (request.isEmpty() || request.charAt(request.length() - 1) != '}') {
                int count = socket.getInputStream().read(buffer);
                assertThat(count).isPositive();
                request.append(new String(buffer, 0, count, StandardCharsets.UTF_8));
            }
            try {
                answer.write(socket.getOutputStream());
                requested.countDown();
                while (socket.getInputStream().read(buffer) >= 0) {
                    // Nothing more is expected; the end of the stream is the client closing the connection.
                }
            } catch (IOException e) {
                // A connection that was closed hard, seen while writing or reading.
            }
            closed.countDown();
        }
        return null;
    }

    String address() {
        return "http://127.0.0.1:" + server.getLocalPort();
    }

    void awaitRequest() throws InterruptedException {
        assertThat(requested.await(5, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(100); // the start of the answer reaches the client
    }

    void awaitClosed() throws InterruptedException {
        assertThat(closed.await(2, TimeUnit.SECONDS))
                .as("the client closed the connection")
                .isTrue();
    }

    @Override
    public void close() throws IOException {
        server.close();
    }
}
