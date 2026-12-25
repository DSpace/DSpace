/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.storage.bitstore;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.opendal.Metadata;
import org.apache.opendal.OpenDALException;
import org.apache.opendal.Operator;
import org.apache.opendal.OperatorOutputStream;
import org.apache.opendal.WriteOptions;
import org.dspace.content.Bitstream;
import org.dspace.core.Utils;
import org.dspace.services.ConfigurationService;

/**
 * Stores bitstreams under the configured OpenDAL backend root. A single operator
 * serves the lifetime of the Spring bean, with one reader or writer per transfer.
 */
public class OpenDALBitStoreService extends BaseBitStoreService implements AutoCloseable {
    private static final String REGISTERED_FLAG = "-R";

    private final ConfigurationService configuration;
    private boolean useRelativePath;
    private volatile Operator operator;

    /**
     * @param configuration the DSpace configuration containing assetstore.opendal settings
     */
    public OpenDALBitStoreService(ConfigurationService configuration) {
        this.configuration = configuration;
    }

    @Override
    public boolean isEnabled() {
        return configuration.getBooleanProperty("assetstore.opendal.enabled", false);
    }

    @Override
    public boolean isInitialized() {
        return operator != null;
    }

    @Override
    public synchronized void init() throws IOException {
        if (isInitialized() || !isEnabled()) {
            return;
        }

        String scheme = configuration.getProperty("assetstore.opendal.scheme");
        if (StringUtils.isBlank(scheme)) {
            throw new IOException("Set assetstore.opendal.scheme to enable OpenDAL storage");
        }
        useRelativePath = configuration.getBooleanProperty("assetstore.opendal.useRelativePath", false);
        Properties properties = configuration.getPropertiesWithPrefix("assetstore.opendal.config");
        Map<String, String> options = new HashMap<>();
        for (String name : properties.stringPropertyNames()) {
            options.put(name, properties.getProperty(name));
        }
        if ("fs".equals(scheme) || "file".equals(scheme)) {
            String root = options.get("root");
            if (StringUtils.isBlank(root) || !new File(root).isAbsolute()) {
                throw new IOException("Set assetstore.opendal.config.root to an absolute directory");
            }
            // Without staging, opening an fs writer truncates the existing file even if we abort.
            if (StringUtils.isBlank(options.get("atomic_write_dir"))) {
                options.put("atomic_write_dir", root);
            }
        }
        try {
            operator = Operator.of(scheme, options);
        } catch (LinkageError e) {
            throw new IOException("Cannot load OpenDAL. Check the native library for this platform", e);
        } catch (OpenDALException e) {
            throw new IOException("Cannot initialize OpenDAL storage for " + scheme, e);
        }
    }

    @Override
    public synchronized void close() {
        if (operator != null) {
            operator.close();
            operator = null;
        }
    }

    private Operator getOperator() throws IOException {
        Operator current = operator;
        if (current == null) {
            throw new IOException("OpenDAL storage is disabled or has not been initialized");
        }
        return current;
    }

    @Override
    public String generateId() {
        return Utils.generateKey();
    }

    private String getKey(Bitstream bitstream) throws IOException {
        String id = bitstream.getInternalId();
        boolean registered = id.startsWith(REGISTERED_FLAG);
        if (registered) {
            id = id.substring(REGISTERED_FLAG.length());
        }
        // Registered paths may name nested objects, but must stay within the store root.
        if (StringUtils.isBlank(id) || id.startsWith("/") || id.endsWith("/") || id.contains("\\")
                || List.of(id.split("/")).contains("..")) {
            throw new IOException("Invalid OpenDAL bitstream path");
        }
        if (useRelativePath && !registered) {
            id = sanitizeIdentifier(id);
            return getIntermediatePath(id).replace(File.separatorChar, '/') + id;
        }
        return id;
    }

    @Override
    public InputStream get(Bitstream bitstream) throws IOException {
        Operator store = getOperator();
        String key = getKey(bitstream);
        try {
            // OpenDAL defers opening the object until the first read. get() must report missing assets.
            store.stat(key);
            InputStream in = store.createInputStream(key);
            return new InputStream() {
                @Override
                public void close() throws IOException {
                    in.close();
                }

                @Override
                public int read() throws IOException {
                    try {
                        return in.read();
                    } catch (OpenDALException e) {
                        throw new IOException(e);
                    }
                }

                @Override
                public int read(byte[] buffer, int offset, int length) throws IOException {
                    try {
                        return in.read(buffer, offset, length);
                    } catch (OpenDALException e) {
                        throw new IOException(e);
                    }
                }
            };
        } catch (OpenDALException e) {
            throw new IOException("Cannot read bitstream " + key, e);
        }
    }

    @Override
    public void put(Bitstream bitstream, InputStream inputStream) throws IOException {
        DigestInputStream source = new DigestInputStream(inputStream, DigestUtils.getMd5Digest());
        long size;
        try {
            size = upload(bitstream, source);
        } catch (OpenDALException e) {
            throw new IOException("Cannot store bitstream " + bitstream.getInternalId(), e);
        }
        bitstream.setSizeBytes(size);
        bitstream.setChecksum(Utils.toHex(source.getMessageDigest().digest()));
        bitstream.setChecksumAlgorithm(CSA);
    }

    /**
     * Close the source before committing the writer. OpenDAL's close() would otherwise commit
     * a partial object on a source failure. Both abort() and close() release the native writer.
     */
    private long upload(Bitstream bitstream, InputStream source) throws IOException {
        OperatorOutputStream out = null;
        long size;
        try (source) {
            Operator store = getOperator();
            String key = getKey(bitstream);
            WriteOptions options = WriteOptions.builder()
                    .contentType("application/octet-stream")
                    .contentDisposition(key)
                    .build();
            out = store.createOutputStream(key, options);
            size = source.transferTo(out);
        } catch (IOException | RuntimeException | Error failure) {
            if (out != null) {
                try {
                    out.abort();
                } catch (OpenDALException e) {
                    failure.addSuppressed(e);
                }
            }
            throw failure;
        }
        out.close();
        return size;
    }

    @Override
    public Map<String, Object> about(Bitstream bitstream, List<String> attrs) throws IOException {
        Operator store = getOperator();
        String key = getKey(bitstream);
        try {
            Metadata stat = store.stat(key);
            Map<String, Object> metadata = new HashMap<>();
            putValueIfExistsKey(attrs, metadata, SIZE_BYTES, stat.contentLength);
            if (stat.lastModified != null) {
                putValueIfExistsKey(attrs, metadata, MODIFIED, String.valueOf(stat.lastModified.toEpochMilli()));
            }
            putValueIfExistsKey(attrs, metadata, "ContentType", stat.contentType);
            putValueIfExistsKey(attrs, metadata, "ContentDisposition", stat.contentDisposition);
            putValueIfExistsKey(attrs, metadata, "ContentEncoding", stat.contentEncoding);
            putValueIfExistsKey(attrs, metadata, "ContentLanguage", stat.contentLanguage);
            putValueIfExistsKey(attrs, metadata, CHECKSUM_ALGORITHM, CSA);
            if (attrs.contains(CHECKSUM)) {
                // ETags are not necessarily MD5 digests, especially for multipart uploads.
                try (InputStream in = store.createInputStream(key)) {
                    metadata.put(CHECKSUM, DigestUtils.md5Hex(in));
                    metadata.put(CHECKSUM_ALGORITHM, CSA);
                }
            }
            return metadata;
        } catch (OpenDALException e) {
            if (e.getCode() == OpenDALException.Code.NotFound) {
                return null;
            }
            throw new IOException("Cannot get metadata for bitstream " + key, e);
        }
    }

    @Override
    public void remove(Bitstream bitstream) throws IOException {
        Operator store = getOperator();
        String key = getKey(bitstream);
        try {
            store.delete(key);
        } catch (OpenDALException e) {
            throw new IOException("Cannot delete bitstream " + key, e);
        }
    }
}
