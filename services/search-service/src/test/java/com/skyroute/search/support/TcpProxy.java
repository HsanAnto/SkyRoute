package com.skyroute.search.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stands between the service and Redis on a port that never changes: it can delay every request, go down and come
 * back, or cut the connection after a request arrived and before its answer is delivered.
 */
public final class TcpProxy implements AutoCloseable {

    private record Chunk(byte[] bytes, long dueAt) {}

    private final String targetHost;
    private final int targetPort;
    private final int port;
    private final Set<Socket> open = ConcurrentHashMap.newKeySet();
    private final AtomicInteger connections = new AtomicInteger();

    private volatile ServerSocket server;
    private volatile Duration delay = Duration.ZERO;
    private volatile String cutOn;

    public TcpProxy(String targetHost, int targetPort) {
        this.targetHost = targetHost;
        this.targetPort = targetPort;
        this.port = listen(0);
    }

    public int port() {
        return port;
    }

    public boolean isUp() {
        return !server.isClosed();
    }

    /** How many connections the service has opened. */
    public int connections() {
        return connections.get();
    }

    /** Every request arrives this much later; requests sent together are delayed together. */
    public void delay(Duration delay) {
        this.delay = delay;
    }

    /** The next request that contains the text reaches Redis, but the connection ends before its answer. */
    public void cutAfter(String text) {
        cutOn = text;
    }

    /** Refuses connections and ends the open ones. */
    public void down() {
        close(server);
        open.forEach(TcpProxy::close);
        open.clear();
    }

    public void up() {
        listen(port);
    }

    @Override
    public void close() {
        down();
    }

    private int listen(int onPort) {
        try {
            ServerSocket socket = new ServerSocket();
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), onPort));
            server = socket;
            Thread.ofVirtual().start(() -> accept(socket));
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void accept(ServerSocket socket) {
        while (!socket.isClosed()) {
            try {
                Socket client = socket.accept();
                Socket target = new Socket(targetHost, targetPort);
                connections.incrementAndGet();
                open.add(client);
                open.add(target);
                Link link = new Link(client, target);
                Thread.ofVirtual().start(link::readRequests);
                Thread.ofVirtual().start(link::sendRequests);
                Thread.ofVirtual().start(link::sendAnswers);
            } catch (IOException e) {
                // The proxy went down, or Redis refused: the client sees a closed connection.
            }
        }
    }

    private static void close(AutoCloseable socket) {
        try {
            socket.close();
        } catch (Exception e) {
            // Already closed.
        }
    }

    private final class Link {

        private final Socket client;
        private final Socket target;
        private final BlockingQueue<Chunk> requests = new LinkedBlockingQueue<>();
        private volatile boolean cutBeforeAnswer;

        private Link(Socket client, Socket target) {
            this.client = client;
            this.target = target;
        }

        private void readRequests() {
            byte[] buffer = new byte[64 * 1024];
            try {
                InputStream in = client.getInputStream();
                for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                    requests.add(new Chunk(Arrays.copyOf(buffer, read), System.nanoTime() + delay.toNanos()));
                }
            } catch (IOException e) {
                // Handled below like the end of the stream.
            }
            end();
        }

        private void sendRequests() {
            try {
                OutputStream out = target.getOutputStream();
                while (!target.isClosed()) {
                    Chunk chunk = requests.take();
                    long wait = chunk.dueAt() - System.nanoTime();
                    if (wait > 0) {
                        Thread.sleep(Duration.ofNanos(wait));
                    }
                    String text = cutOn;
                    if (text != null && new String(chunk.bytes(), StandardCharsets.ISO_8859_1).contains(text)) {
                        cutOn = null;
                        cutBeforeAnswer = true;
                    }
                    out.write(chunk.bytes());
                    out.flush();
                }
            } catch (IOException e) {
                end();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        private void sendAnswers() {
            byte[] buffer = new byte[64 * 1024];
            try {
                InputStream in = target.getInputStream();
                OutputStream out = client.getOutputStream();
                for (int read = in.read(buffer); read >= 0 && !cutBeforeAnswer; read = in.read(buffer)) {
                    out.write(buffer, 0, read);
                    out.flush();
                }
            } catch (IOException e) {
                // Handled below like the end of the stream.
            }
            end();
        }

        private void end() {
            close(client);
            close(target);
            open.remove(client);
            open.remove(target);
        }
    }
}
