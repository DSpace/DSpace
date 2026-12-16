/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout.service;

import java.sql.SQLException;
import java.util.List;

import org.dspace.core.Context;
import org.dspace.layout.DynamicLayoutField;
import org.dspace.service.DSpaceCRUDService;
/**
 * Interface of service to manage Fields component of layout
 * 
 * @author Danilo Di Nuzzo (danilo.dinuzzo at 4science.it)
 *
 */
public interface DynamicLayoutFieldService extends DSpaceCRUDService<DynamicLayoutField> {

    /**
     * This method stores in the database a DynamicLayoutTab {@link DynamicLayoutField} instance.
     * @param context The relevant DSpace Context
     * @param field a DynamicLayoutField instance {@link DynamicLayoutField}
     * @return the stored DynamicLayoutField instance
     * @throws SQLException An exception that provides information on a database errors.
     */
    public DynamicLayoutField create(Context context, DynamicLayoutField field) throws SQLException;

    /**
     * Returns the total number of fields that are available for specific Box
     * @param context The relevant DSpace Context
     * @param boxId id of the box {@link DynamicLayoutBox}
     * @return the total fields number of box
     * @throws SQLException An exception that provides information on a database errors.
     */
    public Long countFieldInBox(Context context, Integer boxId) throws SQLException;

    /**
     * Returns the fields that are available for specific Box
     * @param context The relevant DSpace Context
     * @param boxId id of the box {@link DynamicLayoutBox}
     * @param limit how many results return
     * @param offset the position of the first result to return
     * @return List of DynamicLayoutField {@link DynamicLayoutField}
     * @throws SQLException An exception that provides information on a database errors.
     */
    public List<DynamicLayoutField> findFieldByBoxId(
            Context context, Integer boxId, Integer limit, Integer offset) throws SQLException;

    /**
     * Returns all fields of a specific row in a Box, ordered by priority
     * @param context The relevant DSpace Context
     * @param boxId id of the box {@link DynamicLayoutBox}
     * @param row the row number inside the box
     * @return List of DynamicLayoutField {@link DynamicLayoutField} of the row, ordered by priority
     * @throws SQLException An exception that provides information on a database errors.
     */
    public List<DynamicLayoutField> findFieldByBoxId(
            Context context, Integer boxId, Integer row) throws SQLException;
}
