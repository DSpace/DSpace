/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.storage;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import org.junit.Test;

/**
 * Unit tests for {@link PackageUploadService}.
 *
 * @author Vincenzo Mecca (vins01-4science - vincenzo.mecca at 4science.com)
 */
public class PackageUploadServiceTest {

    private static final String KEY = "s3://bucket/ingestion/item.zip";
    private static final byte[] CONTENT = "package-content".getBytes(StandardCharsets.UTF_8);
    private static final String CONTENT_TYPE = "application/zip";

    @Test
    public void testUploadUsesFirstMatchingStrategy() throws IOException {
        RecordingStorageStrategy notMatching = new RecordingStorageStrategy(false);
        RecordingStorageStrategy firstMatching = new RecordingStorageStrategy(true);
        RecordingStorageStrategy secondMatching = new RecordingStorageStrategy(true);

        PackageUploadService service = new PackageUploadService();
        service.strategies = List.of(notMatching, firstMatching, secondMatching);

        service.upload(KEY, CONTENT, CONTENT_TYPE);

        assertEquals(0, notMatching.uploadCount);
        assertEquals(1, firstMatching.uploadCount);
        assertEquals(0, secondMatching.uploadCount);
        assertEquals(KEY, firstMatching.lastKey);
        assertArrayEquals(CONTENT, firstMatching.lastBytes);
        assertEquals(CONTENT_TYPE, firstMatching.lastContentType);
    }

    @Test
    public void testUploadThrowsExceptionWhenNoStrategyMatches() {
        PackageUploadService service = new PackageUploadService();
        service.strategies = List.of(new RecordingStorageStrategy(false));

        IOException exception = assertThrows(IOException.class,
            () -> service.upload(KEY, CONTENT, CONTENT_TYPE));

        assertEquals("No StorageStrategy found for key: " + KEY, exception.getMessage());
    }

    /**
     * Fake strategy recording the upload invocation. Only {@link #canHandle(String)} drives selection.
     */
    private static class RecordingStorageStrategy implements StorageStrategy {

        private final boolean handles;
        private int uploadCount;
        private String lastKey;
        private byte[] lastBytes;
        private String lastContentType;

        private RecordingStorageStrategy(boolean handles) {
            this.handles = handles;
        }

        @Override
        public boolean canHandle(String url) {
            return handles;
        }

        @Override
        public void download(String url, Path target) {
            throw new UnsupportedOperationException("Download not used by PackageUploadService");
        }

        @Override
        public void upload(String key, byte[] bytes, String contentType) {
            uploadCount++;
            lastKey = key;
            lastBytes = bytes;
            lastContentType = contentType;
        }
    }
}
