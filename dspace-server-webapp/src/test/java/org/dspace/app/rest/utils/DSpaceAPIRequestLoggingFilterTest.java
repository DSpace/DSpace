/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.FilterChain;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import org.dspace.services.ConfigurationService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link DSpaceAPIRequestLoggingFilter}: the request line must be
 * logged for successful requests only when configured to, and must never be lost
 * for failed ones.
 *
 * @author Vincenzo Mecca (vincenzo.mecca at 4science.com)
 */
public class DSpaceAPIRequestLoggingFilterTest {

    private static final String LOGGER_NAME = DSpaceAPIRequestLoggingFilter.class.getName();
    private static final String P_LOG_SUCCESSFUL = "logging.server.log-successful-requests";

    private CapturingAppender appender;
    private LoggerContext loggerContext;
    private ConfigurationService configurationService;
    private DSpaceAPIRequestLoggingFilter filter;

    @Before
    public void setUp() {
        configurationService = mock(ConfigurationService.class);
        when(configurationService.getBooleanProperty(anyString(), anyBoolean())).thenReturn(false);

        filter = new DSpaceAPIRequestLoggingFilter();
        ReflectionTestUtils.setField(filter, "configurationService", configurationService);

        loggerContext = (LoggerContext) LogManager.getContext(false);
        appender = new CapturingAppender();
        appender.start();
        Configuration configuration = loggerContext.getConfiguration();
        LoggerConfig loggerConfig = configuration.getLoggerConfig(LOGGER_NAME);
        loggerConfig.addAppender(appender, Level.ALL, null);
        loggerContext.updateLoggers();
    }

    @After
    public void tearDown() {
        LoggerConfig loggerConfig = loggerContext.getConfiguration().getLoggerConfig(LOGGER_NAME);
        loggerConfig.removeAppender(appender.getName());
        loggerContext.updateLoggers();
        appender.stop();
        ThreadContext.clearAll();
    }

    @Test
    public void requestLineIsLoggedForSuccessfulRequestByDefault() throws Exception {
        logSuccessfulRequests(true);

        filter.doFilterInternal(newRequest(), new MockHttpServletResponse(), noOpChain());

        assertEquals(1, appender.getEvents().size());
        LogEvent event = appender.getEvents().get(0);
        assertEquals(Level.INFO, event.getLevel());
        assertTrue(event.getMessage().getFormattedMessage()
                        .contains("originated from https://ui.example.org/home"));
    }

    @Test
    public void successfulRequestIsSilentWhenDisabled() throws Exception {
        logSuccessfulRequests(false);

        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(200);

        filter.doFilterInternal(newRequest(), response, noOpChain());

        assertTrue("a successful request must not be logged when the property is false",
                   appender.getEvents().isEmpty());
    }

    @Test
    public void failedRequestIsAlwaysLogged() throws Exception {
        logSuccessfulRequests(false);

        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(404);

        filter.doFilterInternal(newRequest(), response, noOpChain());

        assertEquals(1, appender.getEvents().size());
        LogEvent event = appender.getEvents().get(0);
        assertEquals(Level.WARN, event.getLevel());
        String message = event.getMessage().getFormattedMessage();
        assertTrue(message.contains("Failed request [GET /api/core/items]"));
        assertTrue(message.contains("(status=404"));
        assertTrue(message.contains("originated from https://ui.example.org/home"));
    }

    @Test
    public void abortedRequestIsLoggedWithTheException() throws Exception {
        logSuccessfulRequests(false);
        IllegalStateException failure = new IllegalStateException("boom");

        try {
            filter.doFilterInternal(newRequest(), new MockHttpServletResponse(), (request, response) -> {
                throw failure;
            });
            fail("the exception must not be swallowed");
        } catch (IllegalStateException e) {
            assertEquals(failure, e);
        }

        assertEquals(1, appender.getEvents().size());
        LogEvent event = appender.getEvents().get(0);
        assertEquals(Level.WARN, event.getLevel());
        assertTrue(event.getMessage().getFormattedMessage().contains("(status=500"));
        assertEquals(failure, event.getThrown());
    }

    @Test
    public void mdcIsAlwaysCleared() throws Exception {
        logSuccessfulRequests(false);

        filter.doFilterInternal(newRequest(), new MockHttpServletResponse(), noOpChain());

        assertTrue("the MDC must not leak into the next request served by this thread",
                   ThreadContext.isEmpty());
    }

    private void logSuccessfulRequests(boolean enabled) {
        when(configurationService.getBooleanProperty(P_LOG_SUCCESSFUL, true)).thenReturn(enabled);
    }

    private MockHttpServletRequest newRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/core/items");
        request.addHeader("x-referrer", "https://ui.example.org/home");
        return request;
    }

    private FilterChain noOpChain() {
        return (request, response) -> {
        };
    }

    /**
     * Collects the events emitted on the filter's logger.
     */
    private static class CapturingAppender extends AbstractAppender {

        private final List<LogEvent> events = new ArrayList<>();

        CapturingAppender() {
            super("DSpaceAPIRequestLoggingFilterTest", null, null, false, Property.EMPTY_ARRAY);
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
