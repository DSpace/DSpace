/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.enhancer.impl;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.apache.commons.lang3.StringUtils;
import org.dspace.authorize.AuthorizeException;
import org.dspace.content.Item;
import org.dspace.content.MetadataFieldName;
import org.dspace.content.MetadataValue;
import org.dspace.content.Relationship;
import org.dspace.content.authority.Choices;
import org.dspace.content.authority.service.AuthorityBackedRelationshipService;
import org.dspace.content.authority.service.MetadataAuthorityService;
import org.dspace.content.dto.MetadataValueDTO;
import org.dspace.content.enhancer.ItemEnhancer;
import org.dspace.content.enhancer.PublicReadAccess;
import org.dspace.content.enhancer.generator.RelationshipMetadataGenerator;
import org.dspace.content.enhancer.source.MetadataSource;
import org.dspace.content.enhancer.source.SecuredMetadataSource;
import org.dspace.content.enhancer.source.impl.ItemMetadataSource;
import org.dspace.content.security.service.MetadataSecurityService;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.MetadataValueService;
import org.dspace.content.service.RelationshipConfigurationService;
import org.dspace.content.service.RelationshipService;
import org.dspace.core.Context;
import org.dspace.core.exception.SQLRuntimeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Implementation of {@link ItemEnhancer} that derives the additional metadata declared by the
 * relationship configuration.
 *
 * <p>For each relationship-backed primary value, the enhancer resolves the configured
 * {@link RelationshipMetadataGenerator}, reads the metadata of the related entity through an
 * {@link ItemMetadataSource} and saves the extracted values on the owning item, with the
 * relationship id.</p>
 *
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 * @see ItemEnhancer
 * @see RelationshipMetadataGenerator
 * @see org.dspace.content.enhancer.consumer.ItemEnhancerConsumer
 */
public class RelatedEntityItemEnhancer implements ItemEnhancer {

    private static final Logger LOGGER = LoggerFactory.getLogger(RelatedEntityItemEnhancer.class);

    @Autowired
    private ItemService itemService;

    @Autowired
    private MetadataValueService metadataValueService;

    @Autowired
    private RelationshipConfigurationService relationshipConfigurationService;

    @Autowired
    private RelationshipService relationshipService;

    @Autowired
    private MetadataAuthorityService metadataAuthorityService;

    @Autowired
    private AuthorityBackedRelationshipService authorityBackedRelationshipService;

    @Autowired
    private MetadataSecurityService metadataSecurityService;

    /**
     * All items are eligible for relationship-based enhancement; the presence of relationships to
     * process is evaluated during {@link #enhance(Context, Item, boolean)}.
     *
     * @param context the DSpace context
     * @param item    the item to check
     * @return always {@code true}
     */
    @Override
    public boolean canEnhance(Context context, Item item) {
        return true;
    }

    /**
     * Derive and persist the additional metadata configured for the relationships of the given item.
     *
     * @param context  the DSpace context for database operations
     * @param item     the item whose relationship additionals are enhanced
     * @param deepMode when true, all derived values are rebuilt from scratch
     * @return true when at least one derived value was added, updated or removed
     * @throws SQLRuntimeException if database operations fail during enhancement
     */
    @Override
    public boolean enhance(Context context, Item item, boolean deepMode) {
        try {
            return enhanceWithDependencies(context, item, deepMode, new HashSet<>());
        } catch (SQLException e) {
            LOGGER.error("An error occurs enhancing item with id {}: {}", item.getID(), e.getMessage(), e);
            throw new SQLRuntimeException(e);
        } catch (AuthorizeException e) {
            LOGGER.error("Not authorized to enhance item with id {}: {}", item.getID(), e.getMessage(), e);
            throw new IllegalStateException(e);
        }
    }

    /**
     * Enhance the given item after refreshing the related items it derives metadata from. In deep mode,
     * the enhancement is propagated down through the configured relationships as well, so that all
     * descendants are rebuilt against the current ancestors. A shared visited set guards against cycles.
     *
     * @param context  the DSpace context
     * @param item     the item being enhanced
     * @param deepMode when true, all derived values are rebuilt from scratch and descendants are cascaded
     * @param visited  the items already processed in the current cascade
     * @return true when at least one derived value of the given item was added, updated or removed
     * @throws SQLException       if the derived values cannot be read or persisted
     * @throws AuthorizeException if a derived value cannot be removed due to missing permissions
     */
    private boolean enhanceWithDependencies(Context context, Item item, boolean deepMode, Set<UUID> visited)
        throws SQLException, AuthorizeException {
        if (item == null || !visited.add(item.getID())) {
            return false;
        }

        // Ancestors are refreshed first: the owner derives its values from their current metadata, which may
        // itself contain derived values copied from higher levels of the hierarchy.
        refreshRelatedItems(context, item, visited);
        boolean changed = enhanceRelationshipAdditionals(context, item, deepMode);
        if (deepMode) {
            refreshDependentItems(context, item, visited);
        }
        return changed;
    }

    /**
     * Enhance, hop by hop, the related items that provide the source values for the additionals of the
     * given item, updating them when their own derived values change.
     *
     * @param context the DSpace context
     * @param item    the item whose related source items are refreshed
     * @param visited the items already processed in the current cascade
     * @throws SQLException       if a related item cannot be read or enhanced
     * @throws AuthorizeException if a derived value of a related item cannot be persisted
     */
    private void refreshRelatedItems(Context context, Item item, Set<UUID> visited)
        throws SQLException, AuthorizeException {
        for (MetadataValue primary : new ArrayList<>(item.getMetadata())) {
            Relationship relationship = primary.getRelationship();
            if (relationship == null || !isConfigurationBacked(relationship)
                || !relationshipConfigurationService.isPrimaryMetadata(context, relationship, primary)) {
                continue;
            }
            Item owner = (Item) primary.getDSpaceObject();
            Set<String> targetFields = relationshipConfigurationService
                .getAdditionalMetadataFields(context, relationship, owner);
            if (targetFields.isEmpty()) {
                continue;
            }
            Item relatedItem = getRelatedItem(relationship, owner);
            if (relatedItem == null || visited.contains(relatedItem.getID())
                || !PublicReadAccess.isPubliclyReadable(context, relatedItem)) {
                continue;
            }
            enhanceCascadedItem(context, relatedItem, false, visited);
        }
    }

    /**
     * In deep mode, cascade the enhancement to the items that own relationship-backed metadata pointing
     * to the given item, so that changes on an ancestor reach all of its descendants.
     *
     * @param context the DSpace context
     * @param item    the item whose descendants are refreshed
     * @param visited the items already processed in the current cascade
     * @throws SQLException       if the dependent relationships or items cannot be read
     * @throws AuthorizeException if a derived value of a descendant cannot be persisted
     */
    private void refreshDependentItems(Context context, Item item, Set<UUID> visited)
        throws SQLException, AuthorizeException {
        // findByItem returns relationships on both sides, so the direct parents of the item are returned as
        // well. They must never be climbed back to: doing so would cascade down to every sibling.
        Set<UUID> parents = getParentIds(context, item);
        for (Relationship relationship : relationshipService.findByItem(context, item, -1, -1, false, false)) {
            if (!isConfigurationBacked(relationship)) {
                continue;
            }
            Item owner = getRelatedItem(relationship, item);
            if (owner == null || visited.contains(owner.getID()) || parents.contains(owner.getID())) {
                continue;
            }
            // Recurse even when this hop declares no additions of its own (for instance a direct
            // parent that only carries the link to the next level): deeper descendants may still
            // depend on the change.
            enhanceCascadedItem(context, owner, true, visited);
        }
    }

    /**
     * Enhance and persist an ancestor or descendant reached by the cascade. Derived values are
     * system-maintained, so removing, adding and persisting them must not depend on the current user having
     * WRITE permission on that item.
     *
     * @param context  the DSpace context
     * @param item     the cascaded item
     * @param deepMode whether the cascade continues down through the descendants
     * @param visited  the items already processed in the current cascade
     * @throws SQLException if the item cannot be enhanced or updated
     * @throws AuthorizeException if the update is rejected by the authorization system
     */
    private void enhanceCascadedItem(Context context, Item item, boolean deepMode, Set<UUID> visited)
            throws SQLException, AuthorizeException {
        context.turnOffAuthorisationSystem();
        try {
            if (enhanceWithDependencies(context, item, deepMode, visited)) {
                itemService.update(context, item);
            }
        } finally {
            context.restoreAuthSystemState();
        }
    }

    /**
     * Collect the ids of the items the given item points to through its own relationship-backed primary
     * values, that is its direct parents.
     *
     * @param context the DSpace context
     * @param item    the item whose parents are collected
     * @return the ids of the direct parents
     * @throws SQLException if the relationship configuration cannot be resolved
     */
    private Set<UUID> getParentIds(Context context, Item item) throws SQLException {
        Set<UUID> parents = new HashSet<>();
        for (MetadataValue primary : new ArrayList<>(item.getMetadata())) {
            Relationship relationship = primary.getRelationship();
            if (relationship == null || !isConfigurationBacked(relationship)
                || !relationshipConfigurationService.isPrimaryMetadata(context, relationship, primary)) {
                continue;
            }
            Item parent = getRelatedItem(relationship, item);
            if (parent != null) {
                parents.add(parent.getID());
            }
        }
        return parents;
    }

    /**
     * Derive and persist the additional metadata configured for the relationships of the given item.
     *
     * @param context  the DSpace context
     * @param item     the item whose relationship additionals are enhanced
     * @param deepMode when true, all derived values are rebuilt from scratch
     * @return true when at least one derived value was added, updated or removed
     * @throws SQLException       if the derived values cannot be read or persisted
     * @throws AuthorizeException if a derived value cannot be removed due to missing permissions
     */
    private boolean enhanceRelationshipAdditionals(Context context, Item item, boolean deepMode)
        throws SQLException, AuthorizeException {
        Map<AdditionalKey, List<MetadataValue>> current = getCurrentRelationshipAdditionals(context, item);
        DesiredState desired = getDesiredRelationshipAdditionals(context, item);
        return reconcileRelationshipAdditionals(context, item, current, desired, deepMode);
    }

    /**
     * Build the desired state of the relationship additionals, keyed by relationship and target field.
     *
     * @param context the DSpace context
     * @param item    the item being enhanced
     * @return the desired derived values together with the relationships that produce them
     * @throws SQLException if the relationship configuration or the related metadata cannot be read
     */
    private DesiredState getDesiredRelationshipAdditionals(Context context, Item item) throws SQLException {
        Map<AdditionalKey, List<MetadataValueDTO>> values = new LinkedHashMap<>();
        Map<Integer, Relationship> relationships = new LinkedHashMap<>();
        Map<UUID, Boolean> visibilityCache = new HashMap<>();

        for (MetadataValue primary : new ArrayList<>(item.getMetadata())) {
            Relationship relationship = primary.getRelationship();
            if (relationship == null || !isConfigurationBacked(relationship)
                || !relationshipConfigurationService.isPrimaryMetadata(context, relationship, primary)) {
                continue;
            }
            Item owner = (Item) primary.getDSpaceObject();
            Set<String> targetFields = relationshipConfigurationService
                .getAdditionalMetadataFields(context, relationship, owner);
            if (targetFields.isEmpty()) {
                continue;
            }

            relationships.putIfAbsent(relationship.getID(), relationship);
            Item relatedItem = getRelatedItem(relationship, owner);
            MetadataSource source = null;
            if (relatedItem != null) {
                boolean publiclyReadable = visibilityCache.computeIfAbsent(
                    relatedItem.getID(), uuid -> PublicReadAccess.isPubliclyReadable(context, relatedItem));
                if (publiclyReadable) {
                    source = new SecuredMetadataSource(new ItemMetadataSource(relatedItem, itemService),
                                                       relatedItem, metadataSecurityService);
                } else {
                    LOGGER.debug("Related item {} is not publicly readable, using an empty metadata source",
                                 relatedItem.getID());
                }
            }

            for (String targetField : targetFields) {
                Optional<RelationshipMetadataGenerator> generator = relationshipConfigurationService
                    .getMetadataGenerator(context, relationship, owner, targetField);
                if (generator.isEmpty()) {
                    continue;
                }

                RelationshipMetadataGenerator metadataGenerator = generator.get();
                List<MetadataValueDTO> extracted = source == null
                    ? List.of()
                    : metadataGenerator.extract(source);
                List<MetadataValueDTO> desiredValues = values.computeIfAbsent(
                    new AdditionalKey(relationship.getID(), targetField), key -> new ArrayList<>());
                if (!extracted.isEmpty()) {
                    for (MetadataValueDTO extractedValue : extracted) {
                        desiredValues.add(withTargetFieldAndAuthority(item, extractedValue, targetField,
                                                                      primary.getAuthority(),
                                                                      metadataGenerator.getSourceField(), relatedItem));
                    }
                }
            }
        }

        return new DesiredState(values, relationships);
    }

    /**
     * Copy an extracted value onto its configured target field, inheriting the primary authority when
     * the derived value does not declare one and its source field is not itself authority controlled.
     *
     * @param item             the item owning the derived value
     * @param extractedValue   the value produced by the generator
     * @param targetField      the fully qualified target field on the owning item
     * @param primaryAuthority the authority of the primary relationship value
     * @param sourceField      the field read on the related item
     * @param relatedItem      the item the value was read from, if any
     * @return the value to persist on the owning item
     */
    private MetadataValueDTO withTargetFieldAndAuthority(Item item, MetadataValueDTO extractedValue,
                                                         String targetField, String primaryAuthority,
                                                         String sourceField, Item relatedItem) {
        MetadataFieldName target = new MetadataFieldName(targetField);
        String authority = derivedAuthority(item, target, extractedValue.getAuthority(), primaryAuthority,
                                            sourceField, relatedItem);
        return new MetadataValueDTO(target.schema, target.element, target.qualifier,
                extractedValue.getLanguage(), extractedValue.getValue(), authority,
                isAuthorityAllowed(item, target) ? extractedValue.getConfidence() : Choices.CF_UNSET);
    }

    /**
     * Resolve the authority to stamp on a derived value. The authority declared by the extracted value
     * wins over the inherited primary authority, and neither is used when the target field is not
     * authority controlled on the owning item: such a value would be rejected on copy, for instance
     * when the item is versioned.
     *
     * <p>The primary relationship authority is only inherited when the source field is not itself
     * authority controlled. For an authority-controlled source field, a blank authority means the source
     * value has no authority, and copying the direct parent UUID would point at the wrong item (for
     * instance on multilingual hierarchy additionals).</p>
     *
     * @param item               the item owning the derived value
     * @param field              the parsed target field on the owning item
     * @param extractedAuthority the authority declared by the extracted value, if any
     * @param primaryAuthority   the authority of the primary relationship value, if any
     * @param sourceField        the field read on the related item
     * @param relatedItem        the item the value was read from, if any
     * @return the authority to persist, or null when the field does not support authorities
     */
    private String derivedAuthority(Item item, MetadataFieldName field, String extractedAuthority,
                                    String primaryAuthority, String sourceField, Item relatedItem) {
        String authority = extractedAuthority;
        if (StringUtils.isBlank(authority) && canInheritPrimaryAuthority(sourceField, relatedItem)) {
            authority = primaryAuthority;
        }
        if (StringUtils.isBlank(authority)) {
            return null;
        }
        return isAuthorityAllowed(item, field) ? authority : null;
    }

    /**
     * Whether the target field is authority controlled on the owning item. When it is not, the item service
     * ignores the authority and the confidence on insert, so the desired value must not carry them either
     * or the reconcile would never see the persisted value as equal.
     *
     * @param item  the item owning the derived value
     * @param field the parsed target field on the owning item
     * @return true when authority and confidence are persisted for the field
     */
    private boolean isAuthorityAllowed(Item item, MetadataFieldName field) {
        String fieldKey = metadataAuthorityService.makeFieldKey(field.schema, field.element, field.qualifier);
        return metadataAuthorityService.isAuthorityAllowed(fieldKey, item.getType(), item.getOwningCollection());
    }

    /**
     * Whether a derived value with a blank source authority may inherit the direct parent relationship
     * authority. Authority-controlled source fields carry their own authority, so a blank one must not be
     * replaced with the direct parent UUID.
     *
     * <p>When the source field cannot be parsed as a metadata field name, authority control cannot be
     * determined. The fallback is {@code false}: inheriting the direct parent UUID is the wrong result this
     * method prevents, while omitting the authority is harmless. The branch is practically unreachable
     * because configured field names are validated at startup.</p>
     *
     * @param sourceField the field read on the related item
     * @param relatedItem the item the value was read from, if any
     * @return true when the primary relationship authority may be inherited
     */
    private boolean canInheritPrimaryAuthority(String sourceField, Item relatedItem) {
        if (StringUtils.isBlank(sourceField)) {
            return true;
        }
        try {
            MetadataFieldName source = new MetadataFieldName(sourceField);
            String sourceKey = metadataAuthorityService.makeFieldKey(
                source.schema, source.element, source.qualifier);
            if (relatedItem == null) {
                return !metadataAuthorityService.isAuthorityControlled(sourceKey);
            }
            return !metadataAuthorityService.isAuthorityAllowed(
                sourceKey, relatedItem.getType(), relatedItem.getOwningCollection());
        } catch (IllegalArgumentException e) {
            LOGGER.warn("Unable to validate source field '{}' as a metadata field name: {}. Assuming it may be "
                            + "authority controlled, so the direct parent authority is not inherited",
                        sourceField, e.getMessage(), e);
            return false;
        }
    }

    /**
     * Collect the relationship additionals currently stored on the item, keyed by relationship and
     * target field.
     *
     * @param context the DSpace context
     * @param item    the item being enhanced
     * @return the current derived values
     * @throws SQLException if the relationship configuration cannot be resolved
     */
    private Map<AdditionalKey, List<MetadataValue>> getCurrentRelationshipAdditionals(Context context, Item item)
        throws SQLException {
        Map<AdditionalKey, List<MetadataValue>> current = new LinkedHashMap<>();
        for (MetadataValue value : new ArrayList<>(item.getMetadata())) {
            Relationship relationship = value.getRelationship();
            if (relationship == null || !isConfigurationBacked(relationship)
                || relationshipConfigurationService.isPrimaryMetadata(context, relationship, value)) {
                continue;
            }

            Item owner = (Item) value.getDSpaceObject();
            String targetField = fieldName(value);
            if (!relationshipConfigurationService.getAdditionalMetadataFields(context, relationship, owner)
                                                 .contains(targetField)) {
                continue;
            }
            current.computeIfAbsent(new AdditionalKey(relationship.getID(), targetField),
                                    key -> new ArrayList<>()).add(value);
        }
        return current;
    }

    /**
     * Reconcile the current relationship additionals with the desired state.
     *
     * @param context  the DSpace context
     * @param item     the item being enhanced
     * @param current  the currently persisted derived values
     * @param desired  the desired derived values
     * @param deepMode when true and at least one value differs from the desired state, all derived values are
     *                 rebuilt; consistent values are left untouched
     * @return true when at least one value was added or removed
     * @throws SQLException       if a value cannot be added or removed
     * @throws AuthorizeException if a value cannot be removed due to missing permissions
     */
    private boolean reconcileRelationshipAdditionals(Context context, Item item,
                                                     Map<AdditionalKey, List<MetadataValue>> current,
                                                     DesiredState desired, boolean deepMode)
        throws SQLException, AuthorizeException {
        boolean changed = false;
        boolean rebuildAll = deepMode && isAnyDifferent(current, desired);
        for (Map.Entry<AdditionalKey, List<MetadataValueDTO>> entry : desired.values().entrySet()) {
            List<MetadataValue> currentValues = current.getOrDefault(entry.getKey(), List.of());
            if (rebuildAll || !equivalentToDesired(currentValues, entry.getValue())) {
                changed = deleteRelationshipAdditionals(context, currentValues) || changed;
                Relationship relationship = desired.relationships().get(entry.getKey().relationshipId());
                changed = addRelationshipAdditionals(context, item, relationship,
                                                     entry.getKey().targetField(), entry.getValue()) || changed;
            }
        }
        for (Map.Entry<AdditionalKey, List<MetadataValue>> entry : current.entrySet()) {
            if (!desired.values().containsKey(entry.getKey())) {
                changed = deleteRelationshipAdditionals(context, entry.getValue()) || changed;
            }
        }
        return changed;
    }

    private boolean isAnyDifferent(Map<AdditionalKey, List<MetadataValue>> current, DesiredState desired) {
        if (!desired.values().keySet().equals(current.keySet())) {
            return true;
        }
        return desired.values().entrySet().stream()
            .anyMatch(e -> !equivalentToDesired(current.get(e.getKey()), e.getValue()));
    }

    /**
     * Check whether the persisted values already match the desired values.
     *
     * @param current the persisted values
     * @param desired the desired values
     * @return true when no write is needed
     */
    private boolean equivalentToDesired(List<MetadataValue> current, List<MetadataValueDTO> desired) {
        if (current.size() != desired.size()) {
            return false;
        }
        List<MetadataValueDTO> remaining = new ArrayList<>(desired);
        for (MetadataValue value : current) {
            if (!removeFirstMatching(remaining, value)) {
                return false;
            }
        }
        return remaining.isEmpty();
    }

    private boolean removeFirstMatching(List<MetadataValueDTO> values, MetadataValue value) {
        for (int i = 0; i < values.size(); i++) {
            if (sameValue(value, values.get(i))) {
                values.remove(i);
                return true;
            }
        }
        return false;
    }

    /**
     * Check whether a persisted value carries the same content as a desired value.
     *
     * @param value    the persisted value
     * @param expected the desired value
     * @return true when value, language, authority and confidence all match
     */
    private boolean sameValue(MetadataValue value, MetadataValueDTO expected) {
        return StringUtils.equals(value.getValue(), expected.getValue())
            && StringUtils.equals(value.getLanguage(), expected.getLanguage())
            && StringUtils.equals(value.getAuthority(), expected.getAuthority())
            && value.getConfidence() == expected.getConfidence();
    }

    /**
     * Persist all derived values for a single relationship and target field.
     *
     * @param context      the DSpace context
     * @param item         the item being enhanced
     * @param relationship the relationship that produced the values
     * @param targetField  the fully qualified target field on the owning item
     * @param values       the values to persist
     * @return true when at least one value was persisted
     * @throws SQLException if a value cannot be persisted
     */
    private boolean addRelationshipAdditionals(Context context, Item item, Relationship relationship,
                                               String targetField, List<MetadataValueDTO> values)
        throws SQLException {
        boolean changed = false;
        for (MetadataValueDTO value : values) {
            changed = addRelationshipAdditional(context, item, relationship, targetField, value) || changed;
        }
        return changed;
    }

    /**
     * Persist a single derived value, stamping it with the relationship that produced it.
     *
     * @param context      the DSpace context
     * @param item         the item being enhanced
     * @param relationship the relationship that produced the value
     * @param targetField  the fully qualified target field on the owning item
     * @param value        the value to persist
     * @return true when the value was persisted
     * @throws SQLException if the value cannot be persisted
     */
    private boolean addRelationshipAdditional(Context context, Item item, Relationship relationship,
                                              String targetField, MetadataValueDTO value) throws SQLException {
        MetadataFieldName target = new MetadataFieldName(targetField);
        // The authority is applied after the insert: derived fields are usually not authority
        // controlled, and the item service rejects an authority for such a field on insert.
        MetadataValue added = itemService.addMetadata(context, item, target.schema, target.element,
                                                      target.qualifier, value.getLanguage(), value.getValue(), null,
                                                      value.getConfidence());
        if (added == null) {
            return false;
        }
        if (relationship != null) {
            added.setRelationship(relationship);
        }
        if (StringUtils.isNotBlank(value.getAuthority())) {
            added.setAuthority(value.getAuthority());
        }
        metadataValueService.update(context, added);
        return true;
    }

    /**
     * Delete derived values through the relationship service, which owns the relationship-backed values.
     *
     * @param context the DSpace context
     * @param values  the values to delete
     * @return true when at least one value was deleted
     * @throws SQLException       if a value cannot be deleted
     * @throws AuthorizeException if a value cannot be removed due to missing permissions
     */
    private boolean deleteRelationshipAdditionals(Context context, List<MetadataValue> values)
        throws SQLException, AuthorizeException {
        if (values.isEmpty()) {
            return false;
        }
        // Group by relationship id; values already detached from a relationship are skipped.
        Map<Integer, Relationship> relationships = new LinkedHashMap<>();
        Map<Integer, List<MetadataValue>> byRelationship = new LinkedHashMap<>();
        for (MetadataValue value : values) {
            Relationship relationship = value.getRelationship();
            if (relationship == null) {
                LOGGER.warn("Skipping metadata value {} without relationship", value.getID());
                continue;
            }
            relationships.putIfAbsent(relationship.getID(), relationship);
            List<MetadataValue> group =
                byRelationship.computeIfAbsent(relationship.getID(), r -> new ArrayList<>());
            if (!group.contains(value)) {
                group.add(value);
            }
        }
        for (Map.Entry<Integer, List<MetadataValue>> entry : byRelationship.entrySet()) {
            authorityBackedRelationshipService.removeAdditionalRelationshipMetadata(context,
                                                                                    relationships.get(entry.getKey()),
                                                                                    entry.getValue());
        }
        return !byRelationship.isEmpty();
    }

    /**
     * Format the fully qualified name of the field a metadata value belongs to.
     *
     * @param value the metadata value
     * @return the field name as {@code schema.element[.qualifier]}
     */
    private String fieldName(MetadataValue value) {
        return new MetadataFieldName(value.getSchema(), value.getElement(), value.getQualifier()).toString();
    }

    /**
     * Whether the relationship is backed by a resolvable configuration.
     *
     * @param relationship the relationship to inspect
     * @return true when the relationship carries a configuration key
     */
    private boolean isConfigurationBacked(Relationship relationship) {
        return StringUtils.isNotBlank(relationship.getRelationshipConfigKey());
    }

    /**
     * Return the entity on the other side of the relationship.
     *
     * @param relationship the relationship
     * @param owner        the owner endpoint
     * @return the related item
     */
    private Item getRelatedItem(Relationship relationship, Item owner) {
        return relationship.getLeftItem().getID().equals(owner.getID())
            ? relationship.getRightItem()
            : relationship.getLeftItem();
    }

    /**
     * Identity of a derived value: the relationship of the hop plus the target metadata field.
     *
     * @param relationshipId the relationship id
     * @param targetField    the fully qualified target metadata field
     */
    private record AdditionalKey(Integer relationshipId, String targetField) {
    }

    /**
     * The desired derived values together with the relationships that produce them.
     *
     * @param values        the desired values per relationship and target field
     * @param relationships the relationships indexed by id
     */
    private record DesiredState(Map<AdditionalKey, List<MetadataValueDTO>> values,
                                Map<Integer, Relationship> relationships) {
    }

}
