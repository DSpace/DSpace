/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.storage.bitstore;

import java.io.IOException;
import java.io.InputStream;

import org.dspace.content.Bitstream;

/**
 * Optional capability interface for {@link BitStoreService} implementations which are able to
 * retrieve only a part (byte range) of a stored bitstream natively, e.g. via an HTTP
 * {@code Range} request against an S3 compatible object store.
 * <p>
 * Using native range retrieval avoids reading the complete object from the assetstore
 * when a client only requests a small part of a (potentially very large) file.
 *
 * @author Qin Zhao (ULB Darmstadt)
 */
public interface RangeReadableBitStore {

    /**
     * Retrieve a byte range of the given bitstream directly from the assetstore.
     * The caller is responsible for closing the returned stream.
     *
     * @param bitstream the bitstream to read from
     * @param offset    zero-based position of the first byte to return
     * @param length    number of bytes to return, starting at {@code offset}
     * @return an input stream containing exactly the requested bytes
     * @throws IOException              if the range cannot be read from the assetstore
     * @throws IllegalArgumentException if the requested range lies outside the bitstream
     */
    InputStream getRange(Bitstream bitstream, long offset, long length) throws IOException;

    /** A request-scoped reader bound to one object. Close each returned stream before opening the next. */
    @FunctionalInterface
    interface RangeReader {
        InputStream open(long offset, long length) throws IOException;
    }

    /** Resolve all entity-dependent data now. Never retain the Bitstream or its Context. */
    default RangeReader prepareRangeReader(Bitstream bitstream) throws IOException {
        throw new IOException("Assetstore does not support detached range reads");
    }
}
