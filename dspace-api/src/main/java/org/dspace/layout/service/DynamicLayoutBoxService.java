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

import org.dspace.authorize.AuthorizeException;
import org.dspace.content.EntityType;
import org.dspace.content.Item;
import org.dspace.core.Context;
import org.dspace.layout.DynamicLayoutBox;
import org.dspace.layout.DynamicLayoutBoxConfiguration;
import org.dspace.service.DSpaceCRUDService;

/**
 * Interface of service to manage Boxes component of layout
 * 
 * @author Danilo Di Nuzzo (danilo.dinuzzo at 4science.it)
 *
 */
public interface DynamicLayoutBoxService extends DSpaceCRUDService<DynamicLayoutBox> {

    /**
     * This method stores in the database a {@link DynamicLayoutBox} instance
     * @param context The relevant DSpace Context
     * @param box DynamicLayoutBox instance to store in the database {@link DynamicLayoutBox}
     * @return the stored DynamicLayoutBox instance
     * @throws SQLException An exception that provides information on a database errors.
     * @throws AuthorizeException if the current user is not allowed to create a box
     */
    public DynamicLayoutBox create(Context context, DynamicLayoutBox box) throws SQLException, AuthorizeException;

    /**
     * Create and store in the database a new {@link DynamicLayoutBox} instance
     * with required field
     * @param context The relevant DSpace Context
     * @param eType EntityType of new Box {@link EntityType}
     * @param boxType the type of Box
     * @param collapsed this attribute define if the box is collapsed or not
     * @param minor this attribute is used to flag box that should be ignored in the determination
     *              of the tab visualization
     * @return the stored DynamicLayoutBox instance
     * @throws SQLException An exception that provides information on a database errors.
     * @throws AuthorizeException if the current user is not allowed to create a box
     */
    public DynamicLayoutBox create(Context context, EntityType eType, String boxType, boolean collapsed, boolean minor)
        throws SQLException, AuthorizeException;

    /**
     * Returns the boxes that are available for the specified entity type
     * @param context The relevant DSpace Context
     * @param entityType entity type label {@link EntityType}
     * @param limit how many results return
     * @param offset the position of the first result to return
     * @return List of DynamicLayoutBox {@link DynamicLayoutBox}
     * @throws SQLException An exception that provides information on a database errors.
     */
    public List<DynamicLayoutBox> findByEntityType(Context context, String entityType, Integer limit, Integer offset)
        throws SQLException;

    /**
     * Check if the box has content to show
     *
     * @param context The relevant DSpace Context
     * @param box     DynamicLayoutBox instance
     * @param item    the box's item
     * @return true if the box has content to show, false otherwise
     */
    public boolean hasContent(Context context, DynamicLayoutBox box, Item item);

    /**
     * Establishes wether or not, current user is enabled to have access to layout data
     * contained in a layout box for a given Item.
     *
     * @param context current Context
     * @param box     layout box
     * @param item    item to whom metadata contained in the box belong to
     * @return true if access has to be granded, false otherwise
     */
    public boolean hasAccess(Context context, DynamicLayoutBox box, Item item);

    /**
     * Retrieve the configuration details of a specific box. By default the
     * configuration object is just a wrapper of box object as all the details are
     * currently stored inside the box object itself
     *
     * @param box     the DynamicLayoutBox
     * @return the configuration details
     */
    public DynamicLayoutBoxConfiguration getConfiguration(DynamicLayoutBox box);

    /**
     * Returns the boxes defined for the given entity type and box type.
     *
     * @param context the DSpace context
     * @param entity  the entity type label
     * @param type    the box type
     * @return the list of matching DynamicLayoutBox, empty if none is found
     */
    public List<DynamicLayoutBox> findByEntityAndType(Context context, String entity, String type);
}
