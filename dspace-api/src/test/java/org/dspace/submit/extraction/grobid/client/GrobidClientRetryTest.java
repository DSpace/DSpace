/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.submit.extraction.grobid.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockserver.model.HttpRequest.request;
import static org.mockserver.model.HttpResponse.response;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.http.HttpRequestInterceptor;
import org.apache.http.client.ServiceUnavailableRetryStrategy;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.dspace.service.impl.HttpConnectionPoolService;
import org.dspace.services.ConfigurationService;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.mockserver.client.MockServerClient;
import org.mockserver.junit.MockServerRule;
import org.mockserver.matchers.Times;
import org.mockserver.model.HttpRequest;
import org.w3c.dom.Document;

/**
 * Tests the retry on 503 Service Unavailable of {@link GrobidClientImpl} against a real
 * HTTP server, so that the multipart POST body actually has to be sent more than once.
 */
@RunWith(MockitoJUnitRunner.class)
public class GrobidClientRetryTest {

    private static final String PATH = "/api/processHeaderDocument";

    private static final int MAX_RETRIES = 2;

    private static final int RETRY_INTERVAL_MS = 10;

    private static final String TEI_XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
        + "<TEI xmlns=\"http://www.tei-c.org/ns/1.0\"><teiHeader><fileDesc>"
        + "<titleStmt><title>Retried Article</title></titleStmt>"
        + "</fileDesc></teiHeader></TEI>";

    @Rule
    public MockServerRule mockServerRule = new MockServerRule(this);

    @Rule
    public TemporaryFolder uploadTempDir = new TemporaryFolder();

    private MockServerClient mockServerClient;

    @InjectMocks
    private GrobidClientImpl grobidClient = new GrobidClientImpl();

    @Mock
    private HttpConnectionPoolService httpConnectionPoolService;

    @Mock
    private ConfigurationService configurationService;

    private final List<CloseableHttpClient> clients = new ArrayList<>();

    private byte[] pdf;

    /** Whether the HTTP client should record the permissions of the spooled PDF */
    private boolean recordPermissions;

    /** Permissions of the spooled PDF files, recorded while each request is sent */
    private final List<Set<PosixFilePermission>> spooledFilePermissions = new ArrayList<>();

    @Before
    public void setUp() {
        when(configurationService.getProperty("grobid.service.url", null))
            .thenReturn("http://localhost:" + mockServerClient.getPort() + "/");
        when(configurationService.getIntProperty("grobid.client.maxRetries", 3))
            .thenReturn(MAX_RETRIES);
        when(configurationService.getIntProperty("grobid.client.retryInterval", 2000))
            .thenReturn(RETRY_INTERVAL_MS);
        when(configurationService.hasProperty("upload.temp.dir")).thenReturn(true);
        when(configurationService.getProperty("upload.temp.dir"))
            .thenReturn(uploadTempDir.getRoot().getAbsolutePath());
        grobidClient.init();

        // A real HTTP client using the retry strategy the GROBID client asks for
        when(httpConnectionPoolService.getClient(any())).thenAnswer(invocation -> {
            ServiceUnavailableRetryStrategy strategy = invocation.getArgument(0);
            CloseableHttpClient client = HttpClients.custom()
                .setServiceUnavailableRetryStrategy(strategy)
                .addInterceptorFirst((HttpRequestInterceptor) (request, context) -> {
                    if (recordPermissions) {
                        recordSpooledFilePermissions();
                    }
                })
                .build();
            clients.add(client);
            return client;
        });

        // Larger than the 4-8 KB copy buffers, so the stream is read several times
        Random random = new Random(13184);
        byte[] payload = new byte[24 * 1024];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = (byte) ('a' + random.nextInt(26));
        }
        byte[] header = "%PDF-1.4 test document\n".getBytes(StandardCharsets.US_ASCII);
        pdf = new byte[header.length + payload.length];
        System.arraycopy(header, 0, pdf, 0, header.length);
        System.arraycopy(payload, 0, pdf, header.length, payload.length);
    }

    @After
    public void tearDown() throws IOException {
        for (CloseableHttpClient client : clients) {
            client.close();
        }
    }

    @Test
    public void testRetriesAfterServiceUnavailableWithFullBody() throws Exception {
        mockServerClient.when(request().withMethod("POST").withPath(PATH), Times.exactly(MAX_RETRIES))
            .respond(response().withStatusCode(503));
        mockServerClient.when(request().withMethod("POST").withPath(PATH), Times.exactly(1))
            .respond(response().withStatusCode(200)
                .withHeader("Content-Type", "application/xml")
                .withBody(TEI_XML));

        Optional<Document> result = grobidClient.retrieveHeaderDocument(new ByteArrayInputStream(pdf),
            ConsolidateHeaderEnum.CONSOLIDATE_AND_INJECT_METADATA);

        assertTrue("The retried request should succeed and return the parsed TEI", result.isPresent());
        assertEquals("Retried Article",
            result.get().getElementsByTagName("title").item(0).getTextContent());

        HttpRequest[] requests = mockServerClient.retrieveRecordedRequests(request().withPath(PATH));
        assertEquals("Expected the initial request plus one per 503", MAX_RETRIES + 1, requests.length);
        for (HttpRequest recorded : requests) {
            assertCarriesFullPdf(recorded);
        }
        assertNoSpooledFileLeft();
    }

    @Test
    public void testServiceUnavailableAfterRetriesExhausted() throws IOException {
        mockServerClient.when(request().withMethod("POST").withPath(PATH))
            .respond(response().withStatusCode(503).withBody("pool full"));

        GrobidClientException exception = assertThrows(GrobidClientException.class,
            () -> grobidClient.retrieveHeaderDocument(new ByteArrayInputStream(pdf)));
        assertTrue(exception.getMessage(), exception.getMessage().contains("503"));

        HttpRequest[] requests = mockServerClient.retrieveRecordedRequests(request().withPath(PATH));
        assertEquals("Expected the initial request plus maxRetries retries", MAX_RETRIES + 1, requests.length);
        for (HttpRequest recorded : requests) {
            assertCarriesFullPdf(recorded);
        }
        assertNoSpooledFileLeft();
    }

    @Test
    public void testInputStreamIsClosed() throws Exception {
        mockServerClient.when(request().withMethod("POST").withPath(PATH))
            .respond(response().withStatusCode(200).withBody(TEI_XML));
        AtomicBoolean closed = new AtomicBoolean();
        ByteArrayInputStream input = new ByteArrayInputStream(pdf) {
            @Override
            public void close() throws IOException {
                closed.set(true);
                super.close();
            }
        };

        grobidClient.retrieveHeaderDocument(input);

        assertTrue("The client should close the input stream, as it did before", closed.get());
    }

    @Test
    public void testPdfPartIsSentWithoutFilename() throws Exception {
        mockServerClient.when(request().withMethod("POST").withPath(PATH))
            .respond(response().withStatusCode(200).withBody(TEI_XML));

        grobidClient.retrieveHeaderDocument(new ByteArrayInputStream(pdf));

        HttpRequest[] requests = mockServerClient.retrieveRecordedRequests(request().withPath(PATH));
        assertEquals(1, requests.length);
        String body = new String(requests[0].getBody().getRawBytes(), StandardCharsets.ISO_8859_1);
        int part = body.indexOf("Content-Disposition: form-data; name=\"input\"");
        assertTrue("The PDF should be sent in the \"input\" part", part >= 0);
        String partHeaders = body.substring(part, body.indexOf("\r\n\r\n", part));
        assertEquals("The PDF part should have no filename and no Content-Type, as before",
            "Content-Disposition: form-data; name=\"input\"", partHeaders);
    }

    @Test
    public void testSpooledFileIsReadableByOwnerOnly() throws Exception {
        assumeTrue("POSIX file permissions are not supported in the temporary directory",
            Files.getFileStore(uploadTempDir.getRoot().toPath()).supportsFileAttributeView("posix"));
        recordPermissions = true;
        mockServerClient.when(request().withMethod("POST").withPath(PATH))
            .respond(response().withStatusCode(200).withBody(TEI_XML));

        grobidClient.retrieveHeaderDocument(new ByteArrayInputStream(pdf));

        assertEquals("Expected one spooled PDF while the request was sent", 1, spooledFilePermissions.size());
        assertEquals("The spooled PDF should be readable and writable by its owner only",
            EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
            spooledFilePermissions.get(0));
        assertNoSpooledFileLeft();
    }

    @Test
    public void testSpooledFileIsDeletedWhenReadingFails() throws IOException {
        FailingInputStream input = new FailingInputStream(pdf, false);

        assertThrows(GrobidClientException.class, () -> grobidClient.retrieveHeaderDocument(input));

        assertTrue("The input stream should be closed", input.closed);
        assertNoSpooledFileLeft();
        assertEquals("Nothing should be sent", 0,
            mockServerClient.retrieveRecordedRequests(request().withPath(PATH)).length);
    }

    @Test
    public void testSpooledFileIsDeletedWhenReadingFailsUnchecked() throws IOException {
        FailingInputStream input = new FailingInputStream(pdf, true);

        assertThrows(UncheckedIOException.class, () -> grobidClient.retrieveHeaderDocument(input));

        assertTrue("The input stream should be closed", input.closed);
        assertNoSpooledFileLeft();
        assertEquals("Nothing should be sent", 0,
            mockServerClient.retrieveRecordedRequests(request().withPath(PATH)).length);
    }

    /**
     * Returns the first kilobyte of the data, then fails with an IOException, or with an
     * UncheckedIOException when {@code unchecked} is set.
     */
    private static final class FailingInputStream extends InputStream {
        private static final int FAIL_AFTER = 1024;

        private final byte[] data;
        private final boolean unchecked;
        private int pos;
        private boolean closed;

        FailingInputStream(byte[] data, boolean unchecked) {
            this.data = data;
            this.unchecked = unchecked;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            int n = read(one, 0, 1);
            return n < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (pos >= FAIL_AFTER) {
                IOException failure = new IOException("Simulated read failure");
                if (unchecked) {
                    throw new UncheckedIOException(failure);
                }
                throw failure;
            }
            int n = Math.min(length, FAIL_AFTER - pos);
            System.arraycopy(data, pos, buffer, offset, n);
            pos += n;
            return n;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private void recordSpooledFilePermissions() {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(uploadTempDir.getRoot().toPath(),
                "grobid-*.pdf")) {
            for (Path file : files) {
                spooledFilePermissions.add(Files.getPosixFilePermissions(file));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void assertNoSpooledFileLeft() throws IOException {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(uploadTempDir.getRoot().toPath(),
                "grobid-*.pdf")) {
            assertFalse("The spooled PDF should be deleted", files.iterator().hasNext());
        }
    }

    private void assertCarriesFullPdf(HttpRequest recorded) {
        byte[] body = recorded.getBody().getRawBytes();
        assertTrue("Request body should contain the whole PDF (body length " + body.length + ")",
            indexOf(body, pdf) >= 0);
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
