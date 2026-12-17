/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.enhancer.source;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dspace.content.Item;
import org.dspace.content.MetadataFieldName;
import org.dspace.content.MetadataValue;
import org.dspace.content.security.service.MetadataSecurityService;

/**
 * A {@link MetadataSource} that wraps another source and returns only the values that are publicly visible.
 *
 * <p>Values are read from the wrapped source, then kept only if the item has a publicly visible metadata
 * value with the same value, language and authority (authority confidence is ignored). Each public value
 * can match at most one raw value, so repeated values are handled correctly. The order of the wrapped
 * source is preserved.</p>
 *
 * <p>Visibility comes from {@link MetadataSecurityService#getPublicMetadataValues}, so it does not depend
 * on the current user or request. This makes the result safe to store for all readers.</p>
 *
 * <p>On any runtime failure the source logs an error and returns an empty list, so nothing is exposed.</p>
 *
 * @author Adamo Fapohunda (adamo.fapohunda at 4science.com)
 */
public class SecuredMetadataSource implements MetadataSource {

    private static final Logger log = LogManager.getLogger(SecuredMetadataSource.class);

    private final MetadataSource delegate;
    private final Item item;
    private final MetadataSecurityService metadataSecurityService;

    /**
     * Create a source that returns only the publicly visible values of the wrapped source.
     *
     * @param delegate                the source providing the candidate values
     * @param item                    the item the values belong to
     * @param metadataSecurityService the service used to determine which values are public
     */
    public SecuredMetadataSource(MetadataSource delegate, Item item,
                                 MetadataSecurityService metadataSecurityService) {
        this.delegate = delegate;
        this.item = item;
        this.metadataSecurityService = metadataSecurityService;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns only the values of the wrapped source that are publicly visible. The result is empty
     * if a dependency is missing, the field is blank or malformed, or a runtime error occurs.</p>
     *
     * @param field the metadata field in {@code schema.element[.qualifier]} form
     * @return the public values, in the order of the wrapped source; never {@code null}
     */
    @Override
    public List<RawMetadataValue> getValues(String field) {
        if (delegate == null || item == null || metadataSecurityService == null) {
            return Collections.emptyList();
        }
        if (field == null || field.isBlank()) {
            return Collections.emptyList();
        }

        try {
            List<RawMetadataValue> rawValues = delegate.getValues(field);
            if (rawValues == null) {
                return Collections.emptyList();
            }

            MetadataFieldName fieldName = new MetadataFieldName(field);
            List<MetadataValue> allowedValues = metadataSecurityService.getPublicMetadataValues(
                    item, fieldName.schema, fieldName.element, fieldName.qualifier);
            return filter(rawValues, allowedValues);
        } catch (RuntimeException e) {
            log.error("Unable to resolve secured metadata values for item {} and field {}",
                    itemId(), field);
            return Collections.emptyList();
        }
    }

    /**
     * Keep the raw values that match an allowed value by value, language and authority.
     * Each allowed value matches at most one raw value; the raw order is preserved.
     *
     * @param rawValues     the values read from the wrapped source
     * @param allowedValues the publicly visible values, may be {@code null}
     * @return the matching raw values, never {@code null}
     */
    private List<RawMetadataValue> filter(List<RawMetadataValue> rawValues, List<MetadataValue> allowedValues) {
        if (allowedValues == null || allowedValues.isEmpty()) {
            return Collections.emptyList();
        }

        Map<MetadataKey, Integer> available = new HashMap<>();
        for (MetadataValue allowedValue : allowedValues) {
            if (allowedValue != null) {
                available.merge(keyOf(allowedValue), 1, Integer::sum);
            }
        }

        List<RawMetadataValue> result = new ArrayList<>();
        for (RawMetadataValue rawValue : rawValues) {
            if (rawValue == null) {
                continue;
            }
            MetadataKey key = new MetadataKey(rawValue.value(), rawValue.language(), rawValue.authority());
            Integer remaining = available.get(key);
            if (remaining != null && remaining > 0) {
                result.add(rawValue);
                if (remaining == 1) {
                    available.remove(key);
                } else {
                    available.put(key, remaining - 1);
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Build the correlation key of a persisted metadata value.
     *
     * @param metadataValue the metadata value
     * @return the key identifying the value, its language and its authority
     */
    private static MetadataKey keyOf(MetadataValue metadataValue) {
        return new MetadataKey(metadataValue.getValue(), metadataValue.getLanguage(),
                metadataValue.getAuthority());
    }

    /**
     * Read the item identifier for logging without exposing any metadata content.
     *
     * @return the item UUID, or {@code null} when it cannot be read
     */
    private UUID itemId() {
        try {
            return item.getID();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Correlation key of a metadata value, excluding the authority confidence.
     *
     * @param value     the metadata value
     * @param language  the value language, may be {@code null}
     * @param authority the value authority, may be {@code null}
     */
    private record MetadataKey(String value, String language, String authority) {

        private MetadataKey {
            Objects.requireNonNull(value, "A metadata key must have a non-null value");
        }
    }

}
