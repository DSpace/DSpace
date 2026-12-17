/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout;

/**
 * The kinds of content a {@link DynamicLayoutBox} can display.
 */
public enum DynamicLayoutBoxTypes {
    IIIFVIEWER,
    METADATA,
    RELATION,
    // TODO will be implemented by https://github.com/DSpace/DSpace/issues/11782
    METRICS,
    COLLECTIONS,
    VERSIONING,
}
