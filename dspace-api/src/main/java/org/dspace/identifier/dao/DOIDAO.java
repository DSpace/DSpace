/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.identifier.dao;

import java.sql.SQLException;
import java.util.List;

import org.dspace.content.DSpaceObject;
import org.dspace.core.Context;
import org.dspace.core.GenericDAO;
import org.dspace.identifier.DOI;

/**
 * Database Access Object interface class for the DOI object.
 * The implementation of this class is responsible for all database calls for the DOI object and is autowired by spring
 * This class should only be accessed from a single service and should never be exposed outside of the API
 *
 * @author kevinvandevelde at atmire.com
 */
public interface DOIDAO extends GenericDAO<DOI> {
    public DOI findByDoi(Context context, String doi) throws SQLException;

    public DOI findDOIByDSpaceObject(Context context, DSpaceObject dso, List<Integer> statusToExclude)
        throws SQLException;

    /**
     * Find the DOI string (without scheme) of the DOI assigned to a DSpace Object, using the same
     * criteria as {@link #findDOIByDSpaceObject(Context, DSpaceObject, List)}.
     * <P>
     * Unlike {@link #findDOIByDSpaceObject(Context, DSpaceObject, List)}, this does not load a
     * {@link DOI} entity into the Hibernate session. Such an entity keeps a reference to the DSpace
     * Object, so the object could not be released by {@link Context#uncacheEntity} any more.
     * It reads the database, so changes to DOIs which were not flushed yet are not seen (e.g. in a
     * READ_ONLY context, whose session is not flushed automatically).
     * <P>
     * The default implementation loads the DOI entity; override it to avoid that.
     *
     * @param context         current DSpace context.
     * @param dso             the DSpace Object.
     * @param statusToExclude statuses passed to the status filter.
     * @return the DOI string or null if no DOI was found.
     * @throws SQLException          passed through.
     * @throws IllegalStateException if the DOI found has no DOI string.
     */
    public default String findDOIStringByDSpaceObject(Context context, DSpaceObject dso,
                                                      List<Integer> statusToExclude)
        throws SQLException {
        DOI doi = findDOIByDSpaceObject(context, dso, statusToExclude);
        if (doi == null) {
            return null;
        }
        if (doi.getDoi() == null) {
            throw new IllegalStateException("DOI " + doi.getID() + " has an empty doi column.");
        }
        return doi.getDoi();
    }

    public List<DOI> findSimilarNotInState(Context context, String doi, List<Integer> statuses, boolean dsoNotNull)
        throws SQLException;

    public List<DOI> findByStatus(Context context, List<Integer> statuses) throws SQLException;

    /**
     * Find all DOIs with any of the given statuses, with pagination support.
     *
     * @param context  current DSpace session.
     * @param statuses desired statuses.
     * @param limit    maximum number of results to return (-1 for unlimited).
     * @param offset   number of results to skip (-1 for none).
     * @return matching DOIs ordered by ID.
     * @throws SQLException passed through.
     */
    public List<DOI> findByStatus(Context context, List<Integer> statuses, int limit, int offset)
        throws SQLException;

    public DOI findDOIByDSpaceObject(Context context, DSpaceObject dso) throws SQLException;
}
