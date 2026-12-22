package com.skyroute.search.adapters.out.redis;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.ReturnType;

/**
 * A Lua script of this service. Its text is sent every time, because sending only its hash would need a second request
 * whenever Redis has restarted.
 */
final class RedisScript {

    private final byte[] text;

    RedisScript(String path) {
        try (InputStream in = RedisScript.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("script not found: " + path);
            }
            text = in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("script not readable: " + path, e);
        }
    }

    <T> T run(RedisConnection connection, ReturnType returns, List<byte[]> keys, List<byte[]> arguments) {
        byte[][] all = new byte[keys.size() + arguments.size()][];
        for (int i = 0; i < keys.size(); i++) {
            all[i] = keys.get(i);
        }
        for (int i = 0; i < arguments.size(); i++) {
            all[keys.size() + i] = arguments.get(i);
        }
        return connection.scriptingCommands().eval(text, returns, keys.size(), all);
    }

    static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
