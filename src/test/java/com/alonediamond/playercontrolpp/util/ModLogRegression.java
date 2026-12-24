package com.alonediamond.playercontrolpp.util;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;

import java.util.List;

public final class ModLogRegression {
    private ModLogRegression() {}

    public static int run() {
        try (LogCapture capture = new LogCapture()) {
            check(capture.debugEnabled(), "测试期间后端必须接收 DEBUG");
            ModLog.debug("diagnostic {}", "ignored", new IllegalArgumentException());
            check(capture.events().isEmpty(), "即使后端允许 DEBUG，诊断也不进入日志");

            IllegalStateException failure = new IllegalStateException("test");
            for (int tick = 0; tick < 100; tick++) {
                ModLog.warn("tick {}", "first", failure);
            }
            List<LogEvent> events = capture.events();
            check(events.size() == 1, "连续 tick 的同一失败只输出一次");
            LogEvent warning = events.getFirst();
            check(warning.getLevel() == Level.WARN && warning.getThrown() == failure, "保留警告级别和异常栈");
            check(warning.getMessage().getFormattedMessage().equals("tick first"), "保留日志参数");

            ModLog.error("tick {}", "first", failure);
            ModLog.warn("tick {}", "second", failure);
            ModLog.warn("tick {}", "first", new IllegalStateException("another origin"));
            ModLog.warn("missing {}", "index");
            events = capture.events();
            check(events.size() == 5, "不同级别、功能和异常位置互不屏蔽");
            check(events.get(1).getLevel() == Level.ERROR, "保留错误级别");
            check(events.getLast().getMessage().getFormattedMessage().equals("missing index"), "无异常的警告可输出");
        }
        return 8;
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
