package com.alonediamond.playercontrolpp.util;

import com.alonediamond.playercontrolpp.Playercontrolpp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.slf4j.helpers.FormattingTuple;
import org.slf4j.helpers.MessageFormatter;

import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;

/** 模组日志的唯一出口。进度和操作反馈由 MessageUtil 处理。 */
public final class ModLog {
    private static final Logger LOGGER = LoggerFactory.getLogger(Playercontrolpp.MOD_ID);
    private static final Level MINIMUM_LEVEL = Level.WARN;
    private static final long REPEAT_INTERVAL_NANOS = TimeUnit.MINUTES.toNanos(1);
    private static final int MAX_RECENT_FAILURES = 128;
    private static final LinkedHashMap<Failure, Long> LAST_REPORTED = new LinkedHashMap<>();

    private ModLog() {}

    public static void debug(String message, Object... arguments) {
        write(Level.DEBUG, message, arguments);
    }

    public static void warn(String message, Object... arguments) {
        write(Level.WARN, message, arguments);
    }

    public static void error(String message, Object... arguments) {
        write(Level.ERROR, message, arguments);
    }

    private static void write(Level level, String template, Object[] arguments) {
        // 先在模组内过滤。启动器或其他模组打开全局 DEBUG 时也不会输出诊断信息。
        if (level.toInt() < MINIMUM_LEVEL.toInt()) return;

        FormattingTuple event = MessageFormatter.arrayFormat(template, arguments);
        Throwable cause = event.getThrowable();
        Failure failure = Failure.of(level, event.getMessage(), cause);
        if (shouldReport(failure)) {
            LOGGER.atLevel(level).setCause(cause).log(event.getMessage());
        }
    }

    // 录制 IO 和客户端 tick 可能同时报告异常。只锁计时表，实际写日志时已经释放锁。
    private static synchronized boolean shouldReport(Failure failure) {
        long now = System.nanoTime();
        Long last = LAST_REPORTED.get(failure);
        if (last != null && now - last < REPEAT_INTERVAL_NANOS) return false;

        LAST_REPORTED.putLast(failure, now);
        if (LAST_REPORTED.size() > MAX_RECENT_FAILURES) LAST_REPORTED.pollFirstEntry();
        return true;
    }

    // 保留不同功能、文件和抛出位置的首条失败，不持有异常对象和游戏实例。
    private record Failure(Level level, String message, String exceptionType, StackTraceElement origin) {
        static Failure of(Level level, String message, Throwable cause) {
            if (cause == null) return new Failure(level, message, null, null);
            StackTraceElement[] trace = cause.getStackTrace();
            return new Failure(level, message, cause.getClass().getName(), trace.length == 0 ? null : trace[0]);
        }
    }
}
