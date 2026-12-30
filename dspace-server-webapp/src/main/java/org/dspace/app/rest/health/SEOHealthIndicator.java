/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.health;

import static org.dspace.app.rest.configuration.ActuatorConfiguration.UP_WITH_ISSUES_STATUS;

import java.time.Duration;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dspace.app.util.Util;
import org.dspace.services.ConfigurationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.AbstractHealthIndicator;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

/**
 * Implementation of {@link org.springframework.boot.actuate.health.HealthIndicator} that verifies if the SEO of the
 * DSpace instance is configured correctly.
 *
 * This is only relevant in a production environment, where the DSpace instance is exposed to the public.
 */
public class SEOHealthIndicator extends AbstractHealthIndicator {

    public static final String SITEMAP = "sitemap";
    public static final String ROBOTS_TXT = "robots.txt";
    public static final String SSR = "ssr";
    public static final String OK = "OK";
    public static final String SITEMAP_MISSING = "Sitemaps are missing or inaccessible. Please see the " +
        "DSpace Documentation on Search Engine Optimization for how to enable " +
        "Sitemaps.";
    public static final String ROBOTS_MISSING = "Missing or inaccessible. Please see the DSpace Documentation on " +
        "Search Engine Optimization for how to create a robots.txt.";
    public static final String ROBOTS_INVALID = "Invalid because it contains localhost URLs. This is often a sign " +
        "that a proxy is failing to pass X-Forwarded headers to DSpace. Please see the DSpace " +
        "Documentation on Search Engine Optimization for how to pass X-Forwarded headers.";
    public static final String SSR_DISABLED = "Server-side rendering (SSR) appears to be disabled.  Most " +
        "search engines require enabling SSR for proper indexing. Please see the DSpace Documentation on" +
        " Search Engine Optimization for more details.";
    public static final String SSR_UNKNOWN = "SSR could not be checked because the home page of the DSpace UI could " +
        "not be loaded.";
    public static final String UNREACHABLE = "SSR could not be checked because the DSpace UI did not respond (e.g. " +
        "connection refused, timeout or TLS error). Please check that 'dspace.ui.url' is correct and accessible from " +
        "the server running the backend.";

    private static final Logger log = LogManager.getLogger(SEOHealthIndicator.class);

    /**
     * Attribute which Angular adds to the root element of every page rendered on the server. It is never part of the
     * static index.html which is sent when SSR is disabled or has failed.
     */
    private static final String SSR_MARKER = "ng-server-context=\"ssr\"";

    /**
     * Timeouts applied to each single request
     */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    /**
     * Identifies HTTP requests of this health check. The keyword "bot" lets the UI treat them like those of a crawler,
     * so that the home page can be served from the bot cache.
     */
    private static final String USER_AGENT = "DSpace/" + Util.getSourceVersion() + " ( SEOHealthIndicator; bot )";

    @Autowired
    private ConfigurationService configurationService;

    private RestTemplate restTemplate = createRestTemplate(CONNECT_TIMEOUT, READ_TIMEOUT);

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        String baseUrl = configurationService.getProperty("dspace.ui.url");

        // The UI answers this request on its own, so a failure to connect means that the other checks would fail
        String robotsTxt = checkRobotsTxt(baseUrl + "/robots.txt");
        boolean reachable = !UNREACHABLE.equals(robotsTxt);

        String sitemap = reachable ? checkSitemap(baseUrl) : UNREACHABLE;
        String ssr = reachable ? checkSSR(baseUrl) : UNREACHABLE;

        boolean allOk = Stream.of(sitemap, robotsTxt, ssr).allMatch(OK::equals);
        builder.status(allOk ? Status.UP : UP_WITH_ISSUES_STATUS)
               .withDetail(SITEMAP, sitemap)
               .withDetail(ROBOTS_TXT, robotsTxt)
               .withDetail(SSR, ssr);
    }

    static RestTemplate createRestTemplate(Duration connectTimeout, Duration readTimeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(connectTimeout);
        requestFactory.setReadTimeout(readTimeout);
        RestTemplate restTemplate = new RestTemplate(requestFactory);
        restTemplate.getClientHttpRequestInitializers()
                    .add(request -> request.getHeaders().set(HttpHeaders.USER_AGENT, USER_AGENT));
        return restTemplate;
    }

    private String checkSitemap(String baseUrl) {
        String result = checkSitemapUrl(baseUrl + "/sitemap_index.xml");
        return SITEMAP_MISSING.equals(result) ? checkSitemapUrl(baseUrl + "/sitemap_index.html") : result;
    }

    private String checkSitemapUrl(String url) {
        try {
            restTemplate.getForEntity(url, String.class);
            return OK;
        } catch (Exception e) {
            return handleFailure(url, e, SITEMAP_MISSING);
        }
    }

    private String checkRobotsTxt(String url) {
        try {
            String content = restTemplate.getForObject(url, String.class);
            if (StringUtils.isBlank(content)) {
                return ROBOTS_MISSING;
            }
            return content.contains("localhost") ? ROBOTS_INVALID : OK;
        } catch (Exception e) {
            return handleFailure(url, e, ROBOTS_MISSING);
        }
    }

    private String checkSSR(String url) {
        try {
            String content = restTemplate.getForObject(url, String.class);
            return content != null && content.contains(SSR_MARKER) ? OK : SSR_DISABLED;
        } catch (Exception e) {
            return handleFailure(url, e, SSR_UNKNOWN);
        }
    }

    /**
     * Log the cause of a failed request and determine the message to report.
     *
     * @param url            the requested URL
     * @param e              the cause of the failure
     * @param defaultMessage the message to report if the UI did respond, e.g. with an HTTP error
     * @return {@link #UNREACHABLE} if no response was received, the given default message otherwise
     */
    private String handleFailure(String url, Exception e, String defaultMessage) {
        log.warn("SEO health check: request to {} failed: {}", url, e.toString());
        return e instanceof ResourceAccessException ? UNREACHABLE : defaultMessage;
    }
}
