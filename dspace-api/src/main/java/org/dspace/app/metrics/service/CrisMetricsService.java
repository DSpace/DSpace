/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.metrics.service;
import java.sql.SQLException;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.dspace.app.metrics.CrisMetrics;
import org.dspace.authorize.AuthorizeException;
import org.dspace.content.DSpaceObject;
import org.dspace.core.Context;

/**
 * Service interface class for the CrisMetrics object.
 * This interface defines the contract of the service that is responsible
 * for all the business logic calls for the cris metrics object.
 *
 * @author Mykhaylo Boychuk (mykhaylo.boychuk at 4science.it)
 */
public interface CrisMetricsService {

    /**
     * Find all metrics.
     */
    public List<CrisMetrics> findAll(Context context) throws SQLException;

    /**
     * Find all metrics, paginated.
     */
    public List<CrisMetrics> findAll(Context context, Integer limit, Integer offset) throws SQLException;

    /**
     * Find all metrics of the given object.
     */
    public List<CrisMetrics> findAllByDSO(Context context, DSpaceObject dSpaceObject) throws SQLException;

    /**
     * Find the latest metrics, paginated.
     */
    public List<CrisMetrics> findAllLast(Context context, Integer limit, Integer offset) throws SQLException;

    /**
     * Count the latest metrics.
     */
    public int countAllLast(Context context) throws SQLException;

    /**
     * Count all metrics.
     */
    public int count(Context context) throws SQLException;

    /**
     * Create a new metric for the given object.
     */
    public CrisMetrics create(Context context, DSpaceObject dSpaceObject) throws SQLException, AuthorizeException;

    /**
     * Delete the given metric.
     */
    public void delete(Context context, CrisMetrics crisMetrics) throws SQLException, AuthorizeException;

    /**
     * Delete all metrics of the given object.
     */
    public void deleteByResourceID(Context context, DSpaceObject dSpaceObject) throws SQLException, AuthorizeException;

    /**
     * Find the latest metric of the given type for a resource.
     */
    public CrisMetrics findLastMetricByResourceIdAndMetricsTypes(Context context, String metricType, UUID resourceUuid)
            throws SQLException;

    /**
     * Find the latest metrics of a resource.
     */
    public List<CrisMetrics> findLastMetricsByResourceId(Context context, UUID resourceUuid,
            Integer limit, Integer offset) throws SQLException;

    /**
     * Find the unique latest metric of a resource by resource type and metric type.
     */
    public CrisMetrics uniqueLastMetricByResourceIdAndResourceTypeIdAndMetricsType(Context context, String metricType,
                             UUID resourceUuid, boolean last) throws SQLException;

    /**
     * Update the given metric.
     */
    public void update(Context context, CrisMetrics crisMetrics) throws SQLException, AuthorizeException;

    /**
     * Find a metric by its id.
     */
    public CrisMetrics find(Context context, int id) throws SQLException;

    /**
     * Search a CrisMetric for a certain period like [week or month] from a certain startDate
     *
     * @param context         DSpace context object
     * @param metricType      the CrisMetric type
     * @param resourceId      the uuid of an DSpace resource
     * @param startDate       date from which the period is to be extended
     * @param period          period can be either a week or a month [week or month].
     * @return
     * @throws SQLException   if database error
     */
    public Optional<CrisMetrics> getCrisMetricByPeriod(Context context,
                                                       String metricType, UUID resourceId,
                                                       Date startDate, String period) throws SQLException;

}
