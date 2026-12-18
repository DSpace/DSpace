/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.integration.crosswalks.model;

import static java.lang.String.join;
import static org.apache.commons.lang3.ArrayUtils.isNotEmpty;

import java.util.Arrays;

import org.dspace.content.integration.crosswalks.ReferCrosswalk;

/**
 * Models a template line used in the {@link ReferCrosswalk}.
 *
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 *
 */
public final class TemplateLine {

    private static final String ITEM_TEMPLATE_FIELD = "item.template";

    private static final String VIRTUAL_FIELD = "virtual";

    private static final String IF_GROUP_FIELD = "if";

    private static final String METADATA_GROUP_FIELD = "group";

    private static final String RELATION_GROUP_FIELD = "relation";

    private static final String GROUP_START_FIELD = "start";

    private static final String GROUP_END_FIELD = "end";


    private final String beforeField;

    private final String afterField;

    private final String field;

    private final String[] fieldBits;

    /**
     * Constructor with beforeField only to map lines without a field.
     *
     * @param beforeField the section of the line before the field
     */
    public TemplateLine(String beforeField) {
        this(beforeField, null, null);
    }

    /**
     * Full constructor.
     *
     * @param beforeField the section of the line before the field
     * @param afterField the section of the line after the field
     * @param field the field
     */
    public TemplateLine(String beforeField, String afterField, String field) {
        super();
        this.beforeField = beforeField;
        this.afterField = afterField;
        this.field = field;
        this.fieldBits = field != null ? field.split("\\.") : null;
    }

    /**
     * Returns the text placed before the field value.
     */
    public String getBeforeField() {
        return beforeField;
    }

    /**
     * Returns the text placed after the field value.
     */
    public String getAfterField() {
        return afterField;
    }

    /**
     * Returns the field expression of this line.
     */
    public String getField() {
        return field;
    }

    /**
     * Returns the dot-separated parts of the field expression.
     */
    public String[] getFieldBits() {
        return fieldBits;
    }

    /**
     * Checks whether the field is a virtual field.
     */
    public boolean isVirtualField() {
        return isNotEmpty(fieldBits) && fieldBits.length > 1 && VIRTUAL_FIELD.equals(fieldBits[0]);
    }

    /**
     * Checks whether the field is the item template field.
     */
    public boolean isTemplateField() {
        return ITEM_TEMPLATE_FIELD.equals(field);
    }


    /**
     * Checks whether the field starts a metadata group.
     */
    public boolean isMetadataGroupStartField() {
        return isMetadataGroupField() && GROUP_START_FIELD.equals(fieldBits[2]);
    }

    /**
     * Checks whether the field ends a metadata group.
     */
    public boolean isMetadataGroupEndField() {
        return isMetadataGroupField() && GROUP_END_FIELD.equals(fieldBits[2]);
    }

    /**
     * Checks whether the field is a metadata group field.
     */
    public boolean isMetadataGroupField() {
        return isNotEmpty(fieldBits) && fieldBits.length == 3 && METADATA_GROUP_FIELD.equals(fieldBits[0]);
    }


    /**
     * Checks whether the field starts a relation group.
     */
    public boolean isRelationGroupStartField() {
        return isRelationGroupField() && GROUP_START_FIELD.equals(fieldBits[2]);
    }

    /**
     * Checks whether the field ends the relation group with the given name.
     */
    public boolean isRelationGroupEndField(String relationName) {
        return isRelationGroupField() && GROUP_END_FIELD.equals(fieldBits[2]) && getRelationName().equals(relationName);
    }

    /**
     * Checks whether the field is a relation group field.
     */
    public boolean isRelationGroupField() {
        return isNotEmpty(fieldBits) && fieldBits.length == 3 && RELATION_GROUP_FIELD.equals(fieldBits[0]);
    }


    /**
     * Checks whether the field starts an if group.
     */
    public boolean isIfGroupStartField() {
        return isIfGroupField() && GROUP_START_FIELD.equals(fieldBits[fieldBits.length - 1]);
    }

    /**
     * Checks whether the field ends the if group with the given condition.
     */
    public boolean isIfGroupEndField(String ifCondition) {
        return isIfGroupField() && GROUP_END_FIELD.equals(fieldBits[fieldBits.length - 1])
            && getIfCondition().equals(ifCondition);
    }

    /**
     * Checks whether the field is an if group field.
     */
    public boolean isIfGroupField() {
        return isNotEmpty(fieldBits) && IF_GROUP_FIELD.equals(fieldBits[0]);
    }


    /**
     * Returns the virtual field name, or null if the field is not virtual.
     */
    public String getVirtualFieldName() {
        return isVirtualField() ? fieldBits[1] : null;
    }

    /**
     * Returns the metadata field of the group, or null if not a metadata group field.
     */
    public String getMetadataGroupFieldName() {
        return isMetadataGroupField() ? fieldBits[1].replaceAll("-", ".") : null;
    }

    /**
     * Returns the relation name, or null if the field is not a relation group field.
     */
    public String getRelationName() {
        return isRelationGroupField() ? fieldBits[1] : null;
    }

    /**
     * Returns the condition of the if group, or null if not an if group field.
     */
    public String getIfCondition() {
        return isIfGroupField() ? join(".", Arrays.copyOfRange(fieldBits, 1, fieldBits.length - 1)) : null;

    }

    /**
     * Returns the name of the if condition without negation, or null if not an if group field.
     */
    public String getIfConditionName() {
        if (!isIfGroupField()) {
            return null;
        }

        return fieldBits[1].equals("not") ? fieldBits[2] : fieldBits[1];
    }

}
