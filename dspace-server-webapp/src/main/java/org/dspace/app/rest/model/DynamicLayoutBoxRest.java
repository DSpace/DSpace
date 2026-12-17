/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The DynamicLayoutBox REST Resource
 * 
 * @author Danilo Di Nuzzo (danilo.dinuzzo at 4science.it)
 *
 */
public class DynamicLayoutBoxRest implements Serializable {

    private static final long serialVersionUID = 1759482359230180793L;

    public static final String FIELDS = "fields";
    public static final String SECURITY_METADATA = "securitymetadata";
    public static final String CONFIGURATON = "configuration";

    private Integer id;

    @Size(max = 255)
    private String shortname;

    @Size(max = 255)
    private String header;

    @NotNull
    @Size(max = 32)
    private String entityType;

    @NotNull
    private Boolean collapsed;

    @NotNull
    private Boolean minor;

    @Size(max = 255)
    private String style;

    @NotNull
    private Integer security;

    @Size(max = 255)
    private String boxType;

    private Integer maxColumns;

    @Valid
    private DynamicLayoutBoxConfigurationRest configuration;

    private List<String> metadataSecurityFields = new ArrayList<String>();

    private Boolean container = true;

    /**
     * Returns the shortname.
     */
    public String getShortname() {
        return shortname;
    }

    /**
     * Sets the shortname.
     */
    public void setShortname(String shortname) {
        this.shortname = shortname;
    }

    /**
     * This attribute is the label or the i18n key to use to present the section to the user
     * @return
     */
    public String getHeader() {
        return header;
    }

    /**
     * This attribute is the label or the i18n key to use to present the section to the user
     * @param header
     */
    public void setHeader(String header) {
        this.header = header;
    }

    /**
     * Returns the entity type.
     */
    public String getEntityType() {
        return entityType;
    }

    /**
     * Sets the entity type.
     */
    public void setEntityType(String entityType) {
        this.entityType = entityType;
    }

    /**
     * Returns the collapsed.
     */
    public Boolean getCollapsed() {
        return collapsed;
    }

    /**
     * Sets the collapsed.
     */
    public void setCollapsed(Boolean collapsed) {
        this.collapsed = collapsed;
    }

    /**
     * This attribute is used to flag box that should be ignored in the determination of the tab visualization
     * @return
     */
    public Boolean getMinor() {
        return minor;
    }

    /**
     * This attribute is used to flag box that should be ignored in the determination of the tab visualization
     * @param minor
     */
    public void setMinor(Boolean minor) {
        this.minor = minor;
    }

    /**
     * Returns the style.
     */
    public String getStyle() {
        return style;
    }

    /**
     * Sets the style.
     */
    public void setStyle(String style) {
        this.style = style;
    }

    /**
     * This field manages the visibility of the box
     * It can take the following values:
     * 0-PUBLIC
     * 1-ADMINISTRATOR
     * 2-OWNER ONLY
     * 3-OWNER & ADMINISTRATOR
     * 4-CUSTOM DATA
     * 5-CUSTOM DATA & ADMINISTRATOR
     * @return
     */
    public Integer getSecurity() {
        return security;
    }

    /**
     * This field manages the visibility of the box
     * It can take the following values:
     * 0-PUBLIC
     * 1-ADMINISTRATOR
     * 2-OWNER ONLY
     * 3-OWNER & ADMINISTRATOR
     * 4-CUSTOM DATA
     * 5-CUSTOM DATA & ADMINISTRATOR
     * @param security
     */
    public void setSecurity(Integer security) {
        this.security = security;
    }

    /**
     * This attribute is used to choice the appropriate component. It could be metadata, search, bibliometrics
     * @return
     */
    public String getBoxType() {
        return boxType;
    }

    /**
     * This attribute is used to choice the appropriate component. It could be metadata, search, bibliometrics
     * @param boxType
     */
    public void setBoxType(String boxType) {
        this.boxType = boxType;
    }

    /**
     * Returns the max columns.
     */
    public Integer getMaxColumns() {
        return maxColumns;
    }

    /**
     * Sets the max columns.
     */
    public void setMaxColumns(Integer maxColumns) {
        this.maxColumns = maxColumns;
    }

    /**
     * Returns the metadata security fields.
     */
    public List<String> getMetadataSecurityFields() {
        return metadataSecurityFields;
    }

    /**
     * Sets the metadata security fields.
     */
    public void setMetadataSecurityFields(List<String> metadataSecurityFields) {
        this.metadataSecurityFields = metadataSecurityFields;
    }

    /**
     * Returns the configuration.
     */
    public DynamicLayoutBoxConfigurationRest getConfiguration() {
        return configuration;
    }

    /**
     * Sets the configuration.
     */
    public void setConfiguration(DynamicLayoutBoxConfigurationRest configuration) {
        this.configuration = configuration;
    }

    /**
     * Returns the id.
     */
    public Integer getId() {
        return id;
    }

    /**
     * Sets the id.
     */
    public void setId(Integer id) {
        this.id = id;
    }

    /**
     * @return the container
     */
    public Boolean isContainer() {
        return container;
    }

    /**
     * @param container the container to set
     */
    public void setContainer(Boolean container) {
        this.container = container;
    }
}
