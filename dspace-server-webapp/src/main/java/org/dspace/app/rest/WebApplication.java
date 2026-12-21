/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import java.io.IOException;
import java.sql.SQLException;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.Filter;
import org.apache.catalina.filters.RemoteIpFilter;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dspace.app.ldn.LDNQueueExtractor;
import org.dspace.app.ldn.LDNQueueTimeoutChecker;
import org.dspace.app.rest.filter.DSpaceRequestContextFilter;
import org.dspace.app.rest.model.hateoas.DSpaceLinkRelationProvider;
import org.dspace.app.rest.parameter.resolver.SearchFilterResolver;
import org.dspace.app.rest.utils.ApplicationConfig;
import org.dspace.app.rest.utils.DSpaceAPIRequestLoggingFilter;
import org.dspace.app.sitemap.GenerateSitemaps;
import org.dspace.app.solrdatabaseresync.SolrDatabaseResyncCli;
import org.dspace.app.util.DSpaceContextListener;
import org.dspace.google.GoogleAsyncEventListener;
import org.dspace.service.ClientInfoService;
import org.dspace.utils.servlet.DSpaceWebappServletFilter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.autoconfigure.endpoint.web.CorsEndpointProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.hateoas.MediaTypes;
import org.springframework.hateoas.server.LinkRelationProvider;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.context.request.RequestContextListener;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Main configuration for the dspace web module.
 *
 * @author Andrea Bollini (andrea.bollini at 4science.it)
 * @author Tim Donohue
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 */
@EnableScheduling
@EnableCaching
@Configuration
public class WebApplication {

    private static final Logger log = LogManager.getLogger();

    private static final String[] CORS_ALLOWED_HEADERS = {
        "Accept", "Authorization", "Content-Type", "Origin", "X-On-Behalf-Of",
        "X-Requested-With", "X-XSRF-TOKEN", "X-CORRELATION-ID", "X-REFERRER",
        "x-captcha-payload"
    };

    private static final String[] CORS_EXPOSED_HEADERS = {
        "Authorization", "DSPACE-XSRF-TOKEN", "Location", "WWW-Authenticate"
    };

    @Autowired
    private ApplicationConfig configuration;

    @Autowired
    private ObjectProvider<CorsEndpointProperties> actuatorCorsPropertiesProvider;

    @Value("${management.endpoints.web.base-path:/actuator}")
    private String actuatorBasePath;

    @Autowired
    private GoogleAsyncEventListener googleAsyncEventListener;

    @Autowired
    private ClientInfoService clientInfoService;

    @Scheduled(cron = "${sitemap.cron:-}")
    public void generateSitemap() throws IOException, SQLException {
        GenerateSitemaps.generateSitemapsScheduled();
    }

    @Scheduled(cron = "${ldn.queue.extractor.cron:-}")
    public void ldnExtractFromQueue() throws IOException, SQLException {
        if (!configuration.getLdnEnabled()) {
            return;
        }
        LDNQueueExtractor.extractMessageFromQueue();
    }

    @Scheduled(cron = "${ldn.queue.timeout.checker.cron:-}")
    public void ldnQueueTimeoutCheck() throws IOException, SQLException {
        if (!configuration.getLdnEnabled()) {
            return;
        }
        LDNQueueTimeoutChecker.checkQueueMessageTimeout();
    }

    @Scheduled(cron = "${solr-database-resync.cron:-}")
    public void solrDatabaseResync() throws Exception {
        SolrDatabaseResyncCli.runScheduled();
    }

    @Scheduled(cron = "${google.analytics.cron:-}")
    public void sendGoogleAnalyticsEvents() {
        googleAsyncEventListener.sendCollectedEvents();
    }

    /**
     * Register the "DSpaceContextListener" so that it is loaded
     * for this Application.
     *
     * @return DSpaceContextListener
     */
    @Bean
    @Order(2)
    protected DSpaceContextListener dspaceContextListener() {
        // This listener initializes the DSpace Context object
        return new DSpaceContextListener();
    }

    /**
     * Register the DSpaceWebappServletFilter, which initializes the
     * DSpace RequestService / SessionService
     *
     * @return DSpaceWebappServletFilter
     */
    @Bean
    @Order(1)
    protected Filter dspaceWebappServletFilter() {
        return new DSpaceWebappServletFilter();
    }

    /**
     * Register the DSpaceRequestContextFilter, a Filter which checks for open
     * Context objects *after* a request has been fully processed, and closes them
     *
     * @return DSpaceRequestContextFilter
     */
    @Bean
    @Order(2)
    protected Filter dspaceRequestContextFilter() {
        return new DSpaceRequestContextFilter();
    }

    /**
     * Register the DSpaceAPIRequestLoggingFilter, a Filter that provides Mapped
     * Diagnostic Context for the DSpace Server Webapp
     *
     * @return DSpaceRequestContextFilter
     */
    @Bean
    @Order(3)
    protected Filter dspaceApiLoggingRequest() {
        return new DSpaceAPIRequestLoggingFilter();
    }

    /* Regular expression matching one octet (0 to 255) of an IPv4 address */
    private static final String OCTET = "(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)";

    /**
     * Loopback addresses (127.0.0.0/8 and the IPv6 loopback address), which a proxy on the same host may connect
     * from: always trusted by {@link #remoteIpFilter()} while "useProxies" is enabled, in addition to the trusted
     * proxies of {@link ClientInfoService}.
     */
    private static final String LOOPBACK_PROXIES =
        "127\\." + OCTET + "\\." + OCTET + "\\." + OCTET + "|0:0:0:0:0:0:0:1|::1";

    /**
     * The "internalProxies" pattern of {@link #remoteIpFilter()}: loopback and the trusted proxies of
     * {@link ClientInfoService}, or null (no address is trusted) when "useProxies" is disabled.
     *
     * @param clientInfoService the service holding the trusted proxies
     * @return the regular expression, or null
     */
    static String internalProxies(ClientInfoService clientInfoService) {
        if (!clientInfoService.isUseProxiesEnabled()) {
            return null;
        }
        // Loopback stays trusted even when no other trusted proxy could be read from the configuration
        String trustedProxies = clientInfoService.getTrustedProxiesRegex();
        return trustedProxies == null ? LOOPBACK_PROXIES : LOOPBACK_PROXIES + "|" + trustedProxies;
    }

    /**
     * Resolve the originating client address, scheme and host from the reverse proxy's X-Forwarded-*
     * headers, but only when the request arrives from a trusted proxy. The trusted proxies are loopback and those
     * of {@link ClientInfoService} ("proxies.trusted.ipranges", localhost and the UI/SSR address when
     * "proxies.trusted.include_ui_ip" is set), see {@link #internalProxies(ClientInfoService)}. When "useProxies"
     * is disabled no proxy is trusted and the forwarded headers are ignored. Registered with the highest
     * precedence (see {@link #remoteIpFilterRegistration(String)}), so the resolved values are available to every
     * downstream filter and controller (request.getRemoteAddr(), link generation, authentication, statistics).
     * Used together with server.forward-headers-strategy=NONE.
     *
     * @return the configured RemoteIpFilter
     */
    private Filter remoteIpFilter() {
        RemoteIpFilter remoteIpFilter = new RemoteIpFilter();
        remoteIpFilter.setInternalProxies(internalProxies(clientInfoService));
        remoteIpFilter.setRemoteIpHeader("x-forwarded-for");
        remoteIpFilter.setProtocolHeader("x-forwarded-proto");
        remoteIpFilter.setPortHeader("x-forwarded-port");
        remoteIpFilter.setHostHeader("x-forwarded-host");
        return remoteIpFilter;
    }

    /**
     * Register {@link #remoteIpFilter()} in the servlet container ahead of every other filter, including the
     * Spring Security filter chain, so that authentication, CSRF cookies and links see the resolved client
     * address, scheme and host. The filter is registered only here (it is not a bean of its own), because
     * Spring Boot does not apply an {@code @Order} annotation on a {@code @Bean} method when it registers a
     * plain Filter bean. The filter is disabled when server.forward-headers-strategy is set to another value than
     * NONE, to leave the X-Forwarded-* headers to that strategy.
     *
     * @param forwardHeadersStrategy the configured server.forward-headers-strategy
     * @return the registration of the RemoteIpFilter
     */
    @Bean
    protected FilterRegistrationBean<Filter> remoteIpFilterRegistration(
            @Value("${server.forward-headers-strategy:NONE}") String forwardHeadersStrategy) {
        FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>(remoteIpFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        // Like Spring Boot, ignore the case and surrounding blanks of the value (an empty value sets no strategy)
        String strategy = StringUtils.trimToEmpty(forwardHeadersStrategy);
        if (!strategy.isEmpty() && !"NONE".equalsIgnoreCase(strategy)) {
            log.warn("RemoteIpFilter is disabled, as server.forward-headers-strategy={} is not NONE: the X-Forwarded-* "
                         + "headers are not checked against the trusted proxies (proxies.trusted.ipranges)", strategy);
            registration.setEnabled(false);
        }
        return registration;
    }

    @Bean
    public RequestContextListener requestContextListener() {
        return new RequestContextListener();
    }

    @Bean
    protected LinkRelationProvider dspaceLinkRelationProvider() {
        return new DSpaceLinkRelationProvider();
    }

    /**
     * CORS configuration for the DSpace REST API (/api/ paths), IIIF, Signposting and actuator endpoints, based
     * on configured allowed origins. Spring Security's CORS support looks up this bean by name, so CORS is also
     * enforced for requests handled by Spring Security filters (e.g. login). Spring MVC uses the same
     * configuration (see {@link #webMvcConfigurer()}).
     * <p>
     * The actuator endpoints are included because Spring Security's CORS filter answers every preflight request
     * itself: a path which is missing here would get a preflight response without any CORS headers.
     * @return CorsConfigurationSource
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        Map<String, CorsConfiguration> corsConfigurations = getCorsConfigurations();
        CorsEndpointProperties actuatorCorsProperties = actuatorCorsPropertiesProvider.getIfAvailable();
        CorsConfiguration actuatorCorsConfiguration =
            actuatorCorsProperties != null ? actuatorCorsProperties.toCorsConfiguration() : null;
        if (actuatorCorsConfiguration != null) {
            // the base path may be configured with a trailing slash
            corsConfigurations.put(actuatorBasePath.replaceAll("/+$", "") + "/**", actuatorCorsConfiguration);
        }
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.setCorsConfigurations(corsConfigurations);
        return source;
    }

    /**
     * Build the CORS configurations per path pattern for the endpoints handled by Spring MVC. The actuator
     * endpoints have their own handler mapping, configured using management.endpoints.web.cors.* properties.
     * @return CORS configurations keyed by path pattern
     */
    private Map<String, CorsConfiguration> getCorsConfigurations() {
        Map<String, CorsConfiguration> corsConfigurations = new LinkedHashMap<>();
        int corsMaxAge = configuration.getCorsMaxAge();
        String[] corsAllowedOrigins = configuration
                .getCorsAllowedOrigins(configuration.getCorsAllowedOriginsConfig());
        if (corsAllowedOrigins != null) {
            corsConfigurations.put("/api/**", buildCorsConfiguration(corsAllowedOrigins,
                    configuration.getCorsAllowCredentials(), corsMaxAge));
        }
        String[] iiifAllowedOrigins = configuration
                .getCorsAllowedOrigins(configuration.getIiifAllowedOriginsConfig());
        if (iiifAllowedOrigins != null) {
            corsConfigurations.put("/iiif/**", buildCorsConfiguration(iiifAllowedOrigins,
                    configuration.getIiifAllowCredentials(), corsMaxAge));
        }
        String[] signpostingAllowedOrigins = configuration
                .getCorsAllowedOrigins(configuration.getSignpostingAllowedOriginsConfig());
        if (signpostingAllowedOrigins != null) {
            corsConfigurations.put("/signposting/**", buildCorsConfiguration(signpostingAllowedOrigins,
                    configuration.getSignpostingAllowCredentials(), corsMaxAge));
        }
        return corsConfigurations;
    }

    private CorsConfiguration buildCorsConfiguration(String[] allowedOrigins, boolean allowCredentials,
                                                     int maxAge) {
        CorsConfiguration corsConfiguration = new CorsConfiguration();
        corsConfiguration.setAllowedMethods(List.of(CorsConfiguration.ALL));
        // Set Access-Control-Allow-Credentials and specify which origins are valid
        // for our Access-Control-Allow-Origin header
        corsConfiguration.setAllowCredentials(allowCredentials);
        corsConfiguration.setAllowedOrigins(Arrays.asList(allowedOrigins));
        // Allow list of request preflight headers allowed to be sent to us from the client
        corsConfiguration.setAllowedHeaders(Arrays.asList(CORS_ALLOWED_HEADERS));
        // Allow list of response headers allowed to be sent by us (the server) to the client
        corsConfiguration.setExposedHeaders(Arrays.asList(CORS_EXPOSED_HEADERS));
        corsConfiguration.setMaxAge((long) maxAge);
        return corsConfiguration;
    }

    @Bean
    public WebMvcConfigurer webMvcConfigurer() {

        return new WebMvcConfigurer() {
            /**
             * Create a custom CORS mapping for the DSpace REST API (/api/ paths), based on configured allowed origins.
             * @param registry CorsRegistry
             */
            @Override
            public void addCorsMappings(@NonNull CorsRegistry registry) {
                // Use the same CORS configuration as the corsConfigurationSource bean used by Spring Security
                getCorsConfigurations().forEach((path, corsConfiguration) ->
                        registry.addMapping(path).combine(corsConfiguration));
            }

            /**
             * Add a ViewController for the root path, to load HAL Browser
             * @param registry ViewControllerRegistry
             */
            @Override
            public void addViewControllers(ViewControllerRegistry registry) {
                // Ensure accessing the root path will load the index.html of the HAL Browser
                registry.addViewController("/").setViewName("forward:/index.html");
            }

            /**
             * Add a new ResourceHandler to allow us to use WebJars.org to pull in web dependencies
             * dynamically for HAL Browser, etc.
             * @param registry ResourceHandlerRegistry
             */
            @Override
            public void addResourceHandlers(ResourceHandlerRegistry registry) {
                // First, "mount" the Hal Browser resources at the /browser path
                // NOTE: the hal-browser directory uses the version of the Hal browser, so this needs to be synced
                // with the org.webjars.hal-browser version in the POM
                registry
                    .addResourceHandler("/browser/**")
                    .addResourceLocations("/webjars/hal-browser/ad9b865/");

                // Make all other Webjars available off the /webjars path
                registry
                    .addResourceHandler("/webjars/**")
                    .addResourceLocations("/webjars/", "classpath:/META-INF/resources/webjars/");
            }

            @Override
            public void addArgumentResolvers(@NonNull List<HandlerMethodArgumentResolver> argumentResolvers) {
                argumentResolvers.add(new SearchFilterResolver());
            }

            /**
             * Keep "application/hal+json" as the response type when a client does not ask for a specific one.
             * Spring Data REST 5 lists "application/vnd.hal+json" first for HAL responses, which would otherwise
             * become the default. Any other type is still allowed for endpoints which do not produce HAL.
             * @param configurer ContentNegotiationConfigurer
             */
            @Override
            public void configureContentNegotiation(@NonNull ContentNegotiationConfigurer configurer) {
                configurer.defaultContentType(MediaTypes.HAL_JSON, MediaType.ALL);
            }
        };
    }

    @PostConstruct
    public void setDefaultTimezone() {
        // Set the default timezone in Spring Boot to UTC.
        // This ensures that Spring Boot doesn't attempt to change the timezone of dates that are read from the
        // database (via Hibernate). We store all dates in the database as UTC.
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC));
    }
}
