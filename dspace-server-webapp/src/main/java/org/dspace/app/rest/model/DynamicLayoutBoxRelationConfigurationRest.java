/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Size;

/**
 * @author Danilo Di Nuzzo (danilo.dinuzzo at 4science.it)
 *
 */
public class DynamicLayoutBoxRelationConfigurationRest implements DynamicLayoutBoxConfigurationRest {


    public static final String NAME = "boxrelationconfiguration";

    /**
     * Maximum length of the generated discovery configuration name, which has the form
     * {@code RELATION.<entity type label>.<box shortname>}: the "RELATION." prefix (9) + the entity type label (32,
     * {@code entity_type.label}) + '.' (1) + the box shortname (255, {@code dynamic_layout_box.shortname}).
     */
    private static final int DISCOVERY_CONFIGURATION_MAX_LENGTH = 9 + 32 + 1 + 255;

    @JsonProperty(value = "discovery-configuration")
    @Size(max = DISCOVERY_CONFIGURATION_MAX_LENGTH)
    private String discoveryConfiguration;

    private String type = NAME;

    /**
     * Returns the type.
     */
    public String getType() {
        return type;
    }

    /**
     * Sets the type.
     */
    public void setType(String type) {
        this.type = type;
    }

    /**
     * Returns the discovery configuration.
     */
    public String getDiscoveryConfiguration() {
        return discoveryConfiguration;
    }

    /**
     * Sets the discovery configuration.
     */
    public void setDiscoveryConfiguration(String configuration) {
        this.discoveryConfiguration = configuration;
    }
}
