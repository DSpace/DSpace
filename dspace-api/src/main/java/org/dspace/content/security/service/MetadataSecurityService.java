/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.security.service;

import java.util.List;

import org.dspace.content.DSpaceObject;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.core.Context;

/**
 * Service to check metadata security.
 *
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 *
 */
public interface MetadataSecurityService {


    /**
     * Return all the metadata values of the given item filtered by permission evaluations.
     *
     * @param context   DSpace Context
     * @param dso       the dso
     * @param schema    the metadata schema
     * @param element   the metadata element
     * @param qualifier the metadata qualifier, or null for unqualified metadata
     * @param language  the metadata language, or null for any language
     * @return the metadata values filtered by permissions
     */
    <T extends DSpaceObject> List<MetadataValue> getPermissionFilteredMetadataValues(Context context, T dso,
                                                                                     String schema,
                                                            String element, String qualifier, String language);

    /**
     * Returns all the metadata values of the given dso filtered by permission
     * evaluations.
     *
     * @param  context the DSpace Context
     * @param  dso     the dso
     * @return         the metadata values
     */
    <T extends DSpaceObject> List<MetadataValue> getPermissionFilteredMetadataValues(Context context, T dso);

    /**
     * Returns all the metadata values of the given dso filtered by permission
     * evaluations and language preferences.
     * 
     * <p>This method applies the same security filtering as {@link #getPermissionFilteredMetadataValues}
     * but additionally filters metadata by the current locale language from the context.
     * Only metadata values matching the current user's language preference are included
     * in the result.</p>
     *
     * @param  context                 the DSpace Context
     * @param  dso                     the dso
     * @return                         the metadata values filtered by both permissions and language
     */
    <T extends DSpaceObject> List<MetadataValue> getPermissionAndLangFilteredMetadataFields(Context context, T dso);

    /**
     * Returns the metadata values of the given item that are publicly visible.
     *
     * <p>The result is request-independent and deterministic: it never consults the current
     * request, a submission context, administrator status, item ownership, trusted groups or
     * edit permissions. A withdrawn item exposes no public values.</p>
     *
     * @param  item the item whose metadata values are evaluated
     * @return      the publicly visible metadata values, or an empty list if the item is
     *              {@code null}, withdrawn, or its metadata cannot be read
     */
    List<MetadataValue> getPublicMetadataValues(Item item);

    /**
     * Returns the metadata values of the given item and field that are publicly visible.
     *
     * <p>The result is request-independent and deterministic, following the same rules as
     * {@link #getPublicMetadataValues(Item)}.</p>
     *
     * @param  item      the item whose metadata values are evaluated
     * @param  schema    the metadata schema
     * @param  element   the metadata element
     * @param  qualifier the metadata qualifier, or {@code null} for unqualified metadata
     * @return           the publicly visible metadata values of the requested field, or an
     *                   empty list if the item is {@code null}, withdrawn, or its metadata
     *                   cannot be read
     */
    List<MetadataValue> getPublicMetadataValues(Item item, String schema, String element, String qualifier);

    /**
     * Checks whether the given metadata value of the given item is publicly visible.
     *
     * <p>The check is request-independent and deterministic: it never consults the current
     * request, a submission context, administrator status, item ownership, trusted groups or
     * edit permissions. A value is public only when the item is not withdrawn, the field is
     * public or not hidden, and the value's security level is either unset or grants access
     * through its evaluator with no user context. Any evaluation failure makes the value not
     * public.</p>
     *
     * @param  item          the item owning the metadata value
     * @param  metadataValue the metadata value to evaluate
     * @return               {@code true} if the value is publicly visible, {@code false} otherwise
     */
    boolean isPublicMetadataValue(Item item, MetadataValue metadataValue);
}
