/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout.script.service;

import org.apache.commons.lang3.BooleanUtils;

/**
 * Single place used by both {@link DynamicLayoutToolValidator} and
 * {@link org.dspace.layout.script.service.impl.DynamicLayoutToolParserImpl} implementations to decide
 * whether a cell value of the dynamic layout workbook represents a valid boolean, and to convert it to a
 * {@code boolean}. Keeping the check and the conversion in one place avoids the validator and the parser
 * silently drifting apart on which values are accepted.
 */
public final class DynamicLayoutBooleanUtils {

    private DynamicLayoutBooleanUtils() {
    }

    /**
     * Checks whether the given value is one of the values in
     * {@link DynamicLayoutToolValidator#ALLOWED_BOOLEAN_VALUES}, ignoring case.
     *
     * @param  value the cell value to check
     * @return       true if the value is a recognized boolean literal
     */
    public static boolean isValidBoolean(String value) {
        return DynamicLayoutToolValidator.ALLOWED_BOOLEAN_VALUES.stream()
            .anyMatch(allowed -> allowed.equalsIgnoreCase(value));
    }

    /**
     * Converts the given value to a {@code boolean}. The value is expected to have already been validated
     * with {@link #isValidBoolean(String)}; values that are not recognized boolean literals are treated as
     * {@code false}, consistently with {@link BooleanUtils#toBoolean(String)}.
     *
     * @param  value the cell value to convert
     * @return       the boolean represented by the value
     */
    public static boolean toBoolean(String value) {
        return BooleanUtils.toBoolean(value);
    }

}
