/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.storage;

import java.io.IOException;
import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Uploads package content using the first {@link StorageStrategy} that can handle the given key.
 * <p>
 * The strategy list is injected by Spring, so this service contains no backend-specific logic.
 *
 * @author Vincenzo Mecca (vins01-4science - vincenzo.mecca at 4science.com)
 */
public class PackageUploadService implements InitializingBean {

    private static final Logger log = LogManager.getLogger(PackageUploadService.class);

    @Autowired
    List<StorageStrategy> strategies;

    @Override
    public void afterPropertiesSet() {
        strategies.forEach(s -> log.info("  — {}", s.getClass().getSimpleName()));
    }

    /**
     * Uploads the given content using the first strategy that accepts the key.
     *
     * @param key         the destination key (e.g. bucket and object path)
     * @param bytes       the content to upload
     * @param contentType the content MIME type
     * @throws IOException if no strategy can handle the key or the upload fails
     */
    public void upload(String key, byte[] bytes, String contentType) throws IOException {
        for (StorageStrategy strategy : strategies) {
            if (strategy.canHandle(key)) {
                log.debug("Selected strategy {} for key {}", strategy.getClass().getSimpleName(), key);
                strategy.upload(key, bytes, contentType);
                return;
            }
        }

        throw new IOException("No StorageStrategy found for key: " + key);
    }

}
