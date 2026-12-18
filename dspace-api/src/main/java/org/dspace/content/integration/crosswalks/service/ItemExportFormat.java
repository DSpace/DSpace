/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.integration.crosswalks.service;

/**
 *  ItemExportFormat representation.
 *
 * @author Alessandro Martelli (alessandro.martelli at 4science.it)
 *
 */
public class ItemExportFormat {
    private String id;
    private String mimeType;
    private String entityType;
    private String molteplicity;

    /**
     * Returns the identifier of the export format.
     */
    public String getId() {
        return id;
    }

    /**
     * Sets the identifier of the export format.
     */
    public void setId(String id) {
        this.id = id;
    }

    /**
     * Returns the MIME type of the export format.
     */
    public String getMimeType() {
        return mimeType;
    }

    /**
     * Sets the MIME type of the export format.
     */
    public void setMimeType(String mimeType) {
        this.mimeType = mimeType;
    }

    /**
     * Returns the entity type supported by the export format.
     */
    public String getEntityType() {
        return entityType;
    }

    /**
     * Sets the entity type supported by the export format.
     */
    public void setEntityType(String entityTypeId) {
        this.entityType = entityTypeId;
    }

    /**
     * Returns the multiplicity (single, multiple or both) of the export format.
     */
    public String getMolteplicity() {
        return molteplicity;
    }

    /**
     * Sets the multiplicity (single, multiple or both) of the export format.
     */
    public void setMolteplicity(String molteplicity) {
        this.molteplicity = molteplicity;
    }
}
