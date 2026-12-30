/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.dao.pojo;

import java.util.UUID;

import org.dspace.content.Relationship;
import org.dspace.content.dao.RelationshipDAO;
import org.springframework.lang.NonNull;

/**
 * Used by {@link RelationshipDAO#findByLatestItem} to avoid creating {@link Relationship}s.
 * In addition to the uuid of the other item and the relationship id, it contains the relationship type id
 * and the side on which the item that was searched for occurs.
 */
public class LatestItemRelationship extends ItemUuidAndRelationshipId {

    private final int relationshipTypeId;
    private final boolean left;

    /**
     * Create a new {@link LatestItemRelationship}.
     *
     * @param itemUuid           the uuid of the other item in the relationship.
     * @param relationshipId     the id of the relationship.
     * @param relationshipTypeId the id of the relationship type.
     * @param left               true if the item that was searched for is the left item of the relationship,
     *                           false if it is the right item.
     */
    public LatestItemRelationship(@NonNull UUID itemUuid, int relationshipId, int relationshipTypeId, boolean left) {
        super(itemUuid, relationshipId);
        this.relationshipTypeId = relationshipTypeId;
        this.left = left;
    }

    /**
     * @return the id of the relationship type.
     */
    public int getRelationshipTypeId() {
        return this.relationshipTypeId;
    }

    /**
     * @return true if the item that was searched for is the left item of the relationship,
     *         false if it's the right item.
     */
    public boolean isLeft() {
        return this.left;
    }

}
