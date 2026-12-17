/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.repository;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.annotation.Nullable;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.BadRequestException;
import org.dspace.app.metrics.CrisMetrics;
import org.dspace.app.rest.model.CrisMetricsRest;
import org.dspace.app.rest.model.ItemRest;
import org.dspace.app.rest.projection.Projection;
import org.dspace.content.Item;
import org.dspace.content.service.ItemService;
import org.dspace.core.Context;
import org.dspace.metrics.CrisItemMetricsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.rest.webmvc.ResourceNotFoundException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

/**
 * Link repository for "CrisMetrics" of an individual item.
 * 
 * @author Mykhaylo Boychuk (mykhaylo.boychuk at 4science.it)
 */
@Component(ItemRest.CATEGORY + "." + ItemRest.PLURAL_NAME + "." + ItemRest.METRICS)
public class ItemMetricsLinkRepository extends AbstractDSpaceRestRepository
                                       implements LinkRestRepository {

    @Autowired
    private CrisItemMetricsService crisItemMetricsService;

    @Autowired
    private ItemService itemService;

    /**
     * Returns the paged CRIS metrics associated with the item identified by the given UUID.
     *
     * @param request          the current servlet request, may be null
     * @param itemUuid         the UUID of the item whose metrics are requested
     * @param optionalPageable the optional pagination information
     * @param projection       the projection to apply to the returned resources
     * @return a page of CRIS metrics for the item
     * @throws BadRequestException       if the item UUID is null
     * @throws ResourceNotFoundException if no item exists for the given UUID
     */
    @PreAuthorize("hasPermission(#itemUuid, 'ITEM', 'READ')")
    public Page<CrisMetricsRest> getMetrics(@Nullable HttpServletRequest request, UUID itemUuid,
            @Nullable Pageable optionalPageable, Projection projection) {
        Context context = obtainContext();
        if (Objects.isNull(itemUuid)) {
            throw new BadRequestException();
        }
        Item item;
        try {
            item = itemService.find(context, itemUuid);
            if (item == null) {
                throw new ResourceNotFoundException("No such item: " + itemUuid);
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
        List<CrisMetrics> metrics = crisItemMetricsService.getMetrics(context, itemUuid);
        return converter.toRestPage(metrics, optionalPageable, projection);
    }

}
