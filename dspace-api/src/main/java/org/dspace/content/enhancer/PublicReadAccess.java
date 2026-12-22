/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.enhancer;

import java.sql.SQLException;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dspace.authorize.factory.AuthorizeServiceFactory;
import org.dspace.content.Item;
import org.dspace.core.Constants;
import org.dspace.core.Context;
import org.dspace.eperson.Group;
import org.dspace.eperson.factory.EPersonServiceFactory;

/**
 * Tells whether an item is publicly visible: archived, not withdrawn, discoverable and readable by
 * anonymous users. The answer depends only on the item state and READ policies, never on the current
 * user or on the authorization state of the context, which is used only as a database session.
 */
public final class PublicReadAccess {

    private static final Logger log = LogManager.getLogger(PublicReadAccess.class);

    private PublicReadAccess() {
    }

    /**
     * Check whether the item is archived, not withdrawn, discoverable and has an active READ policy
     * for the Anonymous group.
     * Any failure is treated as not public.
     *
     * @param context the DSpace context, used only as a database session
     * @param item    the item to check
     * @return true when the item is publicly visible and readable by anonymous users
     */
    public static boolean isPubliclyReadable(Context context, Item item) {
        if (!item.isArchived() || item.isWithdrawn() || !item.isDiscoverable()) {
            return false;
        }
        try {
            Group anonymous = EPersonServiceFactory.getInstance().getGroupService()
                .findByName(context, Group.ANONYMOUS);
            return anonymous != null && AuthorizeServiceFactory.getInstance().getAuthorizeService()
                .getAuthorizedGroups(context, item, Constants.READ).contains(anonymous);
        } catch (SQLException e) {
            log.error("Unable to evaluate public read access for item {}", item.getID(), e);
            return false;
        }
    }
}
