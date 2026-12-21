/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.storage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.Test;

/**
 * Unit tests for {@link PackageDownloadService}.
 *
 * @author Vincenzo Mecca (vins01-4science - vincenzo.mecca at 4science.com)
 */
public class PackageDownloadServiceTest {

    private static final String URL = "https://storage.example.org/ingestion/item.zip";
    private static final Path TARGET = Path.of("target", "item.zip");

    @Test
    public void testDownloadUsesFirstMatchingStrategy() throws IOException {
        RecordingStorageStrategy notMatching = new RecordingStorageStrategy(false);
        RecordingStorageStrategy firstMatching = new RecordingStorageStrategy(true);
        RecordingStorageStrategy secondMatching = new RecordingStorageStrategy(true);

        PackageDownloadService service = new PackageDownloadService();
        service.strategies = List.of(notMatching, firstMatching, secondMatching);

        service.download(URL, TARGET);

        assertEquals(0, notMatching.downloadCount);
        assertEquals(1, firstMatching.downloadCount);
        assertEquals(0, secondMatching.downloadCount);
        assertEquals(URL, firstMatching.lastUrl);
        assertSame(TARGET, firstMatching.lastTarget);
    }

    @Test
    public void testDownloadThrowsExceptionWhenNoStrategyMatches() {
        PackageDownloadService service = new PackageDownloadService();
        service.strategies = List.of(new RecordingStorageStrategy(false));

        IOException exception = assertThrows(IOException.class, () -> service.download(URL, TARGET));

        assertEquals("No StorageStrategy found for URL: " + URL, exception.getMessage());
    }

    /**
     * Fake strategy recording the download invocation. Only {@link #canHandle(String)} drives selection.
     */
    private static class RecordingStorageStrategy implements StorageStrategy {

        private final boolean handles;
        private int downloadCount;
        private String lastUrl;
        private Path lastTarget;

        private RecordingStorageStrategy(boolean handles) {
            this.handles = handles;
        }

        @Override
        public boolean canHandle(String url) {
            return handles;
        }

        @Override
        public void download(String url, Path target) {
            downloadCount++;
            lastUrl = url;
            lastTarget = target;
        }

        @Override
        public void upload(String key, byte[] bytes, String contentType) {
            throw new UnsupportedOperationException("Upload not used by PackageDownloadService");
        }
    }
}
