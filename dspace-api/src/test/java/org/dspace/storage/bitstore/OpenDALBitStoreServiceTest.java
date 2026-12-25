/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.storage.bitstore;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.dspace.AbstractDSpaceTest;
import org.dspace.content.Bitstream;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.dspace.storage.bitstore.factory.StorageServiceFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mock;

/**
 * Exercises the configured store through DSpace and the native OpenDAL bindings.
 */
public class OpenDALBitStoreServiceTest extends AbstractDSpaceTest {
    private static final String ID = "0123456789";
    private static final String MD5 = "900150983cd24fb0d6963f7d28e17f72";

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Mock
    private Bitstream bitstream;
    private ConfigurationService configuration;
    private BitstreamStorageServiceImpl storage;
    private OpenDALBitStoreService store;
    private Path root;

    @Before
    public void setUp() throws Exception {
        configuration = DSpaceServicesFactory.getInstance().getConfigurationService();
        storage = (BitstreamStorageServiceImpl) StorageServiceFactory.getInstance().getBitstreamStorageService();
        store = (OpenDALBitStoreService) storage.getStores().get(2);
        root = folder.newFolder("container", "assets").toPath();
        when(bitstream.getInternalId()).thenReturn(ID);
        configuration.setProperty("assetstore.opendal.scheme", "fs");
        configuration.setProperty("assetstore.opendal.config.root", root.toString());
        configuration.setProperty("assetstore.opendal.enabled", true);
    }

    @After
    public void tearDown() {
        store.close();
        configuration.setProperty("assetstore.opendal.enabled", false);
        configuration.setProperty("assetstore.opendal.useRelativePath", false);
        configuration.setProperty("assetstore.opendal.scheme", null);
        configuration.setProperty("assetstore.opendal.config.root", null);
    }

    @Test
    public void readExistingAssetAndReplaceIt() throws Exception {
        Path file = Files.writeString(root.resolve(ID), "original");
        when(bitstream.getStoreNumber()).thenReturn(2);
        try (InputStream in = storage.retrieve(null, bitstream)) {
            assertArrayEquals("original".getBytes(UTF_8), in.readAllBytes());
        }

        store.put(bitstream, new ByteArrayInputStream("abc".getBytes(UTF_8)));
        assertEquals("abc", Files.readString(file));
        verify(bitstream).setSizeBytes(3L);
        verify(bitstream).setChecksumAlgorithm("MD5");
        verify(bitstream).setChecksum(MD5);
        assertEquals(Map.of("size_bytes", 3L, "modified", String.valueOf(Files.getLastModifiedTime(file).toMillis())),
                     store.about(bitstream, List.of("size_bytes", "modified")));

        // The checksum checker must detect changes to the stored bytes.
        Files.writeString(file, "");
        assertEquals(Map.of("checksum", "d41d8cd98f00b204e9800998ecf8427e", "checksum_algorithm", "MD5"),
                     storage.computeChecksum(null, bitstream));
        store.remove(bitstream);
        assertFalse(Files.exists(file));
        assertNull(store.about(bitstream, List.of("size_bytes")));
        assertThrows(IOException.class, () -> store.get(bitstream));
        store.remove(bitstream);
    }

    @Test
    public void relativeKeysAndRegisteredPaths() throws IOException {
        configuration.setProperty("assetstore.opendal.useRelativePath", true);
        store.init();
        byte[] content = new byte[65537];
        content[65536] = 42;
        store.put(bitstream, new ByteArrayInputStream(content));
        assertArrayEquals(content, Files.readAllBytes(root.resolve("01/23/45/" + ID)));

        when(bitstream.getInternalId()).thenReturn("-R01/23/45/" + ID);
        try (InputStream in = store.get(bitstream)) {
            assertArrayEquals(content, in.readAllBytes());
        }
        when(bitstream.getInternalId()).thenReturn("-R../other");
        assertThrows(IOException.class, () -> store.remove(bitstream));
    }

    @Test
    public void failedSourceDoesNotReplaceAnExistingAsset() throws IOException {
        store.init();
        Path file = Files.writeString(root.resolve(ID), "original");
        InputStream source = new InputStream() {
            private int remaining = 65536;

            @Override
            public int read() throws IOException {
                if (remaining-- > 0) {
                    return 1;
                }
                throw new IOException("interrupted upload");
            }
        };
        IOException error = assertThrows(IOException.class, () -> store.put(bitstream, source));
        assertEquals("interrupted upload", error.getMessage());
        assertEquals("original", Files.readString(file));
        verify(bitstream, never()).setSizeBytes(anyLong());
        verify(bitstream, never()).setChecksum(anyString());
        verify(bitstream, never()).setChecksumAlgorithm(anyString());
    }

    @Test
    public void disabledAndInvalidStoresCannotServeRequests() throws IOException {
        configuration.setProperty("assetstore.opendal.enabled", false);
        store.init();
        assertFalse(store.isInitialized());
        assertThrows(IOException.class, () -> store.get(bitstream));
        InputStream source = InputStream.nullInputStream();
        assertThrows(IOException.class, () -> store.put(bitstream, source));
        assertThrows(IOException.class, source::read);

        configuration.setProperty("assetstore.opendal.enabled", true);
        configuration.setProperty("assetstore.opendal.scheme", "invalid");
        assertThrows(IOException.class, store::init);
        assertFalse(store.isInitialized());
    }

    @Test
    public void emptyObjectSurvivesRepeatedInitialization() throws IOException {
        configuration.setProperty("assetstore.opendal.scheme", "memory");
        store.init();
        store.put(bitstream, InputStream.nullInputStream());
        store.init();
        assertTrue(store.isInitialized());
        assertEquals(Map.of("size_bytes", 0L), store.about(bitstream, List.of("size_bytes", "modified")));
        try (InputStream in = store.get(bitstream)) {
            assertEquals(-1, in.read());
        }
        store.close();
        assertFalse(store.isInitialized());
    }
}
