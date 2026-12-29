// Same class as providers/provider-ignav/src/main/java/com/skyroute/ignav/adapters/out/http/RenewableHttpClient.java
// on purpose: services share no code (ADR 0004). Change both files together: scripts/check-client-copies.sh fails when
// they differ in more than the path above and the package.
package com.skyroute.search.adapters.out.http;

import java.io.IOException;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.HttpResponse.PushPromiseHandler;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;

/**
 * One HTTP client for all calls to one site, which can close the connection of a call that ended early at once.
 *
 * <p>Java's client alone cannot: closing an answer early only shuts down the sending side, and the socket stays open until
 * the thread of the client wakes up, up to 3 s later. {@link HttpClient#shutdown()} wakes it and lets the other calls run
 * to their end, but the client takes no new ones. So after such a call a new client takes its place. Do not make a client
 * for each call instead: that filled the heap in the load test.
 */
final class RenewableHttpClient extends HttpClient {

    private final Supplier<HttpClient> source;
    private final List<HttpClient> retired = new ArrayList<>();
    private HttpClient current;

    RenewableHttpClient(Supplier<HttpClient> source) {
        this.source = source;
        this.current = source.get();
    }

    /** Call it after an answer was closed before its end. It closes that connection and disturbs no other call. */
    synchronized void closeUnfinished() {
        retired.removeIf(HttpClient::isTerminated);
        retired.add(current);
        current = source.get();
        // All of them: the call may have used one that was retired while it ran.
        retired.forEach(HttpClient::shutdown);
    }

    private synchronized HttpClient current() {
        return current;
    }

    /** Under the same lock as the change of the client, so that no request reaches a client that takes no new ones. */
    @Override
    public synchronized <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request, BodyHandler<T> bodyHandler) {
        return current.sendAsync(request, bodyHandler);
    }

    @Override
    public synchronized <T> CompletableFuture<HttpResponse<T>> sendAsync(
            HttpRequest request, BodyHandler<T> bodyHandler, PushPromiseHandler<T> pushPromiseHandler) {
        return current.sendAsync(request, bodyHandler, pushPromiseHandler);
    }

    /** It would hold the lock for the whole call; the request factory of Spring uses {@code sendAsync}. */
    @Override
    public <T> HttpResponse<T> send(HttpRequest request, BodyHandler<T> bodyHandler) throws IOException {
        throw new UnsupportedOperationException("use sendAsync");
    }

    @Override
    public Optional<CookieHandler> cookieHandler() {
        return current().cookieHandler();
    }

    @Override
    public Optional<Duration> connectTimeout() {
        return current().connectTimeout();
    }

    @Override
    public Redirect followRedirects() {
        return current().followRedirects();
    }

    @Override
    public Optional<ProxySelector> proxy() {
        return current().proxy();
    }

    @Override
    public SSLContext sslContext() {
        return current().sslContext();
    }

    @Override
    public SSLParameters sslParameters() {
        return current().sslParameters();
    }

    @Override
    public Optional<Authenticator> authenticator() {
        return current().authenticator();
    }

    @Override
    public Version version() {
        return current().version();
    }

    @Override
    public Optional<Executor> executor() {
        return current().executor();
    }
}
