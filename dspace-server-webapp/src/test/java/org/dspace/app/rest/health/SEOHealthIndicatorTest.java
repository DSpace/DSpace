/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.health;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.dspace.app.rest.configuration.ActuatorConfiguration;
import org.dspace.services.ConfigurationService;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

/**
 * Unit tests for {@link SEOHealthIndicator}.
 */
@RunWith(MockitoJUnitRunner.class)
public class SEOHealthIndicatorTest {

    private static final String BASE_URL = "https://demo.dspace.org";

    private static final String SSR_PAGE = "<html><body><ds-app ng-version=\"20.3.16\" ng-server-context=\"ssr\">" +
        "<ds-root>Rendered content</ds-root></ds-app></body></html>";

    private static final String XML_SITEMAP = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
        "<sitemapindex xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">" +
        "<sitemap><loc>" + BASE_URL + "/sitemap0.xml</loc></sitemap></sitemapindex>";

    private static final String HTML_SITEMAP = "<html><head><title>URL List</title></head><body><ul>" +
        "<li><a href=\"" + BASE_URL + "/sitemap0.html\">sitemap 0</a></li></ul></body></html>";

    @Mock
    private ConfigurationService configurationService;

    @Mock
    private RestTemplate restTemplate;

    @InjectMocks
    private SEOHealthIndicator seoHealthIndicator;

    @Before
    public void setUp() {
        when(configurationService.getProperty("dspace.ui.url")).thenReturn(BASE_URL);
    }

    @Test
    public void testWithSeoConfiguredCorrectly() {
        when(restTemplate.getForEntity(anyString(), eq(String.class)))
            .thenReturn(ResponseEntity.ok(XML_SITEMAP));
        when(restTemplate.getForObject(eq(BASE_URL + "/robots.txt"), eq(String.class)))
            .thenReturn("User-agent: *\nSitemap: " + BASE_URL + "/sitemap_index.xml");
        when(restTemplate.getForObject(eq(BASE_URL), eq(String.class)))
            .thenReturn(SSR_PAGE);

        Health health = seoHealthIndicator.health();

        assertThat(health.getStatus(), is(Status.UP));
        assertThat(health.getDetails(), is(Map.of(
            SEOHealthIndicator.SITEMAP, SEOHealthIndicator.OK,
            SEOHealthIndicator.ROBOTS_TXT, SEOHealthIndicator.OK,
            SEOHealthIndicator.SSR, SEOHealthIndicator.OK)));
    }

    @Test
    public void testWithHttpErrorsReportsUpWithIssues() {
        when(restTemplate.getForEntity(anyString(), eq(String.class)))
            .thenThrow(new HttpClientErrorException(HttpStatus.NOT_FOUND));
        when(restTemplate.getForObject(eq(BASE_URL + "/robots.txt"), eq(String.class)))
            .thenThrow(new HttpClientErrorException(HttpStatus.NOT_FOUND));
        when(restTemplate.getForObject(eq(BASE_URL), eq(String.class)))
            .thenThrow(new HttpServerErrorException(HttpStatus.INTERNAL_SERVER_ERROR));

        assertIssuesReported(SEOHealthIndicator.SITEMAP_MISSING, SEOHealthIndicator.ROBOTS_MISSING,
            SEOHealthIndicator.SSR_UNKNOWN);
    }

    @Test
    public void testWithUnreachableUiSkipsRemainingRequests() {
        when(restTemplate.getForObject(eq(BASE_URL + "/robots.txt"), eq(String.class)))
            .thenThrow(new ResourceAccessException("connection refused"));

        assertIssuesReported(SEOHealthIndicator.UNREACHABLE, SEOHealthIndicator.UNREACHABLE,
            SEOHealthIndicator.UNREACHABLE);

        verify(restTemplate).getForObject(BASE_URL + "/robots.txt", String.class);
        verifyNoMoreInteractions(restTemplate);
    }

    @Test
    public void testWithMissingUiUrlSendsNoRequests() {
        when(configurationService.getProperty("dspace.ui.url")).thenReturn(null);

        assertIssuesReported(SEOHealthIndicator.UI_URL_MISSING, SEOHealthIndicator.UI_URL_MISSING,
            SEOHealthIndicator.UI_URL_MISSING);

        verifyNoInteractions(restTemplate);
    }

    @Test
    public void testWithTrailingSlashInUiUrlReportsUp() {
        when(configurationService.getProperty("dspace.ui.url")).thenReturn(BASE_URL + "/");
        when(restTemplate.getForEntity(eq(BASE_URL + "/sitemap_index.xml"), eq(String.class)))
            .thenReturn(ResponseEntity.ok(XML_SITEMAP));
        when(restTemplate.getForObject(eq(BASE_URL + "/robots.txt"), eq(String.class)))
            .thenReturn("User-agent: *\nSitemap: " + BASE_URL + "/sitemap_index.xml");
        when(restTemplate.getForObject(eq(BASE_URL), eq(String.class)))
            .thenReturn(SSR_PAGE);

        assertThat(seoHealthIndicator.health().getStatus(), is(Status.UP));
    }

    @Test
    public void testWithSitemapAndHomePageTimingOutIsNotReportedAsMisconfiguration() {
        when(restTemplate.getForObject(eq(BASE_URL + "/robots.txt"), eq(String.class)))
            .thenReturn("User-agent: *");
        when(restTemplate.getForEntity(eq(BASE_URL + "/sitemap_index.xml"), eq(String.class)))
            .thenThrow(new ResourceAccessException("read timed out"));
        when(restTemplate.getForObject(eq(BASE_URL), eq(String.class)))
            .thenThrow(new ResourceAccessException("read timed out"));

        assertIssuesReported(SEOHealthIndicator.UNREACHABLE, SEOHealthIndicator.OK, SEOHealthIndicator.UNREACHABLE);

        // Do not wait for another timeout
        verify(restTemplate, never()).getForEntity(BASE_URL + "/sitemap_index.html", String.class);
    }

    @Test
    public void testWithOnlyHtmlSitemapReportsUp() {
        when(restTemplate.getForEntity(eq(BASE_URL + "/sitemap_index.xml"), eq(String.class)))
            .thenThrow(new HttpClientErrorException(HttpStatus.NOT_FOUND));
        when(restTemplate.getForEntity(eq(BASE_URL + "/sitemap_index.html"), eq(String.class)))
            .thenReturn(ResponseEntity.ok(HTML_SITEMAP));
        when(restTemplate.getForObject(eq(BASE_URL + "/robots.txt"), eq(String.class)))
            .thenReturn("User-agent: *");
        when(restTemplate.getForObject(eq(BASE_URL), eq(String.class)))
            .thenReturn(SSR_PAGE);

        assertThat(seoHealthIndicator.health().getStatus(), is(Status.UP));
    }

    @Test
    public void testWithEmptySitemapResponseReportsUpWithIssues() {
        assertSitemapReportedAsMissing(ResponseEntity.accepted().build());
    }

    @Test
    public void testWithSitemapIndexWithoutEntriesReportsUpWithIssues() {
        assertSitemapReportedAsMissing(ResponseEntity.ok("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n\n" +
            "<sitemapindex xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n</sitemapindex>\n"));
    }

    @Test
    public void testWithOtherPageInsteadOfSitemapReportsUpWithIssues() {
        assertSitemapReportedAsMissing(ResponseEntity.ok("<html><body><ds-app></ds-app></body></html>"));
    }

    @Test
    public void testWithRobotsTxtContainingLocalhostSitemapReportsUpWithIssues() {
        assertRobotsTxtResult(BASE_URL, "User-agent: *\nSitemap: http://localhost:4000/sitemap_index.xml",
            SEOHealthIndicator.ROBOTS_INVALID);
    }

    @Test
    public void testWithRobotsTxtContainingInternalHostReportsUpWithIssues() {
        assertRobotsTxtResult(BASE_URL, "Sitemap: http://dspace_ui:4000/sitemap_index.xml\nUser-agent: *",
            SEOHealthIndicator.ROBOTS_INVALID);
    }

    @Test
    public void testWithRobotsTxtContainingWrongProtocolReportsUpWithIssues() {
        assertRobotsTxtResult(BASE_URL, "User-agent: *\nSitemap: http://demo.dspace.org/sitemap_index.xml",
            SEOHealthIndicator.ROBOTS_INVALID);
    }

    @Test
    public void testWithRobotsTxtContainingOneWrongSitemapReportsUpWithIssues() {
        assertRobotsTxtResult(BASE_URL, "Sitemap: " + BASE_URL + "/sitemap_index.xml\r\n" +
            "Sitemap: https://demo.dspace.org.internal/sitemap_index.html\r\nUser-agent: *", SEOHealthIndicator.ROBOTS_INVALID);
    }

    @Test
    public void testWithRobotsTxtContainingRelativeSitemapReportsUpWithIssues() {
        assertRobotsTxtResult(BASE_URL,
            "User-agent: *\nSitemap: /sitemap_index.xml", SEOHealthIndicator.ROBOTS_INVALID);
    }

    @Test
    public void testWithOtherPageInsteadOfRobotsTxtReportsUpWithIssues() {
        assertRobotsTxtResult(BASE_URL, "<html><body><ds-app></ds-app></body></html>",
            SEOHealthIndicator.ROBOTS_MISSING);
    }

    @Test
    public void testWithEmptyRobotsTxtReportsUpWithIssues() {
        assertRobotsTxtResult(BASE_URL, null, SEOHealthIndicator.ROBOTS_MISSING);
    }

    @Test
    public void testWithRobotsTxtMentioningLocalhostInCommentReportsUp() {
        assertRobotsTxtResult(BASE_URL, "# Sitemap: http://localhost:4000/sitemap_index.xml\nUser-agent: *",
            SEOHealthIndicator.OK);
    }

    @Test
    public void testWithRobotsTxtWithoutSitemapReportsUp() {
        assertRobotsTxtResult(BASE_URL, "User-agent: *\nDisallow: /search", SEOHealthIndicator.OK);
    }

    @Test
    public void testWithRobotsTxtUsingDifferentCaseAndDefaultPortReportsUp() {
        assertRobotsTxtResult(BASE_URL, "user-agent: *\nSITEMAP: HTTPS://Demo.DSpace.org:443/sitemap_index.xml",
            SEOHealthIndicator.OK);
    }

    @Test
    public void testWithUiRunningOnLocalhostReportsUp() {
        assertRobotsTxtResult("http://localhost:4000",
            "User-agent: *\nSitemap: http://localhost:4000/sitemap_index.xml", SEOHealthIndicator.OK);
    }

    @Test
    public void testWithSsrDisabledReportsUpWithIssues() {
        assertSsrReportedAsDisabled("<html><body><ds-app></ds-app></body></html>");
    }

    @Test
    public void testWithSsrDisabledAndDifferentlyFormattedRootElementReportsUpWithIssues() {
        assertSsrReportedAsDisabled("<html><body><ds-app class=\"custom\">\n  Loading...\n</ds-app></body></html>");
    }

    @Test
    public void testWithEmptyHomePageIsNotReportedAsSsrDisabled() {
        when(restTemplate.getForEntity(anyString(), eq(String.class)))
            .thenReturn(ResponseEntity.ok(XML_SITEMAP));
        when(restTemplate.getForObject(eq(BASE_URL + "/robots.txt"), eq(String.class)))
            .thenReturn("User-agent: *");
        when(restTemplate.getForObject(eq(BASE_URL), eq(String.class)))
            .thenReturn(null, "");

        // RestTemplate returns null if the response has no body
        assertIssuesReported(SEOHealthIndicator.OK, SEOHealthIndicator.OK, SEOHealthIndicator.SSR_UNKNOWN);
        assertIssuesReported(SEOHealthIndicator.OK, SEOHealthIndicator.OK, SEOHealthIndicator.SSR_UNKNOWN);
    }

    @Test
    public void testWithPageNotRenderedByAngularReportsUpWithIssues() {
        assertSsrReportedAsDisabled("<html><body>Down for maintenance</body></html>");
    }

    @Test(timeout = 10000) // fail instead of blocking the build if the request never times out
    public void testRequestToUnresponsiveServerTimesOut() throws Exception {
        RestTemplate template = SEOHealthIndicator.createRestTemplate(Duration.ofMillis(500), Duration.ofMillis(200));

        // The server socket completes connections, but no response is ever sent
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            String url = "http://" + server.getInetAddress().getHostAddress() + ":" + server.getLocalPort();

            ResourceAccessException exception = assertThrows(ResourceAccessException.class,
                () -> template.getForObject(url, String.class));

            assertThat(exception.getCause(), instanceOf(SocketTimeoutException.class));
        }
    }

    @Test
    public void testRequestsAreSentWithDSpaceUserAgent() throws Exception {
        RestTemplate template = SEOHealthIndicator.createRestTemplate(Duration.ofSeconds(2), Duration.ofSeconds(5));
        AtomicReference<String> userAgent = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            userAgent.set(exchange.getRequestHeaders().getFirst(HttpHeaders.USER_AGENT));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        try {
            InetSocketAddress address = server.getAddress();
            template.getForObject("http://" + address.getAddress().getHostAddress() + ":" + address.getPort(),
                String.class);
        } finally {
            server.stop(0);
        }

        assertThat(userAgent.get(), startsWith("DSpace/"));
        assertThat(userAgent.get(), endsWith(" ( SEOHealthIndicator; bot )"));
    }

    private void assertRobotsTxtResult(String uiUrl, String robotsTxt, String expected) {
        when(configurationService.getProperty("dspace.ui.url")).thenReturn(uiUrl);
        when(restTemplate.getForEntity(anyString(), eq(String.class)))
            .thenReturn(ResponseEntity.ok(XML_SITEMAP));
        when(restTemplate.getForObject(eq(uiUrl + "/robots.txt"), eq(String.class)))
            .thenReturn(robotsTxt);
        when(restTemplate.getForObject(eq(uiUrl), eq(String.class)))
            .thenReturn(SSR_PAGE);

        Health health = seoHealthIndicator.health();

        boolean ok = SEOHealthIndicator.OK.equals(expected);
        assertThat(health.getStatus(), is(ok ? Status.UP : ActuatorConfiguration.UP_WITH_ISSUES_STATUS));
        assertThat(health.getDetails(), is(Map.of(
            SEOHealthIndicator.SITEMAP, SEOHealthIndicator.OK,
            SEOHealthIndicator.ROBOTS_TXT, expected,
            SEOHealthIndicator.SSR, SEOHealthIndicator.OK)));
    }

    private void assertSitemapReportedAsMissing(ResponseEntity<String> sitemapResponse) {
        when(restTemplate.getForEntity(anyString(), eq(String.class)))
            .thenReturn(sitemapResponse);
        when(restTemplate.getForObject(eq(BASE_URL + "/robots.txt"), eq(String.class)))
            .thenReturn("User-agent: *");
        when(restTemplate.getForObject(eq(BASE_URL), eq(String.class)))
            .thenReturn(SSR_PAGE);

        assertIssuesReported(SEOHealthIndicator.SITEMAP_MISSING, SEOHealthIndicator.OK, SEOHealthIndicator.OK);
    }

    private void assertSsrReportedAsDisabled(String homePage) {
        when(restTemplate.getForEntity(anyString(), eq(String.class)))
            .thenReturn(ResponseEntity.ok(XML_SITEMAP));
        when(restTemplate.getForObject(eq(BASE_URL + "/robots.txt"), eq(String.class)))
            .thenReturn("User-agent: *\nSitemap: " + BASE_URL + "/sitemap_index.xml");
        when(restTemplate.getForObject(eq(BASE_URL), eq(String.class)))
            .thenReturn(homePage);

        Health health = seoHealthIndicator.health();

        assertThat(health.getStatus(), is(ActuatorConfiguration.UP_WITH_ISSUES_STATUS));
        assertThat(health.getDetails(), is(Map.of(
            SEOHealthIndicator.SITEMAP, SEOHealthIndicator.OK,
            SEOHealthIndicator.ROBOTS_TXT, SEOHealthIndicator.OK,
            SEOHealthIndicator.SSR, SEOHealthIndicator.SSR_DISABLED)));
    }

    private void assertIssuesReported(String sitemap, String robotsTxt, String ssr) {
        Health health = seoHealthIndicator.health();

        assertThat(health.getStatus(), is(ActuatorConfiguration.UP_WITH_ISSUES_STATUS));
        assertThat(health.getDetails(), is(Map.of(
            SEOHealthIndicator.SITEMAP, sitemap,
            SEOHealthIndicator.ROBOTS_TXT, robotsTxt,
            SEOHealthIndicator.SSR, ssr)));
    }
}
