package com.alonediamond.playercontrolpp.util;

import com.alonediamond.playercontrolpp.Playercontrolpp;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.layout.PatternLayout;

import java.util.ArrayList;
import java.util.List;

/** 仅在测试期间打开模组的全部日志级别，捕获事件并阻止预期异常写到游戏日志。 */
public final class LogCapture extends AbstractAppender implements AutoCloseable {
    private final Logger logger = (Logger) LogManager.getLogger(Playercontrolpp.MOD_ID);
    private final boolean additive = logger.isAdditive();
    private final Level originalLevel = logger.getLevel();
    private final List<LogEvent> events = new ArrayList<>();

    public LogCapture() {
        super("playercontrolpp-regression", null, PatternLayout.createDefaultLayout(), false, Property.EMPTY_ARRAY);
        start();
        logger.addAppender(this);
        logger.setAdditive(false);
        logger.setLevel(Level.ALL);
    }

    @Override
    public void append(LogEvent event) {
        events.add(event.toImmutable());
    }

    public boolean debugEnabled() {
        return logger.isDebugEnabled();
    }

    public List<LogEvent> events() {
        return List.copyOf(events);
    }

    @Override
    public void close() {
        logger.setLevel(originalLevel);
        logger.removeAppender(this);
        logger.setAdditive(additive);
        stop();
    }
}
