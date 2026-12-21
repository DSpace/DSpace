/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.model;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.dspace.app.rest.RestResourceController;

/**
 * The ItemExportFormatRest REST resource.
 *
 * @author Alessandro Martelli (alessandro.martelli at 4science.it)
 *
 */
public class ItemExportFormatRest extends BaseObjectRest<String> {

    private static final long serialVersionUID = 1L;

    /**
     * Category of the REST resource.
     */
    public static final String CATEGORY = RestModel.INTEGRATION;
    /**
     * Name of the REST resource.
     */
    public static final String NAME = "itemexportformat";
    /**
     * Plural name of the REST resource.
     */
    public static final String PLURAL_NAME = "itemexportformats";

    @Size(max = 256)
    private String mimeType;
    @Size(max = 32)
    private String entityType;
    @Pattern(regexp = "SINGLE|MULTIPLE|SINGLE_AND_MULTIPLE")
    private String molteplicity;

    @Override
    public String getType() {
        return NAME;
    }

    @Override
    public String getTypePlural() {
        return PLURAL_NAME;
    }

    @Override
    public String getCategory() {
        return CATEGORY;
    }

    @Override
    public Class<?> getController() {
        return RestResourceController.class;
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
