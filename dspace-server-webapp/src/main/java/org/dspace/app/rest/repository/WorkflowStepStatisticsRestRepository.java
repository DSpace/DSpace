/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.repository;

import static java.lang.Math.toIntExact;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

import java.sql.SQLException;
import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.dspace.app.rest.Parameter;
import org.dspace.app.rest.SearchRestMethod;
import org.dspace.app.rest.exception.RepositoryMethodNotImplementedException;
import org.dspace.app.rest.model.StatisticsSupportRest;
import org.dspace.app.rest.model.WorkflowStepStatisticsRest;
import org.dspace.content.Collection;
import org.dspace.content.service.CollectionService;
import org.dspace.core.Context;
import org.dspace.core.exception.SQLRuntimeException;
import org.dspace.statistics.WorkflowStepStatistics;
import org.dspace.statistics.service.WorkflowStatisticsService;
import org.dspace.util.UUIDUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.rest.webmvc.ResourceNotFoundException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

/**
 * Rest repository to retrieve WorkflowStep statistics.
 *
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 *
 */
@Component(StatisticsSupportRest.CATEGORY + "." + WorkflowStepStatisticsRest.NAME_PLURAL)
public class WorkflowStepStatisticsRestRepository extends DSpaceRestRepository<WorkflowStepStatisticsRest, String> {

    public static final DateFormat DATE_FORMATTER = new SimpleDateFormat("yyyy-MM-dd");

    @Autowired
    private WorkflowStatisticsService workflowStatisticsService;

    @Autowired
    private CollectionService collectionService;

    @Override
    @PreAuthorize("hasAuthority('ADMIN')")
    public WorkflowStepStatisticsRest findOne(Context context, String id) {
        return workflowStatisticsService.findStepStatistics(context, id)
            .map(this::convertToRest)
            .orElse(null);
    }

    /**
     * Returns a page of workflow step statistics for workflow actions performed within the given date range,
     * optionally restricted to a single collection. Restricted to administrators.
     *
     * @param pageable     the pagination information
     * @param startDate    the start date of the range (format yyyy-MM-dd), may be null
     * @param endDate      the end date of the range (format yyyy-MM-dd), may be null
     * @param collectionId the id of the collection to filter by, may be null or blank for all collections
     * @return a page of workflow step statistics
     * @throws IllegalArgumentException if the provided collection id is not a valid UUID
     * @throws ResourceNotFoundException if a collection id is provided but no matching collection is found
     */
    @SearchRestMethod(name = "byDateRange")
    @PreAuthorize("hasAuthority('ADMIN')")
    public Page<WorkflowStepStatisticsRest> findByDateRange(Pageable pageable,
        @Parameter(value = "startDate") String startDate,
        @Parameter(value = "endDate") String endDate,
        @Parameter(value = "collection") String collectionId) {

        Context context = obtainContext();

        Collection collection = findCollection(collectionId);
        if (isNotBlank(collectionId) && collection == null) {
            throw new ResourceNotFoundException("No collection found by id equals to " + collectionId);
        }

        List<WorkflowStepStatistics> statistics = workflowStatisticsService.findByDateRange(context,
            parseDate(startDate), parseDate(endDate), collection, toIntExact(pageable.getPageSize()));

        return converter.toRestPage(statistics, pageable, statistics.size(), utils.obtainProjection());
    }

    /**
     * Returns a page of workflow step statistics for the workflow items currently in progress, grouped by step.
     * Restricted to administrators.
     *
     * @param pageable the pagination information
     * @return a page of workflow step statistics for the current workflows
     */
    @SearchRestMethod(name = "current")
    @PreAuthorize("hasAuthority('ADMIN')")
    public Page<WorkflowStepStatisticsRest> findCurrentWorkflows(Pageable pageable) {

        Context context = obtainContext();

        List<WorkflowStepStatistics> statistics = workflowStatisticsService.
            findCurrentWorkflows(context, toIntExact(pageable.getPageSize()));

        return converter.toRestPage(statistics, pageable, statistics.size(), utils.obtainProjection());
    }

    @Override
    @PreAuthorize("hasAuthority('ADMIN')")
    public Page<WorkflowStepStatisticsRest> findAll(Context context, Pageable pageable) {
        throw new RepositoryMethodNotImplementedException("No implementation found; Method not allowed!", "findAll");
    }

    private Collection findCollection(String collectionId) {
        UUID collectionUuid = UUIDUtils.fromString(collectionId);
        if (isNotBlank(collectionId) && collectionUuid == null) {
            throw new IllegalArgumentException("No collection found by id equals to " + collectionId);
        }
        try {
            return collectionService.find(obtainContext(), collectionUuid);
        } catch (SQLException e) {
            throw new SQLRuntimeException(e);
        }
    }

    private Date parseDate(String date) {
        try {
            return isNotBlank(date) ? DATE_FORMATTER.parse(date) : null;
        } catch (ParseException e) {
            throw new IllegalArgumentException("The provided date has not a valid format. Expected: yyyy-MM-dd", e);
        }
    }

    private WorkflowStepStatisticsRest convertToRest(WorkflowStepStatistics workflowStepStatistics) {
        return converter.toRest(workflowStepStatistics, utils.obtainProjection());
    }

    @Override
    public Class<WorkflowStepStatisticsRest> getDomainClass() {
        return WorkflowStepStatisticsRest.class;
    }

}
