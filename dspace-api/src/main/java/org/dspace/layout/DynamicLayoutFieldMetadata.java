/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/**
 * Layout field that renders the values of the metadata field it is bound to
 * (see {@link DynamicLayoutField#getMetadataField()}).
 *
 * @author Danilo Di Nuzzo (danilo.dinuzzo at 4science.it)
 *
 */
@Entity(name = "DynamicLayoutFieldMetadata")
@DiscriminatorValue(DynamicLayoutFieldMetadata.METADATA_FIELD_TYPE)
public class DynamicLayoutFieldMetadata extends DynamicLayoutField {

    public static final String METADATA_FIELD_TYPE = "METADATA";

    public static final String METADATAGROUP_FIELD_TYPE = "METADATAGROUP";

}
