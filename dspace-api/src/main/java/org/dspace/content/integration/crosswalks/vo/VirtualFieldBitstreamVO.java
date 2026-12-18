/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.integration.crosswalks.vo;

/**
 * A value object that contains a bundleName, type, mimeType and limit.
 *
 * @author Mohamed Eskander (mohamed.eskander at 4science.it)
 */
public class VirtualFieldBitstreamVO {

    private String bundleName;
    private String type;
    private String mimeType;
    private int limit;

    /**
     * Returns the name of the bundle containing the bitstreams.
     */
    public String getBundleName() {
        return bundleName;
    }

    /**
     * Sets the name of the bundle containing the bitstreams.
     */
    public void setBundleName(String bundleName) {
        this.bundleName = bundleName;
    }

    /**
     * Returns the bitstream type.
     */
    public String getType() {
        return type;
    }

    /**
     * Sets the bitstream type.
     */
    public void setType(String type) {
        this.type = type;
    }

    /**
     * Returns the MIME type of the bitstreams.
     */
    public String getMimeType() {
        return mimeType;
    }

    /**
     * Sets the MIME type of the bitstreams.
     */
    public void setMimeType(String mimeType) {
        this.mimeType = mimeType;
    }

    /**
     * Returns the maximum number of bitstreams to consider.
     */
    public int getLimit() {
        return limit;
    }

    /**
     * Sets the maximum number of bitstreams to consider.
     */
    public void setLimit(int limit) {
        this.limit = limit;
    }
}