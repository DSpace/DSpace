/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.solr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.dspace.services.ConfigurationService;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Unit tests for {@link SolrCoreExportImportDirectoryResolver}.
 *
 * <p>These tests exercise the pure directory-resolution logic with a mocked
 * {@link ConfigurationService}, so no running DSpace instance is required.
 * They verify that the resolver:</p>
 * <ul>
 *   <li>accepts absolute directories that stay below an allowed root;</li>
 *   <li>resolves relative directories against the current working directory;</li>
 *   <li>rejects absolute paths and relative paths outside the allowed roots;</li>
 *   <li>creates the configured root on demand for exports;</li>
 *   <li>gives every export its own unique sub-directory.</li>
 * </ul>
 *
 * @author Vincenzo Mecca (vins01-4science - vincenzo.mecca at 4science.com)
 */
public class SolrCoreExportImportDirectoryResolverTest {

    private static final String EXPORT_ALLOWED_PROPERTY = "solr-core-export.allowed.dir";
    private static final String IMPORT_ALLOWED_PROPERTY = "solr-core-import.allowed.dir";
    private static final String EXPORT_DEFAULT_PROPERTY = "dspace.export.dir";
    private static final String IMPORT_DEFAULT_PROPERTY = "dspace.import.dir";

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    private ConfigurationService configurationService;
    private Path exportRoot;
    private Path importRoot;

    /**
     * Builds a mocked configuration exposing an existing export and import root.
     *
     * @throws Exception if the temporary roots cannot be created
     */
    @Before
    public void setUp() throws Exception {
        configurationService = mock(ConfigurationService.class);
        exportRoot = tempFolder.newFolder("exports").toPath().toRealPath();
        importRoot = tempFolder.newFolder("imports").toPath().toRealPath();

        when(configurationService.getProperty(EXPORT_DEFAULT_PROPERTY)).thenReturn(exportRoot.toString());
        when(configurationService.getProperty(IMPORT_DEFAULT_PROPERTY)).thenReturn(importRoot.toString());
        when(configurationService.getArrayProperty(eq(EXPORT_ALLOWED_PROPERTY), any(String[].class)))
                .thenReturn(new String[] { exportRoot.toString() });
        when(configurationService.getArrayProperty(eq(IMPORT_ALLOWED_PROPERTY), any(String[].class)))
                .thenReturn(new String[] { importRoot.toString() });
    }

    private SolrCoreExportImportDirectoryResolver resolver() {
        return resolverAt(exportRoot);
    }

    /**
     * Builds a resolver whose relative paths are resolved against the given directory,
     * emulating a CLI invocation from that working directory.
     */
    private SolrCoreExportImportDirectoryResolver resolverAt(Path workingDirectory) {
        return new SolrCoreExportImportDirectoryResolver(configurationService) {
            @Override
            protected Path workingDirectory() {
                return workingDirectory;
            }
        };
    }

    private void assertUniqueSubDirectory(Path expectedParent, Path resolved) {
        assertEquals("Resolved directory must be a direct child of the expected parent",
                expectedParent.normalize(), resolved.getParent().normalize());
        try {
            UUID.fromString(resolved.getFileName().toString());
        } catch (IllegalArgumentException e) {
            fail("Resolved directory name is not a unique UUID: " + resolved.getFileName());
        }
    }

    /**
     * An absolute requested directory below the root is used as given, from any working directory.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveExport_absolutePathBelowRoot_isAccepted() throws Exception {
        Path requested = exportRoot.resolve("test-export");

        Path resolved = resolverAt(tempFolder.newFolder("elsewhere").toPath()).resolveExport(requested.toString());

        assertUniqueSubDirectory(requested, resolved);
    }

    /**
     * The configured root itself is a valid absolute target, and the unique sub-directory
     * is created below it.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveExport_absoluteRoot_isAccepted() throws Exception {
        Path resolved = resolverAt(tempFolder.newFolder("elsewhere").toPath())
                .resolveExport(exportRoot.toString());

        assertUniqueSubDirectory(exportRoot, resolved);
    }

    /**
     * A relative requested directory is resolved against the working directory: running from
     * the export root with {@code -d test-export} lands in {@code <root>/test-export}.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveExport_relativePathFromRoot_isAccepted() throws Exception {
        Path resolved = resolverAt(exportRoot).resolveExport("test-export");

        assertUniqueSubDirectory(exportRoot.resolve("test-export"), resolved);
    }

    /**
     * A {@code ..} segment is allowed as long as the result stays inside the root: running
     * from {@code <root>/test-export} with {@code -d ../test-export2} lands in the root.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveExport_relativeParentTraversalInsideRoot_isAccepted() throws Exception {
        Path workingDirectory = Files.createDirectories(exportRoot.resolve("test-export"));

        Path resolved = resolverAt(workingDirectory).resolveExport("../test-export2");

        assertUniqueSubDirectory(exportRoot.resolve("test-export2"), resolved);
    }

    /**
     * A relative requested directory only works from the root: from another working
     * directory the same value points outside the allowed root and must be rejected.
     */
    @Test
    public void testResolveExport_relativePathFromOtherDirectory_isRejected() throws Exception {
        Path elsewhere = tempFolder.newFolder("elsewhere").toPath();

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> resolverAt(elsewhere).resolveExport("test-export"));

        assertTrue(thrown.getMessage().contains("outside the allowed"));
    }

    /**
     * An absolute requested directory outside the root must be rejected.
     */
    @Test
    public void testResolveExport_absolutePathOutsideRoot_isRejected() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> resolver().resolveExport("/etc"));

        assertTrue(thrown.getMessage().contains("outside the allowed"));
    }

    /**
     * A blank requested directory falls back to the configured root.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveExport_blankRequested_usesRoot() throws Exception {
        Path resolved = resolver().resolveExport("   ");

        assertUniqueSubDirectory(exportRoot, resolved);
    }

    /**
     * The configured export root is created on demand when it does not exist yet.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveExport_createsConfiguredRootWhenMissing() throws Exception {
        Path missingRoot = exportRoot.resolve("created-on-demand");
        when(configurationService.getArrayProperty(eq(EXPORT_ALLOWED_PROPERTY), any(String[].class)))
                .thenReturn(new String[] { missingRoot.toString() });

        Path resolved = resolver().resolveExport(null);

        assertTrue("Configured root must be created before use", Files.isDirectory(missingRoot));
        assertUniqueSubDirectory(missingRoot, resolved);
    }

    /**
     * A {@code ..} traversal escaping the root must be rejected.
     */
    @Test
    public void testResolveExport_traversalRequested_isRejected() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> resolver().resolveExport("../outside"));

        assertTrue(thrown.getMessage().contains("outside the allowed"));
    }

    /**
     * A nested traversal that normalises back outside the root must be rejected.
     */
    @Test
    public void testResolveExport_nestedTraversalRequested_isRejected() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> resolver().resolveExport("nested/../../outside"));

        assertTrue(thrown.getMessage().contains("outside the allowed"));
    }

    /**
     * A symlink inside the root that points outside it must be rejected: a textual path
     * check alone would accept it because the resolved path starts with the root.
     *
     * @throws Exception if the test setup fails unexpectedly
     */
    @Test
    public void testResolveExport_symlinkEscapingRoot_isRejected() throws Exception {
        Path outside = tempFolder.newFolder("outside").toPath().toRealPath();
        Path link = exportRoot.resolve("link-out");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (UnsupportedOperationException | IOException e) {
            Assume.assumeNoException("Symbolic links are not supported on this platform", e);
        }

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> resolver().resolveExport(link.toString()));
        assertTrue(thrown.getMessage().contains("outside the allowed"));

        IllegalArgumentException nestedThrown = assertThrows(IllegalArgumentException.class,
                () -> resolver().resolveExport(link.resolve("nested").toString()));
        assertTrue(nestedThrown.getMessage().contains("outside the allowed"));
    }

    /**
     * Imports must resolve to the configured root without adding a unique sub-directory.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveImport_doesNotCreateUniqueSubDirectory() throws Exception {
        Path resolved = resolver().resolveImport(null);

        assertEquals(importRoot, resolved);
    }

    /**
     * An absolute import directory below the root is used as given.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveImport_absolutePathBelowRoot_isAccepted() throws Exception {
        Path requested = Files.createDirectories(importRoot.resolve("incoming"));

        Path resolved = resolver().resolveImport(requested.toString());

        assertEquals(requested, resolved);
    }

    /**
     * A relative import directory is resolved against the working directory.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveImport_relativePathFromRoot_isAccepted() throws Exception {
        Path requested = Files.createDirectories(importRoot.resolve("incoming"));

        Path resolved = resolverAt(importRoot).resolveImport("incoming");

        assertEquals(requested, resolved);
    }

    /**
     * A relative import directory resolving outside the allowed roots must be rejected.
     */
    @Test
    public void testResolveImport_relativePathOutsideRoot_isRejected() throws Exception {
        Path elsewhere = tempFolder.newFolder("import-elsewhere").toPath();

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> resolverAt(elsewhere).resolveImport("incoming"));

        assertTrue(thrown.getMessage().contains("outside the allowed"));
    }

    /**
     * An empty allowed-directory list must be rejected instead of silently writing anywhere.
     */
    @Test
    public void testResolveExport_noAllowedDirectoryConfigured_isRejected() {
        when(configurationService.getArrayProperty(eq(EXPORT_ALLOWED_PROPERTY), any(String[].class)))
                .thenReturn(new String[0]);

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> resolver().resolveExport(null));

        assertTrue(thrown.getMessage().contains("No allowed base directory"));
    }

    /**
     * A missing or blank default directory property must be reported clearly.
     */
    @Test
    public void testResolveExport_blankDefaultDirectoryProperty_isRejected() {
        when(configurationService.getProperty(EXPORT_DEFAULT_PROPERTY)).thenReturn("   ");

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> resolver().resolveExport(null));

        assertTrue(thrown.getMessage().contains(EXPORT_DEFAULT_PROPERTY));
    }

    /**
     * When no allowed list is configured the default directory property is used.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveImport_usesDefaultDirectoryWhenAllowedListEmpty() throws Exception {
        Path defaultImport = tempFolder.newFolder("import-default").toPath().toRealPath();
        when(configurationService.getProperty(IMPORT_DEFAULT_PROPERTY)).thenReturn(defaultImport.toString());
        when(configurationService.getArrayProperty(eq(IMPORT_ALLOWED_PROPERTY), any(String[].class)))
                .thenAnswer(invocation -> invocation.getArgument(1));

        Path resolved = resolver().resolveImport(null);

        assertEquals(defaultImport, resolved);
    }

    /**
     * Multiple configured roots must all be honoured: an absolute path below the second
     * root is valid even though the first root is the default target.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveExport_absolutePathBelowSecondaryRoot_isAccepted() throws Exception {
        Path secondaryRoot = tempFolder.newFolder("secondary-exports").toPath().toRealPath();
        when(configurationService.getArrayProperty(eq(EXPORT_ALLOWED_PROPERTY), any(String[].class)))
                .thenReturn(new String[] { exportRoot.toString(), secondaryRoot.toString() });

        Path requested = secondaryRoot.resolve("test-export");
        Path resolved = resolver().resolveExport(requested.toString());

        assertUniqueSubDirectory(requested, resolved);
    }

    /**
     * Each export call must produce a distinct sub-directory to avoid collisions.
     *
     * @throws Exception if the resolution fails unexpectedly
     */
    @Test
    public void testResolveExport_generatesDifferentSubDirectoryPerCall() throws Exception {
        SolrCoreExportImportDirectoryResolver resolver = resolver();

        Path first = resolver.resolveExport(null);
        Path second = resolver.resolveExport(null);

        assertNotEquals("Concurrent exports must not share a directory", first, second);
        assertEquals(first.getParent(), second.getParent());
    }
}
