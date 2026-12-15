/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.storage;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Shows that the same upload/download flow works unchanged with two different storage backends:
 * the local file system and an in-memory store. Swapping the backend only changes the strategy
 * that is injected, not the calling code.
 *
 * @author Vincenzo Mecca (vins01-4science - vincenzo.mecca at 4science.com)
 */
public class PackageStorageSwapTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void testSameRoundTripWorksWithBothBackends() throws IOException {
        byte[] content = bytes("package-content");
        Path localTarget = tempFolder.newFile("local-download.zip").toPath();
        Path memoryTarget = tempFolder.newFile("memory-download.zip").toPath();

        runRoundTrip(new LocalFileStorageStrategy(tempFolder.getRoot().toPath()),
            "file:ingestion/item.zip", content, localTarget);
        runRoundTrip(new InMemoryStorageStrategy(),
            "mem:ingestion/item.zip", content, memoryTarget);

        assertArrayEquals(content, Files.readAllBytes(localTarget));
        assertArrayEquals(content, Files.readAllBytes(memoryTarget));
        assertArrayEquals(Files.readAllBytes(localTarget), Files.readAllBytes(memoryTarget));
    }

    @Test
    public void testTwoBackendsCoexistAndAreSelectedByKey() throws IOException {
        Path baseDir = tempFolder.newFolder("store").toPath();
        LocalFileStorageStrategy local = new LocalFileStorageStrategy(baseDir);
        InMemoryStorageStrategy memory = new InMemoryStorageStrategy();

        PackageUploadService uploadService = new PackageUploadService();
        uploadService.strategies = List.of(local, memory);

        uploadService.upload("file:ingestion/local.zip", bytes("local"), "application/zip");
        uploadService.upload("mem:ingestion/memory.zip", bytes("memory"), "application/zip");

        assertTrue(Files.exists(baseDir.resolve("ingestion/local.zip")));
        assertArrayEquals(bytes("local"), Files.readAllBytes(baseDir.resolve("ingestion/local.zip")));
        assertArrayEquals(bytes("memory"), memory.get("mem:ingestion/memory.zip"));
    }

    private void runRoundTrip(StorageStrategy strategy, String key, byte[] content, Path target)
        throws IOException {
        PackageUploadService uploadService = new PackageUploadService();
        uploadService.strategies = List.of(strategy);

        PackageDownloadService downloadService = new PackageDownloadService();
        downloadService.strategies = List.of(strategy);

        uploadService.upload(key, content, "application/zip");
        downloadService.download(key, target);
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Minimal local file system strategy used to prove backend substitutability.
     */
    private static class LocalFileStorageStrategy implements StorageStrategy {

        private static final String PREFIX = "file:";

        private final Path baseDir;

        private LocalFileStorageStrategy(Path baseDir) {
            this.baseDir = baseDir;
        }

        @Override
        public boolean canHandle(String url) {
            return url.startsWith(PREFIX);
        }

        @Override
        public void download(String url, Path target) throws IOException {
            Files.copy(resolve(url), target, StandardCopyOption.REPLACE_EXISTING);
        }

        @Override
        public void upload(String key, byte[] bytes, String contentType) throws IOException {
            Path target = resolve(key);
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
        }

        private Path resolve(String key) {
            return baseDir.resolve(key.substring(PREFIX.length()));
        }
    }

    /**
     * Minimal in-memory strategy used to prove backend substitutability.
     */
    private static class InMemoryStorageStrategy implements StorageStrategy {

        private static final String PREFIX = "mem:";

        private final Map<String, byte[]> store = new HashMap<>();

        @Override
        public boolean canHandle(String url) {
            return url.startsWith(PREFIX);
        }

        @Override
        public void download(String url, Path target) throws IOException {
            Files.write(target, store.get(url));
        }

        @Override
        public void upload(String key, byte[] bytes, String contentType) {
            store.put(key, bytes.clone());
        }

        private byte[] get(String key) {
            return store.get(key);
        }
    }
}
