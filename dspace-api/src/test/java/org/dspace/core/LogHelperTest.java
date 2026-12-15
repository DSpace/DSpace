/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Unit tests for {@link LogHelper#logContentChange}: content changes are written on
 * the dedicated {@code org.dspace.content.change} hierarchy, and nothing is built
 * when that logger is disabled.
 *
 * @author Vincenzo Mecca (vincenzo.mecca at 4science.com)
 */
public class LogHelperTest {

    private static final Logger CALLER = LogManager.getLogger("org.example.LogHelperTestCaller");
    private static final String CONTENT_CHANGE_LOGGER = LogHelper.CONTENT_CHANGE_LOGGER + ".LogHelperTestCaller";

    private CapturingAppender appender;
    private LoggerContext loggerContext;
    private LoggerConfig loggerConfig;

    @Before
    public void setUp() {
        loggerContext = (LoggerContext) LogManager.getContext(false);
        appender = new CapturingAppender();
        appender.start();

        loggerConfig = new LoggerConfig(CONTENT_CHANGE_LOGGER, Level.INFO, false);
        loggerConfig.addAppender(appender, Level.ALL, null);

        Configuration configuration = loggerContext.getConfiguration();
        configuration.addLogger(CONTENT_CHANGE_LOGGER, loggerConfig);
        loggerContext.updateLoggers();
    }

    @After
    public void tearDown() {
        loggerContext.getConfiguration().removeLogger(CONTENT_CHANGE_LOGGER);
        loggerContext.updateLoggers();
        appender.stop();
    }

    @Test
    public void contentChangeIsWrittenOnTheDedicatedLogger() {
        LogHelper.logContentChange(CALLER, null, "create_item", () -> "item_id=1234");

        assertEquals(1, appender.getEvents().size());
        LogEvent event = appender.getEvents().get(0);
        assertEquals(Level.INFO, event.getLevel());
        assertEquals(CONTENT_CHANGE_LOGGER, event.getLoggerName());
        assertEquals("anonymous:no_context:create_item:item_id=1234",
                     event.getMessage().getFormattedMessage());
    }

    @Test
    public void extraInfoIsNotBuiltWhenTheLoggerIsDisabled() {
        loggerConfig.setLevel(Level.WARN);
        loggerContext.updateLoggers();

        AtomicBoolean built = new AtomicBoolean(false);
        LogHelper.logContentChange(CALLER, null, "create_item", () -> {
            built.set(true);
            return "item_id=1234";
        });

        assertTrue("a disabled logger must not emit the entry", appender.getEvents().isEmpty());
        assertFalse("the supplier must not be invoked when the entry is not written", built.get());
    }

    /**
     * Collects the events emitted on the content change logger of the test caller.
     */
    private static class CapturingAppender extends AbstractAppender {

        private final List<LogEvent> events = new ArrayList<>();

        CapturingAppender() {
            super("LogHelperTest", null, null, false, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            events.add(event.toImmutable());
        }

        List<LogEvent> getEvents() {
            return events;
        }
    }
}
