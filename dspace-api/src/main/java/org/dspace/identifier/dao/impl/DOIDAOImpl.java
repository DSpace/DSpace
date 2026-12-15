/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.identifier.dao.impl;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.ParameterExpression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.dspace.content.DSpaceObject;
import org.dspace.core.AbstractHibernateDAO;
import org.dspace.core.Context;
import org.dspace.identifier.DOI;
import org.dspace.identifier.DOI_;
import org.dspace.identifier.dao.DOIDAO;

/**
 * Hibernate implementation of the Database Access Object interface class for the DOI object.
 * This class is responsible for all database calls for the DOI object and is autowired by Spring.
 * This class should never be accessed directly.
 *
 * @author kevinvandevelde at atmire.com
 */
public class DOIDAOImpl extends AbstractHibernateDAO<DOI> implements DOIDAO {
    protected DOIDAOImpl() {
        super();
    }

    @Override
    public DOI findByDoi(Context context, String doi) throws SQLException {
        CriteriaBuilder criteriaBuilder = getCriteriaBuilder(context);
        CriteriaQuery criteriaQuery = getCriteriaQuery(criteriaBuilder, DOI.class);
        Root<DOI> doiRoot = criteriaQuery.from(DOI.class);
        criteriaQuery.select(doiRoot);
        criteriaQuery.where(criteriaBuilder.equal(doiRoot.get(DOI_.doi), doi));
        return uniqueResult(context, criteriaQuery, false, DOI.class);
    }

    @Override
    public DOI findDOIByDSpaceObject(Context context, DSpaceObject dso, List<Integer> statusToExclude)
        throws SQLException {
        CriteriaBuilder criteriaBuilder = getCriteriaBuilder(context);
        CriteriaQuery<DOI> criteriaQuery = getCriteriaQuery(criteriaBuilder, DOI.class);
        Root<DOI> doiRoot = criteriaQuery.from(DOI.class);
        criteriaQuery.select(doiRoot);

        ParameterExpression<DSpaceObject> dsoParameter = criteriaBuilder.parameter(DSpaceObject.class);
        criteriaQuery.where(criteriaBuilder.and(statusPredicate(criteriaBuilder, doiRoot, statusToExclude),
                                                criteriaBuilder.equal(doiRoot.get(DOI_.dSpaceObject), dsoParameter)
                            )
        );

        TypedQuery<DOI> query = getHibernateSession(context).createQuery(criteriaQuery);
        query.setParameter(dsoParameter, dso);
        return singleResult(query);
    }

    @Override
    public String findDOIStringByDSpaceObject(Context context, DSpaceObject dso, List<Integer> statusToExclude)
        throws SQLException {
        CriteriaBuilder criteriaBuilder = getCriteriaBuilder(context);
        CriteriaQuery<String> criteriaQuery = criteriaBuilder.createQuery(String.class);
        Root<DOI> doiRoot = criteriaQuery.from(DOI.class);
        // Select the doi column only, so no DOI entity is loaded into the session.
        criteriaQuery.select(doiRoot.get(DOI_.doi));
        // Bind the DSpace Object as a parameter. A value given directly to the CriteriaBuilder becomes part
        // of the criteria tree, and Hibernate uses that tree as key in its query plan cache (as long as
        // hibernate.criteria.copy_tree is off), which would keep the DSpace Object referenced.
        ParameterExpression<DSpaceObject> dsoParameter = criteriaBuilder.parameter(DSpaceObject.class);
        criteriaQuery.where(criteriaBuilder.and(statusPredicate(criteriaBuilder, doiRoot, statusToExclude),
                                                criteriaBuilder.equal(doiRoot.get(DOI_.dSpaceObject), dsoParameter)
                            )
        );

        TypedQuery<String> query = getHibernateSession(context).createQuery(criteriaQuery);
        query.setParameter(dsoParameter, dso);
        query.setMaxResults(1);
        List<String> result = query.getResultList();
        if (result.isEmpty()) {
            return null;
        }
        if (result.get(0) == null) {
            throw new IllegalStateException("A DOI with an empty doi column was found for DSpace Object "
                + dso.getID() + ".");
        }
        return result.get(0);
    }

    private Predicate statusPredicate(CriteriaBuilder criteriaBuilder, Root<DOI> doiRoot,
                                      List<Integer> statusToExclude) {
        List<Predicate> listToIncludeInOrPredicate = new ArrayList<>(statusToExclude.size() + 1);

        for (Integer status : statusToExclude) {
            listToIncludeInOrPredicate.add(criteriaBuilder.notEqual(doiRoot.get(DOI_.status), status));
        }
        listToIncludeInOrPredicate.add(criteriaBuilder.isNull(doiRoot.get(DOI_.status)));

        return criteriaBuilder.or(listToIncludeInOrPredicate.toArray(new Predicate[] {}));
    }

    @Override
    public List<DOI> findByStatus(Context context, List<Integer> statuses) throws SQLException {
        return findByStatus(context, statuses, -1, -1);
    }

    @Override
    public List<DOI> findByStatus(Context context, List<Integer> statuses, int limit, int offset)
        throws SQLException {
        CriteriaBuilder criteriaBuilder = getCriteriaBuilder(context);
        CriteriaQuery criteriaQuery = getCriteriaQuery(criteriaBuilder, DOI.class);
        Root<DOI> doiRoot = criteriaQuery.from(DOI.class);
        criteriaQuery.select(doiRoot);
        List<Predicate> orPredicates = new ArrayList<>(statuses.size());
        for (Integer status : statuses) {
            orPredicates.add(criteriaBuilder.equal(doiRoot.get(DOI_.status), status));
        }
        criteriaQuery.where(criteriaBuilder.or(orPredicates.toArray(new Predicate[] {})));
        criteriaQuery.orderBy(criteriaBuilder.asc(doiRoot.get(DOI_.id)));
        return list(context, criteriaQuery, false, DOI.class, limit, offset);
    }

    @Override
    public List<DOI> findSimilarNotInState(Context context, String doi, List<Integer> excludedStatuses,
                                           boolean dsoNotNull)
        throws SQLException {
        CriteriaBuilder criteriaBuilder = getCriteriaBuilder(context);
        CriteriaQuery criteriaQuery = getCriteriaQuery(criteriaBuilder, DOI.class);
        Root<DOI> doiRoot = criteriaQuery.from(DOI.class);
        criteriaQuery.select(doiRoot);

        List<Predicate> listToIncludeInOrPredicate = new ArrayList<>(excludedStatuses.size());

        for (Integer status : excludedStatuses) {
            listToIncludeInOrPredicate.add(criteriaBuilder.notEqual(doiRoot.get(DOI_.status), status));
        }

        List<Predicate> listToIncludeInAndPredicate = new ArrayList<>();

        listToIncludeInAndPredicate.add(criteriaBuilder.like(doiRoot.get(DOI_.doi), doi));
        listToIncludeInAndPredicate.add(criteriaBuilder.or(listToIncludeInOrPredicate.toArray(new Predicate[] {})));
        if (dsoNotNull) {
            listToIncludeInAndPredicate.add(criteriaBuilder.isNotNull(doiRoot.get(DOI_.dSpaceObject)));
        }
        criteriaQuery.where(listToIncludeInAndPredicate.toArray(new Predicate[] {}));
        return list(context, criteriaQuery, false, DOI.class, -1, -1);
    }

    @Override
    public DOI findDOIByDSpaceObject(Context context, DSpaceObject dso) throws SQLException {
        CriteriaBuilder criteriaBuilder = getCriteriaBuilder(context);
        CriteriaQuery<DOI> criteriaQuery = getCriteriaQuery(criteriaBuilder, DOI.class);
        Root<DOI> doiRoot = criteriaQuery.from(DOI.class);
        criteriaQuery.select(doiRoot);
        ParameterExpression<DSpaceObject> dsoParameter = criteriaBuilder.parameter(DSpaceObject.class);
        criteriaQuery.where(criteriaBuilder.equal(doiRoot.get(DOI_.dSpaceObject), dsoParameter));
        TypedQuery<DOI> query = getHibernateSession(context).createQuery(criteriaQuery);
        query.setParameter(dsoParameter, dso);
        return singleResult(query);
    }
}
