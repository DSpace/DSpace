/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout.service.impl;

import java.sql.SQLException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dspace.authorize.AuthorizeException;
import org.dspace.authorize.service.AuthorizeService;
import org.dspace.content.DSpaceObject;
import org.dspace.content.EntityType;
import org.dspace.content.Item;
import org.dspace.content.MetadataField;
import org.dspace.content.MetadataFieldName;
import org.dspace.content.service.BitstreamService;
import org.dspace.content.service.ItemService;
import org.dspace.core.Constants;
import org.dspace.core.Context;
import org.dspace.core.exception.SQLRuntimeException;
import org.dspace.discovery.configuration.DiscoveryConfigurationUtilsService;
import org.dspace.layout.DynamicLayoutBox;
import org.dspace.layout.DynamicLayoutBoxConfiguration;
import org.dspace.layout.DynamicLayoutBoxTypes;
import org.dspace.layout.DynamicLayoutField;
import org.dspace.layout.DynamicLayoutFieldBitstream;
import org.dspace.layout.dao.DynamicLayoutBoxDAO;
import org.dspace.layout.service.DynamicLayoutBoxAccessService;
import org.dspace.layout.service.DynamicLayoutBoxService;
import org.dspace.metrics.CrisItemMetricsService;
import org.dspace.versioning.service.VersionHistoryService;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Implementation of service to manage Boxes component of layout
 *
 * @author Danilo Di Nuzzo (danilo.dinuzzo at 4science.it)
 */
public class DynamicLayoutBoxServiceImpl implements DynamicLayoutBoxService {

    private static final Logger log = LogManager.getLogger(DynamicLayoutBoxServiceImpl.class);

    @Autowired
    private DynamicLayoutBoxDAO dao;

    @Autowired
    private AuthorizeService authorizeService;

    @Autowired
    private DynamicLayoutBoxAccessService dynamicLayoutBoxAccessService;

    @Autowired
    private DiscoveryConfigurationUtilsService searchConfigurationUtilsService;

    @Autowired
    private CrisItemMetricsService crisMetricService;

    @Autowired
    private ItemService itemService;

    @Autowired
    private BitstreamService bitstreamService;

    @Autowired
    private VersionHistoryService versionHistoryService;

    /**
     * Default constructor.
     */
    public DynamicLayoutBoxServiceImpl() {
    }

    @Override
    public DynamicLayoutBox create(Context context) throws SQLException, AuthorizeException {
        if (!authorizeService.isAdmin(context)) {
            throw new AuthorizeException(
                "You must be an admin to create a Box");
        }
        return dao.create(context, new DynamicLayoutBox());
    }

    @Override
    public DynamicLayoutBox find(Context context, int id) throws SQLException {
        return dao.findByID(context, DynamicLayoutBox.class, id);
    }

    @Override
    public void update(Context context, DynamicLayoutBox boxList) throws SQLException, AuthorizeException {
        update(context, Collections.singletonList(boxList));
    }

    @Override
    public void update(Context context, List<DynamicLayoutBox> boxList) throws SQLException, AuthorizeException {
        if (!authorizeService.isAdmin(context)) {
            throw new AuthorizeException(
                "You must be an admin to update a Box");
        }
        if (CollectionUtils.isNotEmpty(boxList)) {
            for (DynamicLayoutBox box : boxList) {
                dao.save(context, box);
            }
        }
    }

    @Override
    public void delete(Context context, DynamicLayoutBox box) throws SQLException, AuthorizeException {
        if (!authorizeService.isAdmin(context)) {
            throw new AuthorizeException(
                "You must be an admin to delete a Box");
        }
        dao.delete(context, box);
    }

    @Override
    public DynamicLayoutBox create(Context context, DynamicLayoutBox box) throws SQLException, AuthorizeException {
        if (!authorizeService.isAdmin(context)) {
            throw new AuthorizeException(
                "You must be an admin to create a Box");
        }
        return dao.create(context, box);
    }

    @Override
    public DynamicLayoutBox create(Context context, EntityType eType, String boxType, boolean collapsed,
                                boolean minor) throws SQLException, AuthorizeException {
        if (!authorizeService.isAdmin(context)) {
            throw new AuthorizeException(
                "You must be an admin to create a Box");
        }
        DynamicLayoutBox box = new DynamicLayoutBox();
        box.setEntitytype(eType);
        box.setCollapsed(collapsed);
        box.setMinor(minor);
        box.setType(boxType);
        return dao.create(context, box);

    }

    @Override
    public List<DynamicLayoutBox> findByEntityType(Context context, String entityType,
        Integer limit, Integer offset) throws SQLException {
        return dao.findByEntityType(context, entityType, limit, offset);
    }

    @Override
    public boolean hasContent(Context context, DynamicLayoutBox box, Item item) {
        String boxType = box.getType();

        if (StringUtils.isEmpty(boxType)) {
            return hasMetadataBoxContent(context, box, item);
        }

        DynamicLayoutBoxTypes type = EnumUtils.getEnumIgnoreCase(DynamicLayoutBoxTypes.class, boxType);
        if (type == null) {
            return hasMetadataBoxContent(context, box, item);
        }

        switch (type) {
            case RELATION:
                return hasRelationBoxContent(context, box, item);
            case METRICS:
                return hasMetricsBoxContent(context, box, item);
            case COLLECTIONS:
                return isOwningCollectionPresent(item);
            case IIIFVIEWER:
                return isIiifEnabled(item);
            case VERSIONING:
                return hasVersioningBox(context, item);
            case METADATA:
            default:
                return hasMetadataBoxContent(context, box, item);
        }

    }

    private boolean hasVersioningBox(Context context, Item item) {
        try {
            return versionHistoryService.hasVersionHistory(context, item);
        } catch (SQLException e) {
            log.error("Unable to check the version history of item {}", item.getID(), e);
            return false;
        }
    }
    @Override
    public boolean hasAccess(Context context, DynamicLayoutBox box, Item item) {
        return dynamicLayoutBoxAccessService.hasAccess(context, context.getCurrentUser(), box, item);
    }

    @Override
    public DynamicLayoutBoxConfiguration getConfiguration(DynamicLayoutBox box) {
        return new DynamicLayoutBoxConfiguration(box);
    }

    private boolean hasMetadataBoxContent(Context context, DynamicLayoutBox box, Item item) {

        List<DynamicLayoutField> boxFields = box.getLayoutFields();
        if (CollectionUtils.isEmpty(boxFields)) {
            return false;
        }

        for (DynamicLayoutField field : boxFields) {

            if (field.isMetadataField() && isMetadataFieldPresent(item, field.getMetadataField())) {
                return true;
            }

            if (field.isBitstreamField() && isBitstreamPresent(context, item, (DynamicLayoutFieldBitstream) field)) {
                return true;
            }

        }

        return false;
    }

    private boolean isMetadataFieldPresent(DSpaceObject item, MetadataField metadataField) {
        return item.getMetadata().stream()
            .anyMatch(metadataValue -> Objects.equals(metadataField, metadataValue.getMetadataField()));
    }

    private boolean isBitstreamPresent(Context context, Item item, DynamicLayoutFieldBitstream field) {
        Map<String, String> filters = new HashMap<>();
        if (field.getMetadataField() != null && StringUtils.isNotBlank(field.getMetadataValue())) {
            filters.put(field.getMetadataField().toString('.'), field.getMetadataValue());
        }
        try {
            return bitstreamService.findShowableByItem(context, item.getID(), field.getBundle(), filters).size() > 0;
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    private boolean hasRelationBoxContent(Context context, DynamicLayoutBox box, Item item) {
        return searchConfigurationUtilsService.countByRelation(context, item, box.getShortname()) > 0;
    }

    private boolean currentUserIsNotAllowedToReadItem(Context context, Item item) {
        try {
            return !authorizeService.authorizeActionBoolean(context, item, Constants.READ);
        } catch (SQLException e) {
            throw new SQLRuntimeException(e);
        }
    }

    /**
     * Checks whether a metrics box has content to display, i.e. the box has at least one associated
     * metric type and the current user is allowed to read the given item, and the item exposes at
     * least one embeddable or stored metric matching the box's metric types (including embeddable
     * fallbacks).
     *
     * @param context the DSpace context
     * @param box the metrics layout box
     * @param item the item
     * @return {@code true} if the metrics box has content to display, {@code false} otherwise
     */
    protected boolean hasMetricsBoxContent(Context context, DynamicLayoutBox box, Item item) {

        if (box.getMetric2box().isEmpty() || currentUserIsNotAllowedToReadItem(context, item)) {
            return false;
        }

        final Set<String> boxTypes = new HashSet<>();
        box.getMetric2box().forEach(b -> {
            boxTypes.add(b.getType());
            crisMetricService.embeddableFallback(b.getType()).ifPresent(boxTypes::add);
        });
        if (this.crisMetricService.getEmbeddableMetrics(context, item.getID(), null).stream()
            .filter(m -> boxTypes.contains(m.getMetricType())).count() > 0) {
            return true;
        }
        if (this.crisMetricService.getStoredMetrics(context, item.getID()).stream()
            .filter(m -> boxTypes.contains(m.getMetricType())).count() > 0) {
            return true;
        }
        return false;
    }

    private boolean isIiifEnabled(Item item) {
        return BooleanUtils.toBoolean(itemService.getMetadataFirstValue(item,
            new MetadataFieldName("dspace.iiif.enabled"), Item.ANY));
    }

    private boolean isOwningCollectionPresent(Item item) {
        return Objects.nonNull(item.getOwningCollection());
    }

    /**
     * Returns the layout boxes for the given entity type and box type.
     *
     * @param context the DSpace context
     * @param entity the entity type
     * @param type the box type
     * @return the list of matching layout boxes
     */
    public List<DynamicLayoutBox> findByEntityAndType(Context context,String entity, String type) {

        try {
            return dao.findByEntityAndType(context, entity, type);
        } catch (SQLException e) {
            throw new RuntimeException(e.getMessage(), e);
        }
    }
}
