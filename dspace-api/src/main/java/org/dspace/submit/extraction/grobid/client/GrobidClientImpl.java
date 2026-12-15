/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.submit.extraction.grobid.client;

import static java.lang.String.format;
import static java.nio.charset.Charset.defaultCharset;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;
import java.util.Optional;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.ParserConfigurationException;

import jakarta.annotation.PostConstruct;
import jakarta.inject.Named;
import org.apache.commons.io.IOUtils;
import org.apache.http.HttpEntity;
import org.apache.http.HttpResponse;
import org.apache.http.HttpStatus;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.mime.HttpMultipartMode;
import org.apache.http.entity.mime.MultipartEntityBuilder;
import org.apache.http.entity.mime.content.FileBody;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.DefaultServiceUnavailableRetryStrategy;
import org.dspace.app.util.XMLUtils;
import org.dspace.service.impl.HttpConnectionPoolService;
import org.dspace.services.ConfigurationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.w3c.dom.Document;
import org.xml.sax.SAXException;

/**
 * Implementation of {@link GrobidClient}.
 *
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 * @author Vincenzo Mecca (vins01-4science - vincenzo.mecca at 4science.com)
 * @author Kim Shepherd
 *
 */
public class GrobidClientImpl implements GrobidClient {

    /**
     * HTTP connection pool for GROBID HTTP requests (supports proxies, for config {@see grobid.cfg})
     */
    @Autowired
    @Named("grobidHttpConnectionPoolService")
    protected HttpConnectionPoolService httpConnectionPoolService;


    private static final Logger LOG = LoggerFactory.getLogger(GrobidClientImpl.class);
    @Autowired
    private ConfigurationService configurationService;

    /**
     * Default value of a "disabled" URL
     */
    public static final String DISABLED_BASE_URL = null;
    /**
     * Default number of retries
     */
    public static final int DEFAULT_MAX_RETRIES = 3;
    /**
     * Default retry interval in milliseconds
     */
    public static final int DEFAULT_RETRY_INTERVAL = 2000;

    /**
     * Base URL of GROBID service. Set in constructor {@see spring-dspace-addon-import-services.xml}
     */
    private String baseUrl = DISABLED_BASE_URL;

    /**
     * Max retries to use on a service unavailable (503) response
     */
    private int maxRetries = DEFAULT_MAX_RETRIES;

    /**
     * Retry interval in milliseconds
     */
    private int retryInterval = DEFAULT_RETRY_INTERVAL;

    public GrobidClientImpl() {
    }

    @PostConstruct
    protected void init() {
        this.baseUrl = configurationService.getProperty("grobid.service.url", DISABLED_BASE_URL);
        if (this.baseUrl != null) {
            this.baseUrl = baseUrl.replaceAll("/+$", "");
        }
        this.maxRetries = configurationService.getIntProperty(
                "grobid.client.maxRetries", DEFAULT_MAX_RETRIES);
        this.retryInterval = configurationService.getIntProperty(
                "grobid.client.retryInterval", DEFAULT_RETRY_INTERVAL);
    }


    @Override
    public Optional<Document> retrieveHeaderDocument(InputStream inputStream) throws GrobidClientException {
        return retrieveHeaderDocument(inputStream, null);
    }

    /**
     * POST the input stream to configured GROBID service, parse the response as XML and return
     * a normalised {@link org.w3c.dom.Document} wrapped in Optional, or Optional.EMPTY if no
     * response content, or throw a GrobidClientException for any other error
     * @param inputStream       the PDF document
     * @param consolidateHeader the consolidate header parameter
     * @return optional (non-null) DOM Document, or Optional.EMPTY
     * @throws GrobidClientException on any HTTP error
     */
    @Override
    public Optional<Document> retrieveHeaderDocument(InputStream inputStream, ConsolidateHeaderEnum consolidateHeader)
            throws GrobidClientException {
        if (Objects.equals(DISABLED_BASE_URL, baseUrl)) {
            throw new GrobidClientException("Base URL not configured, GROBID client is disabled");
        }
        Path pdfFile = null;
        try  {
            CloseableHttpClient client = httpConnectionPoolService
                    .getClient(new DefaultServiceUnavailableRetryStrategy(maxRetries, retryInterval));
            HttpPost method = new HttpPost(baseUrl + "/api/processHeaderDocument");
            method.addHeader("Accept", "application/xml");

            // The retry on 503 only re-sends repeatable requests, and a body read from the
            // input stream can be sent only once. Spool the PDF to a temporary file so the
            // multipart entity is repeatable and the PDF stays off the Java heap.
            pdfFile = spoolToTempFile(inputStream);

            // add multipart form data with application/xml header
            MultipartEntityBuilder builder = MultipartEntityBuilder.create()
                .setMode(HttpMultipartMode.BROWSER_COMPATIBLE)
                .addPart("input", new UnnamedFileBody(pdfFile.toFile()));

            if (consolidateHeader != null) {
                builder.addTextBody("consolidateHeader", consolidateHeader.getValue());
            }

            HttpEntity entity = builder.build();
            method.setEntity(entity);

            HttpResponse response = client.execute(method);

            if (hasNoContent(response)) {
                LOG.warn("Cannot extract metadata from the document: GROBID returned NO CONTENT");
                return Optional.empty();
            }

            if (isNotSuccessful(response)) {
                throw new GrobidClientException(formatErrorMessage(response));
            }

            try (InputStream content = response.getEntity().getContent()) {
                DocumentBuilder documentBuilder = XMLUtils.getDocumentBuilder();
                Document document = documentBuilder.parse(content);
                // Normalize document
                document.normalizeDocument();
                return Optional.of(document);
            } catch (SAXException | ParserConfigurationException e) {
                throw new GrobidClientException(e);
            }
        } catch (IOException | UnsupportedOperationException e) {
            throw new GrobidClientException(e);
        } finally {
            deleteTempFile(pdfFile);
        }
    }

    /**
     * Copy the PDF into a new temporary file in {@code upload.temp.dir} (or java.io.tmpdir).
     * The input stream is always closed, as the InputStreamBody used before did once it had
     * been sent. If anything fails, the temporary file is deleted before the exception
     * propagates.
     */
    private Path spoolToTempFile(InputStream inputStream) throws IOException {
        Path file = null;
        boolean spooled = false;
        try {
            try (InputStream in = inputStream) {
                String tempDir = configurationService.hasProperty("upload.temp.dir")
                        ? configurationService.getProperty("upload.temp.dir")
                        : System.getProperty("java.io.tmpdir");
                Path dir = Files.createDirectories(Paths.get(tempDir));
                // Files.createTempFile makes the file readable by its owner only (on POSIX
                // systems). Write into that file rather than replacing it, so these
                // permissions are kept.
                file = Files.createTempFile(dir, "grobid-", ".pdf");
                try (OutputStream out = Files.newOutputStream(file)) {
                    in.transferTo(out);
                }
            }
            spooled = true;
            return file;
        } finally {
            if (!spooled) {
                deleteTempFile(file);
            }
        }
    }

    private void deleteTempFile(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            LOG.warn("Could not delete temporary GROBID input file {}", file, e);
        }
    }

    private String formatErrorMessage(HttpResponse response) {
        try {
            int statusCode = response.getStatusLine().getStatusCode();
            String message = format("An error occured calling GROBID web services. Response status: %s", statusCode);
            return getEntityContentString(response)
                .map(content -> message + " - " + content)
                .orElse(message);
        } catch (NullPointerException e) {
            return "GROBID response object contained a null body or status";
        }
    }

    private boolean isNotSuccessful(HttpResponse response) {
        return response.getStatusLine().getStatusCode() != HttpStatus.SC_OK;
    }

    private boolean hasNoContent(HttpResponse response) {
        return response.getStatusLine().getStatusCode() == HttpStatus.SC_NO_CONTENT;
    }

    private Optional<String> getEntityContentString(HttpResponse response) {
        try {
            HttpEntity entity = response.getEntity();
            if (null == entity) {
                return Optional.empty();
            }
            return Optional.ofNullable(IOUtils.toString(response.getEntity().getContent(), defaultCharset()));
        } catch (UnsupportedOperationException | IOException e) {
            LOG.error("An error occurs reading HTTP response entity content", e);
            return Optional.empty();
        }
    }

    /**
     * A file part sent without a filename, as the InputStreamBody used before was. FileBody
     * would otherwise send the name of the temporary file.
     */
    private static class UnnamedFileBody extends FileBody {
        UnnamedFileBody(File file) {
            super(file, ContentType.DEFAULT_BINARY);
        }

        @Override
        public String getFilename() {
            return null;
        }
    }

}
