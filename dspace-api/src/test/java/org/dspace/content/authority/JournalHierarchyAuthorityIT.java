/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.authority;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.arrayContainingInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;

import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.Relationship;
import org.dspace.content.authority.factory.ContentAuthorityServiceFactory;
import org.dspace.content.authority.service.AuthorityBackedRelationshipService;
import org.dspace.content.authority.service.ChoiceAuthorityService;
import org.dspace.content.authority.service.MetadataAuthorityService;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.RelationshipService;
import org.dspace.core.Constants;
import org.dspace.core.factory.CoreServiceFactory;
import org.dspace.utils.DSpace;
import org.junit.Before;
import org.junit.Test;

/**
 * Verifies the default authority configuration and authority-backed relationship promotion for the
 * Journal -> JournalVolume -> JournalIssue hierarchy.
 */
public class JournalHierarchyAuthorityIT extends AbstractIntegrationTestWithDatabase {

    private static final String JOURNAL_FIELD = "dc.relation.journal";
    private static final String VOLUME_FIELD = "dc.relation.journalvolume";
    private static final String ISSUE_FIELD = "dc.relation.journalissue";
    private static final String ADDITIONAL_JOURNAL_TITLE_FIELD = "additional.journal.title";
    private static final String ADDITIONAL_VOLUME_TITLE_FIELD = "additional.volume.title";

    private AuthorityBackedRelationshipService authorityBackedRelationshipService;
    private ItemService itemService;
    private RelationshipService relationshipService;
    private MetadataAuthorityService metadataAuthorityService;
    private ChoiceAuthorityService choiceAuthorityService;
    private Collection collection;

    /**
     * Initializes the services and creates the community and collection used by the hierarchy tests.
     */
    @Before
    public void setUp() throws Exception {
        super.setUp();

        DSpace dspace = new DSpace();
        authorityBackedRelationshipService = dspace.getServiceManager().getServiceByName(
            AuthorityBackedRelationshipServiceImpl.class.getCanonicalName(),
            AuthorityBackedRelationshipService.class);
        itemService = ContentServiceFactory.getInstance().getItemService();
        relationshipService = ContentServiceFactory.getInstance().getRelationshipService();
        metadataAuthorityService = ContentAuthorityServiceFactory.getInstance().getMetadataAuthorityService();
        choiceAuthorityService = ContentAuthorityServiceFactory.getInstance().getChoiceAuthorityService();
        CoreServiceFactory.getInstance().getPluginService().clearNamedPluginClasses();
        metadataAuthorityService.clearCache();
        choiceAuthorityService.getChoiceAuthoritiesNames();
        choiceAuthorityService.clearCache();

        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("community").build();
        collection = CollectionBuilder.createCollection(context, community).withName("collection").build();
        context.restoreAuthSystemState();
    }

    /**
     * Verifies that the default authority configuration marks the journal hierarchy fields as authority
     * controlled with the expected choice authorities and linked entity types.
     */
    @Test
    public void testDefaultAuthorityConfigurationForJournalHierarchy() {
        for (String field : new String[] {
            JOURNAL_FIELD, VOLUME_FIELD, ISSUE_FIELD,
            ADDITIONAL_JOURNAL_TITLE_FIELD, ADDITIONAL_VOLUME_TITLE_FIELD
        }) {
            String fieldKey = field.replace('.', '_');
            assertThat(field + " should be authority controlled",
                metadataAuthorityService.isAuthorityControlled(fieldKey), equalTo(true));
        }

        assertThat(choiceAuthorityService.getChoiceAuthorityName("dc", "relation", "journal",
            Constants.ITEM, collection), equalTo("JournalAuthority"));
        assertThat(choiceAuthorityService.getPresentation("dc_relation_journal"), equalTo("suggest"));
        assertThat(choiceAuthorityService.getLinkedEntityTypes("dc_relation_journal"),
            arrayContainingInAnyOrder("Journal"));

        assertThat(choiceAuthorityService.getChoiceAuthorityName("dc", "relation", "journalvolume",
            Constants.ITEM, collection), equalTo("JournalVolumeAuthority"));
        assertThat(choiceAuthorityService.getPresentation("dc_relation_journalvolume"), equalTo("suggest"));
        assertThat(choiceAuthorityService.getLinkedEntityTypes("dc_relation_journalvolume"),
            arrayContainingInAnyOrder("JournalVolume"));

        assertThat(choiceAuthorityService.getChoiceAuthorityName("dc", "relation", "journalissue",
            Constants.ITEM, collection), equalTo("JournalIssueAuthority"));
        assertThat(choiceAuthorityService.getPresentation("dc_relation_journalissue"), equalTo("suggest"));
        assertThat(choiceAuthorityService.getLinkedEntityTypes("dc_relation_journalissue"),
            arrayContainingInAnyOrder("JournalIssue"));
    }

    /**
     * Verifies that selecting a journal authority on a volume promotes the config-backed relationship and
     * persists it.
     */
    @Test
    public void testSelectingJournalOnVolumePromotesConfigBackedRelationship() throws Exception {
        context.turnOffAuthorisationSystem();
        Item journal = ItemBuilder.createItem(context, collection)
            .withTitle("Journal of Tests")
            .withEntityType("Journal")
            .build();
        Item volume = ItemBuilder.createItem(context, collection)
            .withTitle("Volume 1")
            .withEntityType("JournalVolume")
            .build();

        MetadataValue value = itemService.addMetadata(context, volume, "dc", "relation", "journal", null,
            "Journal of Tests", journal.getID().toString(), Choices.CF_ACCEPTED);
        Relationship relationship = authorityBackedRelationshipService
            .promoteResolvedAuthority(context, volume, value, journal);

        assertThat(relationship, notNullValue());
        assertThat(relationship.getRelationshipConfigKey(), equalTo("authority:dc.relation.journal"));
        assertThat(relationship.getLeftItem(), equalTo(volume));
        assertThat(relationship.getRightItem(), equalTo(journal));
        assertThat(value.getRelationship().getID(), equalTo(relationship.getID()));
        assertThat(relationshipService.findByItem(context, volume), hasItem(relationship));
        context.restoreAuthSystemState();

        context.commit();
        assertThat(context.reloadEntity(relationship), notNullValue());
        assertThat(context.reloadEntity(value).getRelationship().getID(), equalTo(relationship.getID()));
    }

    /**
     * Verifies that selecting a volume authority on an issue promotes the config-backed relationship and
     * persists it.
     */
    @Test
    public void testSelectingVolumeOnIssuePromotesConfigBackedRelationship() throws Exception {
        context.turnOffAuthorisationSystem();
        Item journal = ItemBuilder.createItem(context, collection)
            .withTitle("Journal of Tests")
            .withEntityType("Journal")
            .build();
        Item volume = ItemBuilder.createItem(context, collection)
            .withTitle("Volume 1")
            .withEntityType("JournalVolume")
            .withMetadata("dc", "relation", "journal", null,
                "Journal of Tests", journal.getID().toString(), Choices.CF_ACCEPTED)
            .build();
        Item issue = ItemBuilder.createItem(context, collection)
            .withTitle("Issue 1")
            .withEntityType("JournalIssue")
            .build();

        MetadataValue value = itemService.addMetadata(context, issue, "dc", "relation", "journalvolume", null,
            "Volume 1", volume.getID().toString(), Choices.CF_ACCEPTED);
        Relationship relationship = authorityBackedRelationshipService
            .promoteResolvedAuthority(context, issue, value, volume);

        assertThat(relationship, notNullValue());
        assertThat(relationship.getRelationshipConfigKey(), equalTo("authority:dc.relation.journalvolume"));
        assertThat(relationship.getLeftItem(), equalTo(issue));
        assertThat(relationship.getRightItem(), equalTo(volume));
        assertThat(value.getRelationship().getID(), equalTo(relationship.getID()));
        assertThat(relationshipService.findByItem(context, issue), hasItem(relationship));
        context.restoreAuthSystemState();

        context.commit();
        assertThat(context.reloadEntity(relationship), notNullValue());
        assertThat(context.reloadEntity(value).getRelationship().getID(), equalTo(relationship.getID()));
    }

    /**
     * Verifies that selecting an issue authority on a publication promotes the config-backed relationship and
     * persists it.
     */
    @Test
    public void testSelectingIssueOnPublicationPromotesConfigBackedRelationship() throws Exception {
        context.turnOffAuthorisationSystem();
        Item issue = ItemBuilder.createItem(context, collection)
            .withTitle("Issue 1")
            .withEntityType("JournalIssue")
            .build();
        Item publication = ItemBuilder.createItem(context, collection)
            .withTitle("Publication 1")
            .withEntityType("Publication")
            .build();

        MetadataValue value = itemService.addMetadata(context, publication, "dc", "relation", "journalissue", null,
            "Issue 1", issue.getID().toString(), Choices.CF_ACCEPTED);
        Relationship relationship = authorityBackedRelationshipService
            .promoteResolvedAuthority(context, publication, value, issue);

        assertThat(relationship, notNullValue());
        assertThat(relationship.getRelationshipConfigKey(), equalTo("authority:dc.relation.journalissue"));
        assertThat(relationship.getLeftItem(), equalTo(publication));
        assertThat(relationship.getRightItem(), equalTo(issue));
        assertThat(value.getRelationship().getID(), equalTo(relationship.getID()));
        assertThat(relationshipService.findByItem(context, publication), hasItem(relationship));
        context.restoreAuthSystemState();

        context.commit();
        assertThat(context.reloadEntity(relationship), notNullValue());
        assertThat(context.reloadEntity(value).getRelationship().getID(), equalTo(relationship.getID()));
    }
}
