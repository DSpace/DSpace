/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.utils;

import java.io.IOException;
import java.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.ThreadContext;
import org.dspace.services.ConfigurationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.filter.AbstractRequestLoggingFilter;

/**
 * This class setup the basic attributes in Mapped Diagnostic Context useful for
 * trouble-shooting of the DSpace Server Webapp and make sure to include a first
 * log entry for all the request nothing which is the referer.
 *
 * This logging filter can be modified at runtime altering the value of the
 * logging.server.* configuration properties to include more details about the
 * incoming request (payload, headers, query string, client info)
 *
 * The MDC attributes are as follow: - an unique randomly generated UUID is
 * assigned to every request (requestID) - the correlation ID provided by
 * friendly client applications (such as our angular UI), if specified as
 * X-Correlation-ID (correlationID)
 *
 * The MDC is populated for every request, also when the request line itself is
 * not written, so that any other log entry remains correlated with its request.
 *
 * By default a line is logged for every request, as it has always been. Setting
 * {@code logging.server.log-successful-requests} to false silences the line for
 * requests served successfully (2xx/3xx) while keeping it, with the response
 * status, for failed ones (4xx/5xx): the request line is never lost on errors.
 *
 * @author Andrea Bollini (andrea.bollini at 4science.it)
 */
public class DSpaceAPIRequestLoggingFilter extends AbstractRequestLoggingFilter {

    /**
     * Configuration property controlling the logging of successfully served requests.
     * Defaults to true to preserve the historical behaviour.
     */
    private static final String P_LOG_SUCCESSFUL_REQUESTS = "logging.server.log-successful-requests";

    private static final String ATTR_REFERRER = DSpaceAPIRequestLoggingFilter.class.getName() + ".referrer";
    private static final String ATTR_REQUEST_LINE_LOGGED =
        DSpaceAPIRequestLoggingFilter.class.getName() + ".requestLineLogged";
    private static final String ATTR_START_TIME = DSpaceAPIRequestLoggingFilter.class.getName() + ".startTime";

    @Autowired
    private ConfigurationService configurationService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
        throws ServletException, IOException {
        if (!isAsyncDispatch(request)) {
            ThreadContext.put("requestID", UUID.randomUUID().toString()); // Add the fishtag;
            ThreadContext.put("correlationID",
                              StringUtils.defaultIfBlank(request.getHeader("x-correlation-id"), "unknown"));
            request.setAttribute(ATTR_REFERRER, resolveReferrer(request));
            request.setAttribute(ATTR_REQUEST_LINE_LOGGED, isRequestLineEnabled());
            request.setAttribute(ATTR_START_TIME, System.nanoTime());
        }
        try {
            super.doFilterInternal(request, response, filterChain);
        } catch (ServletException | IOException | RuntimeException e) {
            logFailedRequest(request, response, e);
            throw e;
        } finally {
            // Cleared here and not in afterRequest(): afterRequest() is only invoked
            // when shouldLog() returns true, and this filter also has to keep the MDC
            // clean when the request line is not logged or the chain throws.
            ThreadContext.clearAll();
        }
        logFailedRequest(request, response, null);
    }

    /**
     * Log the request line only when it will actually be written.
     * AbstractRequestLoggingFilter builds the message <em>before</em> calling
     * beforeRequest(), so returning true when the line is going to be discarded
     * would allocate a String for every single request.
     */
    @Override
    protected boolean shouldLog(HttpServletRequest request) {
        return isRequestLineEnabled() || isAfterRequestLoggingEnabled();
    }

    @Override
    protected boolean isIncludePayload() {
        return configurationService.getBooleanProperty("logging.server.include-payload", false);
    }

    @Override
    protected boolean isIncludeHeaders() {
        return configurationService.getBooleanProperty("logging.server.include-headers", false);
    }

    @Override
    protected boolean isIncludeQueryString() {
        return configurationService.getBooleanProperty("logging.server.include-query-string", false);
    }

    @Override
    protected boolean isIncludeClientInfo() {
        return configurationService.getBooleanProperty("logging.server.include-client-info", false);
    }

    @Override
    protected int getMaxPayloadLength() {
        return configurationService.getIntProperty("logging.server.max-payload-length", 10000);
    }

    @Override
    protected void beforeRequest(HttpServletRequest request, String message) {
        if (isRequestLineEnabled()) {
            // commons-logging in DSpace exposes no parameterized methods: the
            // concatenation is acceptable here because it only happens when the
            // line is actually written.
            logger.info(message + " originated from " + request.getAttribute(ATTR_REFERRER));
        }
    }

    @Override
    protected void afterRequest(HttpServletRequest request, String message) {
        if (isAfterRequestLoggingEnabled()) {
            logger.info(message);
        }
    }

    /**
     * Emit a single line for a failed request when the request line was not already
     * logged upfront. The request itself, its origin and the response status are
     * always recorded on errors, whatever the value of
     * {@code logging.server.log-successful-requests}.
     *
     * @param request  the current request
     * @param response the current response
     * @param failure  the exception which aborted the request, or null
     */
    private void logFailedRequest(HttpServletRequest request, HttpServletResponse response, Exception failure) {
        if (Boolean.TRUE.equals(request.getAttribute(ATTR_REQUEST_LINE_LOGGED))) {
            // already logged by beforeRequest(), no need to duplicate it
            return;
        }
        int status = failure != null ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : response.getStatus();
        if (status < HttpServletResponse.SC_BAD_REQUEST) {
            return;
        }

        StringBuilder message = new StringBuilder("Failed request [")
            .append(request.getMethod()).append(' ').append(request.getRequestURI());
        if (isIncludeQueryString() && request.getQueryString() != null) {
            message.append('?').append(request.getQueryString());
        }
        message.append("] originated from ").append(request.getAttribute(ATTR_REFERRER))
            .append(" (status=").append(status);

        Object startTime = request.getAttribute(ATTR_START_TIME);
        if (startTime instanceof Long) {
            message.append(", took=").append((System.nanoTime() - (Long) startTime) / 1_000_000).append("ms");
        }
        message.append(')');

        if (failure != null) {
            // the stack trace is attached, not rendered into the message
            logger.warn(message.toString(), failure);
        } else {
            logger.warn(message.toString());
        }
    }

    private String resolveReferrer(HttpServletRequest request) {
        String referrer = request.getHeader("x-referrer");
        if (StringUtils.isBlank(referrer)) {
            referrer = request.getHeader("referer");
        }
        return StringUtils.isBlank(referrer) ? "unknown" : referrer;
    }

    private boolean isRequestLineEnabled() {
        return isLogSuccessfulRequests() && logger.isInfoEnabled();
    }

    private boolean isLogSuccessfulRequests() {
        return configurationService.getBooleanProperty(P_LOG_SUCCESSFUL_REQUESTS, true);
    }

    private boolean isAfterRequestLoggingEnabled() {
        return configurationService.getBooleanProperty("logging.server.include-after-request");
    }
}
