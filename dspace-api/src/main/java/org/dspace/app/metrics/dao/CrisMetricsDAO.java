/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.metrics.dao;
import java.sql.SQLException;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.dspace.app.metrics.CrisMetrics;
import org.dspace.content.DSpaceObject;
import org.dspace.core.Context;
import org.dspace.core.GenericDAO;

/**
 * Database Access Object interface class for the CrisMetrics object.
 * The implementation of this class is responsible for all database calls for the CrisMetrics object
 * and is autowired by spring
 * This class should only be accessed from a single service and should never be exposed outside of the API
 *
 * @author Mykhaylo Boychuk (mykhaylo.boychuk at 4science.it)
 */
public interface CrisMetricsDAO extends GenericDAO<CrisMetrics> {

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
     * Count all metric rows.
     */
    public int countRows(Context context) throws SQLException;

    /**
     * Delete the given metric.
     */
    public void delete(Context context, CrisMetrics crisMetrics) throws SQLException;
    /**
     * Delete all metrics of the given object.
     */
    public void deleteByDSO(Context context, DSpaceObject dSpaceObject) throws SQLException;

    /**
     * Find the latest metric of the given type for a resource.
     */
    public CrisMetrics findLastMetricByResourceIdAndMetricsTypes(Context context, String metricType, UUID resourceId)
           throws SQLException;

    /**
     * Find the latest metrics of a resource.
     */
    public List<CrisMetrics> findLastMetricsByResourceId(Context context, UUID resourceId,
            Integer limit, Integer offset) throws SQLException;

    /**
     * Find the unique latest metric of a resource by resource type and metric type.
     */
    public CrisMetrics uniqueLastMetricByResourceIdAndResourceTypeIdAndMetricsType(Context context, String metricType,
            UUID resource, boolean last) throws SQLException;

    /**
     * Find metrics of a resource and type created in the given date range.
     */
    public List<CrisMetrics> findMetricByResourceIdMetricTypeAndBetweenSomeDate(Context context, String metricType,
           UUID resourceId, Date before, Date after) throws SQLException;

}