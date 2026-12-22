/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.solr;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.dspace.services.ConfigurationService;
import org.dspace.storage.secure.SecureFileAccess;

/**
 * Resolves the target directory for a SOLR core export or import.
 *
 * <p>The resolver has a single responsibility: turn the configured allowed root(s)
 * plus an optional caller-supplied directory into a safe absolute path.</p>
 *
 * <p>An absolute caller-supplied directory is used as given; a relative one is resolved
 * against the current working directory, so the result matches the path the operator
 * typed in the shell. In both cases the resolved directory must stay inside one of the
 * configured allowed roots, so path-traversal attempts and arbitrary filesystem
 * locations are rejected before any file is written or read.</p>
 *
 * @author Vincenzo Mecca (vins01-4science - vincenzo.mecca at 4science.com)
 */
public class SolrCoreExportImportDirectoryResolver {

    private final ConfigurationService configurationService;

    /**
     * Creates a resolver.
     *
     * @param configurationService the DSpace configuration service
     */
    public SolrCoreExportImportDirectoryResolver(ConfigurationService configurationService) {
        this.configurationService = configurationService;
    }

    /**
     * Resolves the export target directory.
     *
     * <p>Every export is placed in its own unique sub-directory so that concurrent
     * exports can never overwrite each other's files.
     *
     * @param requestedDirectory the caller-supplied directory, absolute or relative to the
     *                           current working directory; may be blank
     * @return the validated, absolute export directory
     */
    public Path resolveExport(String requestedDirectory) {
        return resolve(Operation.EXPORT, requestedDirectory);
    }

    /**
     * Resolves the import source directory.
     *
     * @param requestedDirectory the caller-supplied directory, absolute or relative to the
     *                           current working directory; may be blank
     * @return the validated, absolute import directory
     */
    public Path resolveImport(String requestedDirectory) {
        return resolve(Operation.IMPORT, requestedDirectory);
    }

    private Path resolve(Operation operation, String requestedDirectory) {
        List<Path> roots = resolveRoots(operation);
        Path target = resolveTarget(operation, roots, requestedDirectory);
        if (operation.createsUniqueSubDirectory()) {
            target = target.resolve(UUID.randomUUID().toString());
        }
        return target;
    }

    /**
     * Resolves the configured root directories. For operations that write to disk the
     * configured allowed directories are created first, because the base directory must
     * exist for {@link SecureFileAccess} to resolve its real path.
     */
    private List<Path> resolveRoots(Operation operation) {
        List<String> allowedDirectories = getAllowedDirectories(operation);
        if (allowedDirectories.isEmpty()) {
            throw new IllegalArgumentException("No allowed base directory configured for "
                    + operation.purpose());
        }
        if (operation.requiresWritableRoot()) {
            createDirectories(operation, allowedDirectories);
        }
        List<Path> roots = new ArrayList<>();
        for (String rootPath : allowedDirectories) {
            try {
                roots.add(Paths.get(SecureFileAccess.calculateAbsolutePathUsingCwd(rootPath)).toRealPath());
            } catch (IOException e) {
                throw new IllegalArgumentException("Invalid " + operation.purpose() + " root directory '"
                        + rootPath + "': " + e.getMessage(), e);
            }
        }
        return roots;
    }

    private List<String> getAllowedDirectories(Operation operation) {
        String[] configured = configurationService.getArrayProperty(operation.allowedDirProperty(),
                new String[] { getDefaultDirectory(operation) });
        return Arrays.stream(configured)
                     .map(String::trim)
                     .filter(StringUtils::isNotBlank)
                     .collect(Collectors.toList());
    }

    private String getDefaultDirectory(Operation operation) {
        String directory = configurationService.getProperty(operation.defaultDirProperty());
        if (StringUtils.isBlank(directory)) {
            throw new IllegalArgumentException("A dspace.cfg entry for '"
                    + operation.defaultDirProperty() + "' does not exist.");
        }
        // collapse duplicated separators introduced by ${...} placeholders
        return Strings.CS.replace(directory, File.separator + File.separator, File.separator);
    }

    /**
     * Turns the caller-supplied directory into an absolute path. Absolute values are used
     * as given, relative values are resolved against the current working directory, and
     * the result is validated against the configured allowed roots.
     */
    private Path resolveTarget(Operation operation, List<Path> roots, String requestedDirectory) {
        if (StringUtils.isBlank(requestedDirectory)) {
            return roots.get(0);
        }
        Path requested = Paths.get(requestedDirectory);
        Path target = requested.isAbsolute()
                ? requested.normalize()
                : workingDirectory().resolve(requested).normalize();
        Path validated;
        try {
            validated = SecureFileAccess.validatePathForWrite(target.toString(),
                    roots.stream().map(Path::toString).collect(Collectors.toList()), operation.purpose());
        } catch (IOException e) {
            throw new IllegalArgumentException("Directory '" + requestedDirectory + "' is outside the allowed "
                    + operation.purpose() + " directory/directories " + roots, e);
        }
        ensureRealPathIsInsideRoots(validated, roots, requestedDirectory);
        return validated;
    }

    /**
     * Rejects targets that are textually inside a root but reach outside it through a
     * symlinked directory. {@link SecureFileAccess#validatePathForWrite} cannot detect
     * this when the final path does not exist yet, so the real path of the deepest
     * existing ancestor is checked here as well.
     */
    private void ensureRealPathIsInsideRoots(Path target, List<Path> roots, String requestedDirectory) {
        Path existing = target;
        while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
            existing = existing.getParent();
        }
        if (existing == null) {
            return;
        }
        Path realTarget;
        try {
            realTarget = existing.toRealPath().resolve(existing.relativize(target)).normalize();
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot resolve directory '" + requestedDirectory + "': "
                    + e.getMessage(), e);
        }
        if (roots.stream().noneMatch(realTarget::startsWith)) {
            throw new IllegalArgumentException("Directory '" + requestedDirectory + "' is outside the allowed "
                    + "directory/directories " + roots);
        }
    }

    /**
     * The directory relative paths are resolved against.
     *
     * @return the current working directory
     */
    protected Path workingDirectory() {
        return Paths.get("").toAbsolutePath();
    }

    private void createDirectories(Operation operation, List<String> allowedDirectories) {
        for (String allowedDirectory : allowedDirectories) {
            try {
                Files.createDirectories(
                        Paths.get(SecureFileAccess.calculateAbsolutePathUsingCwd(allowedDirectory)));
            } catch (IOException e) {
                throw new IllegalArgumentException("Cannot create configured " + operation.purpose()
                        + " directory '" + allowedDirectory + "': " + e.getMessage(), e);
            }
        }
    }

    /**
     * The operations supported by the resolver. Keeping the per-operation configuration
     * here means a new operation is added in a single place.
     */
    private enum Operation {

        EXPORT("solr-core-export.allowed.dir", "dspace.export.dir", "solr-core-export", true),
        IMPORT("solr-core-import.allowed.dir", "dspace.import.dir", "solr-core-import", false);

        private final String allowedDirProperty;
        private final String defaultDirProperty;
        private final String purpose;
        private final boolean uniqueSubDirectory;

        Operation(String allowedDirProperty, String defaultDirProperty, String purpose,
                  boolean uniqueSubDirectory) {
            this.allowedDirProperty = allowedDirProperty;
            this.defaultDirProperty = defaultDirProperty;
            this.purpose = purpose;
            this.uniqueSubDirectory = uniqueSubDirectory;
        }

        String allowedDirProperty() {
            return allowedDirProperty;
        }

        String defaultDirProperty() {
            return defaultDirProperty;
        }

        String purpose() {
            return purpose;
        }

        boolean createsUniqueSubDirectory() {
            return uniqueSubDirectory;
        }

        boolean requiresWritableRoot() {
            return this == EXPORT;
        }
    }
}
