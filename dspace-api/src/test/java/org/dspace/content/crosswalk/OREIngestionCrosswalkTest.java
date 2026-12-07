/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.crosswalk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.apache.http.HttpEntity;
import org.apache.http.StatusLine;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.app.client.DSpaceHttpClientFactory;
import org.dspace.builder.BundleBuilder;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.Bundle;
import org.dspace.content.Collection;
import org.dspace.content.Item;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.ItemService;
import org.dspace.eperson.EPerson;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * Test class for OREIngestionCrosswalk
 *
 * @author Kim Shepherd
 */
public class OREIngestionCrosswalkTest extends AbstractIntegrationTestWithDatabase {

    private Bundle bundle;
    private OREIngestionCrosswalk crosswalk;
    private Item item;
    private ItemService itemService;
    private EPerson prevUser;

    private static final Namespace ATOM_NS = Namespace.getNamespace("atom", "http://www.w3.org/2005/Atom");
    private static final Namespace ORE_NS = Namespace.getNamespace("ore", "http://www.openarchives.org/ore/terms/");

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        crosswalk = new OREIngestionCrosswalk();
        itemService = ContentServiceFactory.getInstance().getItemService();

        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity).build();
        item = ItemBuilder.createItem(context, collection).withTitle("Test ORE Object").build();
        bundle = BundleBuilder.createBundle(context, item).withName("ORIGINAL").build();
        context.restoreAuthSystemState();
        prevUser = context.getCurrentUser();
        context.setCurrentUser(admin);
    }

    @After
    public void tearDown() throws Exception {
        context.setCurrentUser(prevUser);
    }

    @Test
    public void testIngestNullRoot() throws Exception {
        // should just return without exception
        crosswalk.ingest(context, item, (Element) null, false);
    }

    @Test
    public void testIngestEmptyResources() throws Exception {
        Element entry = createOREEntryWithoutResources();
        crosswalk.ingest(context, item, entry, false);

        List<Bundle> bundles = itemService.getBundles(item, "ORIGINAL");
        assertTrue("Should have no bundles or empty bundle",
                bundles.isEmpty() || bundles.get(0).getBitstreams().isEmpty());
    }

    @Test(expected = CrosswalkException.class)
    public void testIngestInvalidURISyntaxThrowsException() throws Exception {
        Element entry = createOREEntryWithInvalidURI();
        crosswalk.ingest(context, item, entry, false);
    }

    @Test
    public void testHostValidation() {
        // localhost = forbidden
        boolean result = crosswalk.validResourceUri("http://localhost:8080/resource");
        assertFalse("localhost should be forbidden", result);

        // 127.0.0.1 = forbidden
        result = crosswalk.validResourceUri("http://127.0.0.1:8080/resource");
        assertFalse("127.0.0.1 should be forbidden", result);

        // allowed.example.com = not forbidden
        result = crosswalk.validResourceUri("http://allowed.example.com/resource");
        assertTrue("External host should be allowed", result);
    }

    @Test
    public void testHostValidationIgnoresCase() {
        assertFalse(crosswalk.validResourceUri("http://LOCALHOST:8983/solr/search/select?q=*:*"));
        assertFalse(crosswalk.validResourceUri("http://Localhost:8983/solr/search/select?q=*:*"));
    }

    @Test
    public void testHostValidationComparesAddressLiteralsAsAddresses() {
        String[] forbidden = {
            "http://[0:0:0:0:0:0:0:1]:8983/", "http://[::ffff:127.0.0.1]:8983/", "http://127.0.0.2/",
            "http://127.1/", "http://2130706433/", "http://0.0.0.0/", "http://[::]/",
            "http://[::ffff:169.254.169.254]/latest/meta-data/", "http://169.254.1.1/", "http://[fe80::1]/",
            "http://[FD00:EC2::254]/"
        };
        for (String url : forbidden) {
            assertFalse(url + " should be forbidden", crosswalk.validResourceUri(url));
        }
        assertTrue(crosswalk.validResourceUri("http://192.0.2.10/resource"));
        assertTrue(crosswalk.validResourceUri("http://[2001:db8::10]/resource"));
    }

    @Test
    public void testHostValidationRequiresHost() {
        assertFalse(crosswalk.validResourceUri("http:///resource"));
    }

    @Test
    public void testHttpClientRefusesHostsResolvingToForbiddenAddresses() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            // Control: without the crosswalk's DNS check the server is reachable
            try (CloseableHttpClient client = DSpaceHttpClientFactory.getInstance().buildWithoutProxy()) {
                client.execute(new HttpGet(url)).close();
            }
            assertEquals(1, requests.get());

            // These spellings are not in the forbidden list as written, but all resolve to 127.0.0.1
            for (String host : List.of("LOCALHOST", "127.1", "2130706433", "[::ffff:127.0.0.1]")) {
                String hostUrl = "http://" + host + ":" + server.getAddress().getPort() + "/";
                try (CloseableHttpClient client = crosswalk.buildHttpClient(RequestConfig.DEFAULT)) {
                    assertThrows(hostUrl, UnknownHostException.class, () -> client.execute(new HttpGet(hostUrl)));
                }
            }
            assertEquals("No request may reach the server through the ORE client", 1, requests.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void testHttpClientChecksResolvedAddressOfUnlistedHost() throws Exception {
        ConfigurationService configurationService = DSpaceServicesFactory.getInstance().getConfigurationService();
        String[] previous = configurationService.getArrayProperty("oai.harvester.ore.file.forbiddenHostUrls");
        configurationService.setProperty("oai.harvester.ore.file.forbiddenHostUrls", "bad.example.org");
        try {
            OREIngestionCrosswalk unlistedLocalhost = new OREIngestionCrosswalk();
            // "localhost" is not listed, so only the resolved loopback address can stop it
            assertTrue(unlistedLocalhost.validResourceUri("http://localhost:1/"));
            try (CloseableHttpClient client = unlistedLocalhost.buildHttpClient(RequestConfig.DEFAULT)) {
                assertThrows(UnknownHostException.class, () -> client.execute(new HttpGet("http://localhost:1/")));
            }
        } finally {
            configurationService.setProperty("oai.harvester.ore.file.forbiddenHostUrls",
                                             previous.length == 0 ? null : previous);
        }
    }

    @Test
    public void testSchemeValidation() throws Exception {
        boolean result = crosswalk.validResourceUri("file:///etc/passwd");
        assertFalse("file:// scheme should be forbidden", result);

        result = crosswalk.validResourceUri("ftp://example.com/resource");
        assertFalse("ftp:// scheme should be forbidden", result);

        result = crosswalk.validResourceUri("https://example.com/resource");
        assertTrue("https:// scheme should be allowed", result);
    }

    @Test
    public void testSuccessfulBitstreamIngest() throws Exception {
        // fully mocked response
        try (MockedStatic<DSpaceHttpClientFactory> mockedFactory =
                     mockHttpClient(200, "Test bitstream content")) {

            Element entry = createValidOREEntry();
            crosswalk.ingest(context, item, entry, false);

            List<Bundle> bundles = itemService.getBundles(item, "ORIGINAL");
            assertFalse("Should have created bundle", bundles.isEmpty());
            assertFalse("Bundle should have bitstream", bundles.get(0).getBitstreams().isEmpty());
        }
    }

    @Test
    public void testIngestStreamAsBitstream() throws Exception {
        String testContent = "Test bitstream content";
        InputStream inputStream = new ByteArrayInputStream(testContent.getBytes());

        Element resource = new Element("link", ATOM_NS);
        resource.setAttribute("href", "http://example.com/test.pdf");
        resource.setAttribute("title", "Test Document");
        resource.setAttribute("type", "application/pdf");

        crosswalk.ingestStreamAsBitstream(context, inputStream, bundle, resource, "test-entry");

        assertFalse("Bundle should have bitstream", bundle.getBitstreams().isEmpty());
        assertEquals("Bitstream should have correct name", "Test Document",
                bundle.getBitstreams().get(0).getName());
    }

    @Test(expected = IOException.class)
    public void testIngestStreamAsBitstreamNullStreamThrowsException() throws Exception {
        Element resource = new Element("link", ATOM_NS);
        resource.setAttribute("href", "http://example.com/test.pdf");

        crosswalk.ingestStreamAsBitstream(context, null, bundle, resource, "test-entry");
    }

    private Element createValidOREEntry() {
        Element entry = new Element("entry", ATOM_NS);
        Element altLink = new Element("link", ATOM_NS);
        altLink.setAttribute("rel", "alternate");
        altLink.setAttribute("href", "http://example.com/entry/123");
        entry.addContent(altLink);
        Element resLink = new Element("link", ATOM_NS);
        resLink.setAttribute("rel", ORE_NS.getURI() + "aggregates");
        resLink.setAttribute("href", "http://example.com/resource.pdf");
        resLink.setAttribute("title", "Test Resource");
        resLink.setAttribute("type", "application/pdf");
        entry.addContent(resLink);
        return entry;
    }

    private Element createOREEntryWithoutResources() {
        Element entry = new Element("entry", ATOM_NS);
        Element altLink = new Element("link", ATOM_NS);
        altLink.setAttribute("rel", "alternate");
        altLink.setAttribute("href", "http://example.com/entry/123");
        entry.addContent(altLink);
        return entry;
    }


    private Element createOREEntryWithInvalidURI() {
        Element entry = new Element("entry", ATOM_NS);
        Element altLink = new Element("link", ATOM_NS);
        altLink.setAttribute("rel", "alternate");
        altLink.setAttribute("href", "http://example.com/entry/123");
        entry.addContent(altLink);
        Element resLink = new Element("link", ATOM_NS);
        resLink.setAttribute("rel", ORE_NS.getURI() + "aggregates");
        resLink.setAttribute("href", "hello, i am an invalid URI");
        entry.addContent(resLink);
        return entry;
    }

    private MockedStatic<DSpaceHttpClientFactory> mockHttpClient(int statusCode, String content) throws IOException {
        MockedStatic<DSpaceHttpClientFactory> mockedFactory = Mockito.mockStatic(DSpaceHttpClientFactory.class);

        CloseableHttpClient mockClient = mock(CloseableHttpClient.class);
        DSpaceHttpClientFactory mockFactoryInstance = mock(DSpaceHttpClientFactory.class);
        CloseableHttpResponse mockResponse = mockHttpResponse(statusCode, content);

        HttpClientBuilder mockBuilder = mock(HttpClientBuilder.class, Mockito.RETURNS_SELF);
        when(mockBuilder.build()).thenReturn(mockClient);
        when(mockFactoryInstance.builder(true)).thenReturn(mockBuilder);
        when(mockClient.execute(any(HttpGet.class))).thenReturn(mockResponse);
        mockedFactory.when(DSpaceHttpClientFactory::getInstance).thenReturn(mockFactoryInstance);

        return mockedFactory;
    }

    private CloseableHttpResponse mockHttpResponse(int statusCode, String content) throws IOException {
        CloseableHttpResponse mockResponse = mock(CloseableHttpResponse.class);
        HttpEntity mockEntity = mock(HttpEntity.class);
        StatusLine mockStatus = mock(StatusLine.class);

        when(mockStatus.getStatusCode()).thenReturn(statusCode);
        when(mockEntity.getContent()).thenReturn(new ByteArrayInputStream(content.getBytes()));
        when(mockResponse.getStatusLine()).thenReturn(mockStatus);
        when(mockResponse.getEntity()).thenReturn(mockEntity);

        return mockResponse;
    }

}
