package com.skyroute.search.adapters.out.redis;

import com.skyroute.search.adapters.out.redis.RedisAccess.Operation;
import com.skyroute.search.application.CallResult;
import com.skyroute.search.application.QuotaDecision;
import com.skyroute.search.application.QuotaLimit;
import com.skyroute.search.application.QuotaPort;
import com.skyroute.search.application.Reservation;
import com.skyroute.search.domain.Provider;
import com.skyroute.search.domain.ProviderProfile;
import com.skyroute.search.domain.QuotaPeriods;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.ReturnType;

/**
 * The usage counters of each provider, in one hash without expiry: {@code quota:{provider}} with the fields
 * {@code lifetime}, {@code month:yyyy-MM}, {@code day:yyyy-MM-dd} and {@code failed:yyyy-MM-dd} (ADR 0007).
 *
 * <p>Checking and changing them is one Lua script. Each script is sent once: one whose answer was lost may have run,
 * and the count then stays too high, which is the safe side. The text of the script is sent every time, because
 * sending only its hash would need a second request whenever Redis has restarted.
 */
public class RedisQuotaAdapter implements QuotaPort {

    private static final Logger log = LoggerFactory.getLogger(RedisQuotaAdapter.class);

    private static final String LIFETIME = "lifetime";
    private static final String OK = "OK";
    private static final String NONE = "";

    private final RedisAccess redis;
    private final byte[] reserveScript = script("/redis/reserve.lua");
    private final byte[] settleScript = script("/redis/settle.lua");

    public RedisQuotaAdapter(RedisAccess redis) {
        this.redis = redis;
    }

    @Override
    public QuotaDecision reserve(ProviderProfile profile, QuotaPeriods periods) {
        List<String> arguments = new ArrayList<>(List.of(
                month(periods.month()),
                day(periods.day()),
                failed(periods.day()),
                text(profile.lifetimeCutOff()),
                text(profile.monthCutOff()),
                text(profile.dayCutOff()),
                text(profile.failedCutOff())));
        periods.monthsToKeep().forEach(month -> arguments.add(month(month)));
        periods.daysToKeep().forEach(day -> {
            arguments.add(day(day));
            arguments.add(failed(day));
        });
        byte[][] keyAndArguments = keyAndArguments(profile.provider(), arguments);
        byte[] answer = redis.use(
                Operation.RESERVE,
                connection -> connection.scriptingCommands().eval(reserveScript, ReturnType.VALUE, 1, keyAndArguments));
        String limit = new String(answer, StandardCharsets.UTF_8);
        return OK.equals(limit)
                ? QuotaDecision.reserved(new Reservation(profile.provider(), periods))
                : QuotaDecision.refused(QuotaLimit.valueOf(limit));
    }

    @Override
    public CompletableFuture<Void> settle(Reservation reservation, CallResult result) {
        QuotaPeriods periods = reservation.periods();
        String failedField = switch (result) {
            case SUCCESSFUL_REAL, UNCERTAIN -> null;
            case SIMULATED, NEVER_SENT -> NONE;
            case FAILED -> failed(periods.day());
        };
        if (failedField == null) {
            return CompletableFuture.completedFuture(null);
        }
        byte[][] keyAndArguments = keyAndArguments(
                reservation.provider(), List.of(failedField, LIFETIME, month(periods.month()), day(periods.day())));
        return redis.start(
                        Operation.SETTLE,
                        connection ->
                                connection.scriptingCommands().eval(settleScript, ReturnType.VALUE, 1, keyAndArguments))
                .whenComplete((done, failure) -> {
                    if (failure != null) {
                        log.atError()
                                .addKeyValue("provider", reservation.provider())
                                .addKeyValue("month", periods.month())
                                .addKeyValue("day", periods.day())
                                .log("reservation not settled");
                    }
                });
    }

    /** The calls counted against each limit now. */
    public Map<QuotaLimit, Long> used(Provider provider, QuotaPeriods periods) {
        List<byte[]> values = redis.use(
                Operation.READ,
                connection -> connection
                        .hashCommands()
                        .hMGet(
                                bytes(key(provider)),
                                bytes(LIFETIME),
                                bytes(month(periods.month())),
                                bytes(day(periods.day())),
                                bytes(failed(periods.day()))));
        Map<QuotaLimit, Long> used = new EnumMap<>(QuotaLimit.class);
        used.put(QuotaLimit.LIFETIME, number(values.get(0)));
        used.put(QuotaLimit.MONTH, number(values.get(1)));
        used.put(QuotaLimit.DAY, number(values.get(2)));
        used.put(QuotaLimit.FAILED, number(values.get(3)));
        return used;
    }

    private static String key(Provider provider) {
        return "quota:" + provider.name();
    }

    private static String month(YearMonth month) {
        return "month:" + month;
    }

    private static String day(LocalDate day) {
        return "day:" + day;
    }

    private static String failed(LocalDate day) {
        return "failed:" + day;
    }

    private static String text(OptionalLong cutOff) {
        return cutOff.isPresent() ? Long.toString(cutOff.getAsLong()) : NONE;
    }

    private static long number(byte[] value) {
        return value == null ? 0 : Long.parseLong(new String(value, StandardCharsets.UTF_8));
    }

    private static byte[][] keyAndArguments(Provider provider, List<String> arguments) {
        byte[][] all = new byte[arguments.size() + 1][];
        all[0] = bytes(key(provider));
        for (int i = 0; i < arguments.size(); i++) {
            all[i + 1] = bytes(arguments.get(i));
        }
        return all;
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] script(String path) {
        try (InputStream in = RedisQuotaAdapter.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("script not found: " + path);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("script not readable: " + path, e);
        }
    }
}
