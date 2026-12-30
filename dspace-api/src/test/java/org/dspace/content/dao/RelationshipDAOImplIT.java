/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.dao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.logging.log4j.Logger;
import org.dspace.AbstractIntegrationTest;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.EntityType;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.Relationship;
import org.dspace.content.RelationshipType;
import org.dspace.content.WorkspaceItem;
import org.dspace.content.dao.pojo.LatestItemRelationship;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.CollectionService;
import org.dspace.content.service.CommunityService;
import org.dspace.content.service.EntityTypeService;
import org.dspace.content.service.InstallItemService;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.RelationshipService;
import org.dspace.content.service.RelationshipTypeService;
import org.dspace.content.service.WorkspaceItemService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Created by: Andrew Wood
 * Date: 20 Sep 2019
 */
public class RelationshipDAOImplIT extends AbstractIntegrationTest {

    private static final Logger log = org.apache.logging.log4j.LogManager.getLogger(RelationshipDAOImplIT.class);

    private Relationship relationship;

    private Item itemOne;

    private Item itemTwo;

    private Collection collection;

    private Community owningCommunity;

    private RelationshipType relationshipType;

    private List<Relationship> relationshipsList = new ArrayList<>();

    private EntityType entityTypeOne;

    private EntityType entityTypeTwo;

    protected CommunityService communityService = ContentServiceFactory.getInstance().getCommunityService();
    protected CollectionService collectionService = ContentServiceFactory.getInstance().getCollectionService();
    protected ItemService itemService = ContentServiceFactory.getInstance().getItemService();
    protected InstallItemService installItemService = ContentServiceFactory.getInstance().getInstallItemService();
    protected WorkspaceItemService workspaceItemService = ContentServiceFactory.getInstance().getWorkspaceItemService();
    protected RelationshipTypeService relationshipTypeService =
            ContentServiceFactory.getInstance().getRelationshipTypeService();
    protected RelationshipService relationshipService = ContentServiceFactory.getInstance().getRelationshipService();
    protected EntityTypeService entityTypeService = ContentServiceFactory.getInstance().getEntityTypeService();

    /**
     * Initialize DSpace objects used for testing for each test
     */
    @Before
    @Override
    public void init() {
        super.init();
        try {
            // Create objects for testing
            context.turnOffAuthorisationSystem();
            owningCommunity = communityService.create(null, context);
            collection = collectionService.create(context, owningCommunity);
            WorkspaceItem workspaceItem = workspaceItemService.create(context, collection, false);
            WorkspaceItem workspaceItemTwo = workspaceItemService.create(context, collection, false);
            itemOne = installItemService.installItem(context, workspaceItem);
            itemTwo = installItemService.installItem(context, workspaceItemTwo);
            itemService.addMetadata(context, itemOne, "dspace", "entity", "type", null, "Publication");
            itemService.addMetadata(context, itemTwo, "dspace", "entity", "type", null, "Person");
            itemService.update(context, itemOne);
            itemService.update(context, itemTwo);
            entityTypeOne = entityTypeService.create(context, "Person");
            entityTypeTwo = entityTypeService.create(context, "Publication");
            relationshipType = relationshipTypeService.create(context, entityTypeTwo, entityTypeOne,
                    "isAuthorOfPublication", "isPublicationOfAuthor",0,10,0,10);
            relationship = relationshipService.create(context, itemOne, itemTwo, relationshipType, 0, 0);
            relationshipService.update(context, relationship);
            relationshipsList.add(relationship);
            context.restoreAuthSystemState();
        } catch (Exception e) {
            log.error(e);
            fail(e.getMessage());
        }
    }

    /**
     * Delete all initialized DSpace objects after each test
     */
    @After
    @Override
    public void destroy() {
        try {
            context.turnOffAuthorisationSystem();
            relationshipService.delete(context, relationship);
            relationshipTypeService.delete(context, relationshipType);
            entityTypeService.delete(context, entityTypeTwo);
            entityTypeService.delete(context, entityTypeOne);
            itemService.delete(context, itemOne);
            itemService.delete(context, itemTwo);
        } catch (Exception e) {
            log.error(e);
            fail(e.getMessage());
        }
        super.destroy();

    }

    /**
     * Test findItem should return our defined relationshipsList given our test Item itemOne.
     *
     * @throws Exception
     */
    @Test
    public void testFindByItem() throws Exception {
        assertEquals("TestFindByItem 0", relationshipsList, relationshipService.findByItem(context, itemOne,
                -1, -1, false));
    }

    /**
     * Test findByRelationshipType should return our defined relationshipsList given our test RelationshipType
     * relationshipType
     *
     * @throws Exception
     */
    @Test
    public void testFindByRelationshipType() throws Exception {
        assertEquals("TestByRelationshipType 0", relationshipsList, relationshipService.findByRelationshipType(context,
                relationshipType));
    }

    /**
     * Test countTotal should return our defined relationshipsList's size given our test Context
     * context
     *
     * @throws Exception
     */
    @Test
    public void testCountRows() throws Exception {
        assertEquals("TestByRelationshipType 0", relationshipsList.size(), relationshipService.countTotal(context));
    }

    /**
     * Test findByLatestItem should return the same relationships as findByLatestItemAndRelationshipType,
     * for both sides of the relationship and for every latest version status.
     *
     * @throws Exception
     */
    @Test
    public void testFindByLatestItem() throws Exception {
        try {
            for (Relationship.LatestVersionStatus status : Relationship.LatestVersionStatus.values()) {
                context.turnOffAuthorisationSystem();
                relationship.setLatestVersionStatus(status);
                relationshipService.update(context, relationship);
                context.restoreAuthSystemState();

                boolean leftIsLatest = status != Relationship.LatestVersionStatus.RIGHT_ONLY;
                boolean rightIsLatest = status != Relationship.LatestVersionStatus.LEFT_ONLY;
                assertFindByLatestItem(itemOne, itemTwo, true, leftIsLatest);
                assertFindByLatestItem(itemTwo, itemOne, false, rightIsLatest);
            }
        } finally {
            // restore the default status, otherwise the relationship can't be deleted after the test
            context.turnOffAuthorisationSystem();
            relationship.setLatestVersionStatus(Relationship.LatestVersionStatus.BOTH);
            relationshipService.update(context, relationship);
            context.restoreAuthSystemState();
        }
    }

    /**
     * Test that relationships of different types are kept apart, both by findByLatestItem
     * and in the relation.*.latestForDiscovery metadata that is created from its result.
     *
     * @throws Exception
     */
    @Test
    public void testFindByLatestItemWithMultipleRelationshipTypes() throws Exception {
        context.turnOffAuthorisationSystem();
        Item itemThree = installItemService.installItem(
            context, workspaceItemService.create(context, collection, false));
        itemService.addMetadata(context, itemThree, "dspace", "entity", "type", null, "Person");
        itemService.update(context, itemThree);
        RelationshipType otherType = relationshipTypeService.create(context, entityTypeTwo, entityTypeOne,
            "isProjectOfPublication", "isPublicationOfProject", 0, 10, 0, 10);
        Relationship otherRelationship =
            relationshipService.create(context, itemOne, itemThree, otherType, 0, 0);
        try {
            assertEquals(
                Set.of(describe(relationship.getID(), relationshipType, itemTwo, true),
                       describe(otherRelationship.getID(), otherType, itemThree, true)),
                describe(relationshipService.findByLatestItem(context, itemOne, false)));

            assertEquals(List.of(itemTwo.getID().toString()),
                         getLatestForDiscovery(itemOne, "isAuthorOfPublication"));
            assertEquals(List.of(itemThree.getID().toString()),
                         getLatestForDiscovery(itemOne, "isProjectOfPublication"));
            assertEquals(List.of(itemOne.getID().toString()),
                         getLatestForDiscovery(itemThree, "isPublicationOfProject"));
            assertEquals(List.of(), getLatestForDiscovery(itemThree, "isPublicationOfAuthor"));
        } finally {
            relationshipService.delete(context, otherRelationship);
            relationshipTypeService.delete(context, otherType);
            itemService.delete(context, itemThree);
            context.restoreAuthSystemState();
        }
    }

    /**
     * Test that a relationship of an item with itself is returned for both sides
     * (and filtered per side when tilted or non-latest), both by findByLatestItem
     * and in the generated relation.*.latestForDiscovery metadata.
     *
     * @throws Exception
     */
    @Test
    public void testFindByLatestItemWithSelfRelation() throws Exception {
        context.turnOffAuthorisationSystem();
        EntityType fundingType = entityTypeService.create(context, "Funding");
        Item fundingItem = installItemService.installItem(
            context, workspaceItemService.create(context, collection, false));
        itemService.addMetadata(context, fundingItem, "dspace", "entity", "type", null, "Funding");
        itemService.update(context, fundingItem);
        RelationshipType selfType = relationshipTypeService.create(context, fundingType, fundingType,
            "isFundingOfFunding", "isFundingProgrammeOf", 0, 10, 0, 10);
        Relationship selfRelationship =
            relationshipService.create(context, fundingItem, fundingItem, selfType, 0, 0);
        try {
            assertEquals(
                Set.of(describe(selfRelationship.getID(), selfType, fundingItem, true),
                       describe(selfRelationship.getID(), selfType, fundingItem, false)),
                describe(relationshipService.findByLatestItem(context, fundingItem, true)));
            assertEquals(List.of(fundingItem.getID().toString()),
                         getLatestForDiscovery(fundingItem, "isFundingOfFunding"));
            assertEquals(List.of(fundingItem.getID().toString()),
                         getLatestForDiscovery(fundingItem, "isFundingProgrammeOf"));

            // Self-relation with Tilted.RIGHT: only the right-side entry (isLeft=false) must remain
            selfType.setTilted(RelationshipType.Tilted.RIGHT);
            relationshipTypeService.update(context, selfType);
            assertEquals(
                Set.of(describe(selfRelationship.getID(), selfType, fundingItem, false)),
                describe(relationshipService.findByLatestItem(context, fundingItem, true)));
            assertEquals(2, relationshipService.findByLatestItem(context, fundingItem, false).size());
            assertEquals(List.of(), getLatestForDiscovery(fundingItem, "isFundingOfFunding"));
            assertEquals(List.of(fundingItem.getID().toString()),
                         getLatestForDiscovery(fundingItem, "isFundingProgrammeOf"));

            // Self-relation with Tilted.LEFT: only the left-side entry (isLeft=true) must remain
            selfType.setTilted(RelationshipType.Tilted.LEFT);
            relationshipTypeService.update(context, selfType);
            assertEquals(
                Set.of(describe(selfRelationship.getID(), selfType, fundingItem, true)),
                describe(relationshipService.findByLatestItem(context, fundingItem, true)));
            assertEquals(List.of(fundingItem.getID().toString()),
                         getLatestForDiscovery(fundingItem, "isFundingOfFunding"));
            assertEquals(List.of(), getLatestForDiscovery(fundingItem, "isFundingProgrammeOf"));

            // Self-relation with LEFT_ONLY status: only the left-side entry (isLeft=true) must remain
            selfType.setTilted(null);
            relationshipTypeService.update(context, selfType);
            selfRelationship.setLatestVersionStatus(Relationship.LatestVersionStatus.LEFT_ONLY);
            relationshipService.update(context, selfRelationship);
            assertEquals(
                Set.of(describe(selfRelationship.getID(), selfType, fundingItem, true)),
                describe(relationshipService.findByLatestItem(context, fundingItem, true)));
        } finally {
            selfType.setTilted(null);
            relationshipTypeService.update(context, selfType);
            selfRelationship.setLatestVersionStatus(Relationship.LatestVersionStatus.BOTH);
            relationshipService.update(context, selfRelationship);
            relationshipService.delete(context, selfRelationship);
            relationshipTypeService.delete(context, selfType);
            itemService.delete(context, fundingItem);
            entityTypeService.delete(context, fundingType);
            context.restoreAuthSystemState();
        }
    }

    /**
     * Test that tilted relationships are excluded when excludeTilted is true (tilted right for the left item,
     * tilted left for the right item), both in findByLatestItem and in generated relation.*.latestForDiscovery
     * metadata, and that an item with no relationships returns an empty list.
     *
     * @throws Exception
     */
    @Test
    public void testFindByLatestItemExcludesTiltedAndHandlesEmpty() throws Exception {
        context.turnOffAuthorisationSystem();
        Item unrelatedItem = installItemService.installItem(
            context, workspaceItemService.create(context, collection, false));
        itemService.addMetadata(context, unrelatedItem, "dspace", "entity", "type", null, "Publication");
        itemService.update(context, unrelatedItem);
        try {
            // Item without relationships
            assertEquals(List.of(), relationshipService.findByLatestItem(context, unrelatedItem, true));
            assertEquals(List.of(), getLatestForDiscovery(unrelatedItem, "isAuthorOfPublication"));

            // Tilted RIGHT: excluded for left item (itemOne), still included for right item (itemTwo)
            relationshipType.setTilted(RelationshipType.Tilted.RIGHT);
            relationshipTypeService.update(context, relationshipType);
            assertEquals(List.of(), relationshipService.findByLatestItem(context, itemOne, true));
            assertEquals(1, relationshipService.findByLatestItem(context, itemOne, false).size());
            assertEquals(1, relationshipService.findByLatestItem(context, itemTwo, true).size());
            assertEquals(List.of(), getLatestForDiscovery(itemOne, "isAuthorOfPublication"));
            assertEquals(List.of(itemOne.getID().toString()),
                         getLatestForDiscovery(itemTwo, "isPublicationOfAuthor"));

            // Tilted LEFT: still included for left item (itemOne), excluded for right item (itemTwo)
            relationshipType.setTilted(RelationshipType.Tilted.LEFT);
            relationshipTypeService.update(context, relationshipType);
            assertEquals(1, relationshipService.findByLatestItem(context, itemOne, true).size());
            assertEquals(List.of(), relationshipService.findByLatestItem(context, itemTwo, true));
            assertEquals(1, relationshipService.findByLatestItem(context, itemTwo, false).size());
            assertEquals(List.of(itemTwo.getID().toString()),
                         getLatestForDiscovery(itemOne, "isAuthorOfPublication"));
            assertEquals(List.of(), getLatestForDiscovery(itemTwo, "isPublicationOfAuthor"));
        } finally {
            relationshipType.setTilted(null);
            relationshipTypeService.update(context, relationshipType);
            itemService.delete(context, unrelatedItem);
            context.restoreAuthSystemState();
        }
    }

    private Set<List<Object>> describe(List<LatestItemRelationship> relationships) {
        Set<List<Object>> result = relationships.stream()
            .map(r -> List.<Object>of(r.getRelationshipId(), r.getRelationshipTypeId(), r.getItemUuid(), r.isLeft()))
            .collect(Collectors.toSet());
        assertEquals("No duplicates expected", relationships.size(), result.size());
        return result;
    }

    private List<Object> describe(Integer relationshipId, RelationshipType type, Item otherItem, boolean isLeft) {
        return List.of(relationshipId, type.getID(), otherItem.getID(), isLeft);
    }

    private List<String> getLatestForDiscovery(Item item, String element) {
        return ContentServiceFactory.getInstance().getRelationshipMetadataService()
            .getRelationshipMetadata(item, true).stream()
            .filter(value -> element.equals(value.getMetadataField().getElement())
                && "latestForDiscovery".equals(value.getMetadataField().getQualifier()))
            .map(MetadataValue::getValue)
            .collect(Collectors.toList());
    }

    private void assertFindByLatestItem(Item item, Item otherItem, boolean isLeft, boolean expected)
        throws Exception {
        List<LatestItemRelationship> actual = relationshipService.findByLatestItem(context, item, false);
        assertEquals(expected ? 1 : 0, actual.size());
        assertEquals(actual.size(), relationshipService
            .findByLatestItemAndRelationshipType(context, item, relationshipType, isLeft).size());

        if (expected) {
            assertEquals(otherItem.getID(), actual.get(0).getItemUuid());
            assertEquals(relationship.getID().intValue(), actual.get(0).getRelationshipId());
            assertEquals(relationshipType.getID().intValue(), actual.get(0).getRelationshipTypeId());
            assertEquals(isLeft, actual.get(0).isLeft());
        }
    }
}
