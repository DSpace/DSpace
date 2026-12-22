/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.solr;

import static org.dspace.app.launcher.ScriptLauncher.getConfig;
import static org.dspace.app.launcher.ScriptLauncher.handleScript;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

import org.apache.commons.io.file.PathUtils;
import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.app.scripts.handler.impl.TestDSpaceRunnableHandler;
import org.dspace.scripts.factory.ScriptServiceFactory;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Integration tests for the SOLR core export/import directory hardening.
 *
 * <p>Validates that the {@code solr-core-management} CLI script keeps every
 * target directory inside a configured allowed root, gives each export its own
 * unique sub-directory, and rejects absolute and relative paths that escape the
 * allowed roots before anything is written or read.</p>
 *
 * <p>The export tests deliberately point {@code solr.server} at an unreachable
 * address so the run fails immediately after the directory has been resolved and
 * created, without contacting a real SOLR instance.</p>
 *
 * @author Vincenzo Mecca (vins01-4science - vincenzo.mecca at 4science.com)
 */
public class SolrCoreExportImportIT extends AbstractIntegrationTestWithDatabase {

    private static final String SCRIPT_NAME = "solr-core-management";
    private static final String EXPORT_DIRECTORY_PREFIX = "Using export directory: ";
    private static final String IMPORT_DIRECTORY_PREFIX = "Using import directory: ";
    private static final String UNREACHABLE_SOLR = "http://localhost:1";

    private ConfigurationService configurationService =
            DSpaceServicesFactory.getInstance().getConfigurationService();

    private Path exportRoot;

    /**
     * Creates a temporary export root and registers it as the allowed directory.
     *
     * @throws Exception if the temporary root cannot be created
     */
    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        exportRoot = Files.createTempDirectory("solrCoreExportTest");
        configurationService.setProperty("solr-core-export.allowed.dir",
                new String[] { exportRoot.toString() });
    }

    /**
     * Removes the temporary export root and restores the shared test state.
     *
     * @throws Exception if the cleanup fails
     */
    @After
    @Override
    public void destroy() throws Exception {
        if (Files.exists(exportRoot)) {
            PathUtils.delete(exportRoot);
        }
        super.destroy();
    }

    /**
     * An absolute {@code -d} below the configured root must be accepted and each export
     * must land in its own unique sub-directory which is actually created on disk.
     *
     * @throws Exception if the script cannot be executed
     */
    @Test
    public void testExportDirectoryIsPlacedUnderConfiguredRootWithUniqueSubDirectory() throws Exception {
        configurationService.setProperty("solr.server", UNREACHABLE_SOLR);

        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();
        handleScript(new String[] { SCRIPT_NAME, "-m", "export", "-c", "search", "-d",
                        exportRoot.resolve("custom").toString() },
                getConfig(kernelImpl), handler, kernelImpl, eperson);

        Path resolved = extractDirectory(handler, EXPORT_DIRECTORY_PREFIX);
        assertNotNull("The script must log the resolved export directory", resolved);
        assertTrue("The resolved export directory must be created on disk", Files.isDirectory(resolved));
        assertEquals("The directory must stay under the configured root",
                exportRoot.toRealPath().resolve("custom"), resolved.getParent());
        UUID.fromString(resolved.getFileName().toString());
    }

    /**
     * A relative {@code -d} pointing outside the configured root must be rejected and
     * must not create any directory outside the configured root.
     *
     * @throws Exception if the script cannot be executed
     */
    @Test
    public void testExportRejectsPathTraversalOutsideConfiguredRoot() throws Exception {
        assertScriptIsDiscoverable();
        Path escaped = exportRoot.getParent().resolve("solr-export-escaped-" + UUID.randomUUID());

        String[] args = { SCRIPT_NAME, "-m", "export", "-c", "search", "-d",
                "../" + escaped.getFileName() };

        assertEquals("An escaping directory must make the script fail", 1, runDSpaceScript(args));
        assertFalse("The escaped directory must not be created", Files.exists(escaped));
    }

    /**
     * An absolute {@code -d} must be rejected even when the target exists.
     *
     * @throws Exception if the script cannot be executed
     */
    @Test
    public void testExportRejectsAbsoluteDirectoryOutsideConfiguredRoot() throws Exception {
        assertScriptIsDiscoverable();
        Path absolute = Files.createTempDirectory("solrAbsoluteExport");
        try {
            String[] args = { SCRIPT_NAME, "-m", "export", "-c", "search", "-d", absolute.toString() };

            assertEquals("An absolute directory must make the script fail", 1, runDSpaceScript(args));
            assertFalse("Nothing must be written to the absolute directory",
                    Files.list(absolute).findAny().isPresent());
        } finally {
            Files.deleteIfExists(absolute);
        }
    }

    /**
     * The import flow must share the same containment guarantees as the export flow.
     *
     * @throws Exception if the script cannot be executed
     */
    @Test
    public void testImportRejectsPathTraversalOutsideConfiguredRoot() throws Exception {
        assertScriptIsDiscoverable();
        Path importRoot = Files.createTempDirectory("solrCoreImportTest");
        configurationService.setProperty("solr-core-import.allowed.dir",
                new String[] { importRoot.toString() });
        Path escaped = importRoot.getParent().resolve("solr-import-escaped-" + UUID.randomUUID());
        try {
            String[] args = { SCRIPT_NAME, "-m", "import", "-c", "search", "-d",
                    "../" + escaped.getFileName() };

            assertEquals("An escaping directory must make the script fail", 1, runDSpaceScript(args));
            assertFalse("The escaped directory must not be created", Files.exists(escaped));
        } finally {
            Files.deleteIfExists(importRoot);
        }
    }

    /**
     * A valid absolute import directory must stay inside the configured import root.
     *
     * @throws Exception if the script cannot be executed
     */
    @Test
    public void testImportDirectoryResolvedUnderConfiguredRoot() throws Exception {
        Path importRoot = Files.createTempDirectory("solrCoreImportPositive");
        configurationService.setProperty("solr-core-import.allowed.dir",
                new String[] { importRoot.toString() });
        try {
            TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();
            handleScript(new String[] { SCRIPT_NAME, "-m", "import", "-c", "search", "-d",
                            importRoot.resolve("incoming").toString() },
                    getConfig(kernelImpl), handler, kernelImpl, eperson);

            Path resolved = extractDirectory(handler, IMPORT_DIRECTORY_PREFIX);
            assertNotNull("The script must log the resolved import directory", resolved);
            assertEquals("The directory must stay under the configured root",
                    importRoot.toRealPath().resolve("incoming"), resolved);
        } finally {
            Files.deleteIfExists(importRoot);
        }
    }

    /**
     * Guards the negative tests against a false positive: if the script were not
     * registered, the launcher would report "Command not found" and return the same
     * non-zero status as a rejected directory.
     */
    private void assertScriptIsDiscoverable() {
        assertNotNull("The solr-core-management script must be registered in the test context",
                ScriptServiceFactory.getInstance().getScriptService().getScriptConfiguration(SCRIPT_NAME));
    }

    private Path extractDirectory(TestDSpaceRunnableHandler handler, String prefix) {
        return handler.getInfoMessages().stream()
                .filter(message -> message != null && message.startsWith(prefix))
                .map(message -> message.substring(prefix.length()).trim())
                .map(Paths::get)
                .findFirst()
                .orElse(null);
    }
}
