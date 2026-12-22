/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.enhancer.impl;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.administer.MetadataImporter;
import org.dspace.authorize.factory.AuthorizeServiceFactory;
import org.dspace.authorize.service.ResourcePolicyService;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.GroupBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.builder.ResourcePolicyBuilder;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.Relationship;
import org.dspace.content.authority.AuthorityBackedRelationshipServiceImpl;
import org.dspace.content.authority.Choices;
import org.dspace.content.authority.factory.ContentAuthorityServiceFactory;
import org.dspace.content.authority.service.AuthorityBackedRelationshipService;
import org.dspace.content.authority.service.MetadataAuthorityService;
import org.dspace.content.enhancer.service.ItemEnhancerService;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.MetadataValueService;
import org.dspace.core.Constants;
import org.dspace.eperson.Group;
import org.dspace.services.ConfigurationService;
import org.dspace.utils.DSpace;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * End-to-end tests for the relationship additional metadata produced by the related entity enhancer.
 *
 * <p>The enhancer resolves the configured generator through the relationship configuration, reads the
 * related entity through {@code ItemMetadataSource}, persists the extracted values on the owning item and
 * stamps them with the relationship id. The tests cover the derived values for both the ORCID and the
 * affiliation target fields, the inherited authority, that no additional value is written when the
 * source field has no value, and idempotency on re-enhancement.</p>
 *
 * <p>It also covers the Journal -> Volume -> Issue -> Publication hierarchy: the additionals copy, one hop at a
 * time, the ancestors two or more hops up and their authority points at the real ancestor (relationship
 * configuration in {@code relationship-configuration-for-test.xml}), and what happens to the stored and derived
 * titles when an ancestor is renamed (production configuration).</p>
 *
 * <p>Finally it characterizes the derived values that stay stale or are never repaired (non-deep mode, diamond
 * hierarchies, deep/force mode, reordered additionals); see the {@code DESIRED:} comments.</p>
 *
 * @author Adamo Fapohunda (adamo.fapohunda at 4science.com)
 */
public class RelatedEntityItemEnhancerIT extends AbstractIntegrationTestWithDatabase {

    private static final String ADDITIONAL_ORCID_FIELD = "additional.identifier.orcid";
    private static final String ADDITIONAL_AFFILIATION_FIELD = "additional.affiliation.name";
    private static final String ORCID = "0000-0002-1825-0097";
    private static final String AFFILIATION = "University of Milan";
    private static final String ORCID_AUTHORITY_CONTROL_KEY = "authority.controlled.person.identifier.orcid";
    private static final int ADMIN_AND_OWNER_SECURITY_LEVEL = 2;

    private static final String PRIMARY_JOURNAL = "ds-rel-test.ispartof.journal";
    private static final String PRIMARY_VOLUME = "ds-rel-test.ispartof.volume";
    private static final String PRIMARY_ISSUE = "ds-rel-test.ispartof.issue";
    private static final String ADDITIONAL_JOURNAL_TITLE = "ds-rel-test.additional.journaltitle";
    private static final String ADDITIONAL_VOLUME_TITLE = "ds-rel-test.additional.volumetitle";

    private static final String JOURNAL_TITLE = "Journal of Tests";
    private static final String VOLUME_TITLE = "Volume 1";
    private static final String ISSUE_TITLE = "Issue 2";
    private static final String RENAMED_JOURNAL = "Renamed Journal";

    // Production configuration (journal rename tests)
    private static final String JOURNAL_FIELD = "dc.relation.journal";
    private static final String VOLUME_FIELD = "dc.relation.journalvolume";
    private static final String ISSUE_FIELD = "dc.relation.journalissue";
    private static final String ADDITIONAL_JOURNAL_FIELD = "additional.journal.title";
    private static final String ADDITIONAL_VOLUME_FIELD = "additional.volume.title";

    private ItemService itemService;
    private MetadataValueService metadataValueService;
    private ItemEnhancerService itemEnhancerService;
    private AuthorityBackedRelationshipService authorityBackedRelationshipService;
    private ResourcePolicyService resourcePolicyService;
    private ConfigurationService configurationService;
    private final Map<String, Object> originalProperties = new HashMap<>();

    private Collection collection;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();

        DSpace dspace = new DSpace();
        itemService = ContentServiceFactory.getInstance().getItemService();
        metadataValueService = ContentServiceFactory.getInstance().getMetadataValueService();
        itemEnhancerService = dspace.getServiceManager().getServiceByName(
            "org.dspace.content.enhancer.service.ItemEnhancerService", ItemEnhancerService.class);
        authorityBackedRelationshipService = dspace.getServiceManager().getServiceByName(
            AuthorityBackedRelationshipServiceImpl.class.getCanonicalName(),
            AuthorityBackedRelationshipService.class);
        resourcePolicyService = AuthorizeServiceFactory.getInstance().getResourcePolicyService();

        configurationService = dspace.getSingletonService(ConfigurationService.class);
        configurationService.setProperty("authority.controlled.dc.contributor.author", "true");
        configurationService.setProperty("authority.controlled.dc.contributor.editor", "true");
        // The derived authority is only stamped when the target field is authority controlled, otherwise
        // it is dropped by the enhancer to keep the value copyable (e.g. on versioning).
        configurationService.setProperty("authority.controlled.additional.identifier.orcid", "true");
        configurationService.setProperty("authority.controlled.dc.contributor.advisor", "true");
        MetadataImporter.loadRegistry(configurationService.getProperty("dspace.dir")
                                          + "/config/registries/test-types.xml", false);
        MetadataAuthorityService metadataAuthorityService =
            ContentAuthorityServiceFactory.getInstance().getMetadataAuthorityService();
        metadataAuthorityService.clearCache();

        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("community").build();
        collection = CollectionBuilder.createCollection(context, community).withName("collection").build();
        context.restoreAuthSystemState();
    }

    @Test
    public void testDerivedAdditionalMetadataPersistedAndStampedAfterArchive() throws Exception {
        context.turnOffAuthorisationSystem();
        Item person = createPerson(ORCID);
        Item publication = createPublication(person);
        Relationship relationship = promote(publication, person);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        relationship = context.reloadEntity(relationship);

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        MetadataValue additional = singleAdditional(publication, ADDITIONAL_ORCID_FIELD);

        assertThat(additional.getValue(), equalTo(ORCID));
        assertThat(additional.getRelationship(), notNullValue());
        assertThat(additional.getRelationship().getID(), equalTo(relationship.getID()));
        // DURACOM-558: for a non-hierarchical relationship the authority is inherited from the direct parent
        // only when the source field is not authority controlled; the controlled case is covered by
        // testReEnhancementConvergesWhenAuthorityAllowedButDerivedAuthorityIsNull.
        assertThat(additional.getAuthority(), equalTo(person.getID().toString()));
        assertThat(additional.getAuthority(), equalTo(primaryAuthority(publication)));
        Integer firstId = additional.getID();

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        additional = singleAdditional(publication, ADDITIONAL_ORCID_FIELD);

        assertThat(additional.getID(), equalTo(firstId));
        assertThat(additional.getRelationship(), notNullValue());
        assertThat(additional.getRelationship().getID(), equalTo(relationship.getID()));
    }

    @Test
    public void testNoAdditionalWrittenWhenSourceHasNoValues() throws Exception {
        context.turnOffAuthorisationSystem();
        Item person = ItemBuilder.createItem(context, collection)
                                 .withTitle("person")
                                 .withEntityType("Person")
                                 .inArchive()
                                 .build();
        Item publication = createPublication(person);
        promote(publication, person);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);

        // the related person has no ORCID, so no additional value is written at all
        assertThat(itemService.getMetadataByMetadataString(publication, ADDITIONAL_ORCID_FIELD), empty());
    }

    @Test
    public void testDerivedAffiliationMetadataPersistedAndStampedAfterArchive() throws Exception {
        context.turnOffAuthorisationSystem();
        Item person = createPerson(ORCID);
        addAffiliation(person, AFFILIATION);
        itemService.getMetadataByMetadataString(person, "person.affiliation.name")
                   .forEach(value -> value.setConfidence(Choices.CF_ACCEPTED));
        itemService.update(context, person);
        Item publication = createPublication(person);
        Relationship relationship = promote(publication, person);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        relationship = context.reloadEntity(relationship);

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        MetadataValue additional = singleAdditional(publication, ADDITIONAL_AFFILIATION_FIELD);

        assertThat(additional.getValue(), equalTo(AFFILIATION));
        assertThat(additional.getRelationship(), notNullValue());
        assertThat(additional.getRelationship().getID(), equalTo(relationship.getID()));
        Integer firstId = additional.getID();

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        assertThat(singleAdditional(publication, ADDITIONAL_AFFILIATION_FIELD).getID(), equalTo(firstId));
    }

    @Test
    public void testNoAffiliationAdditionalWrittenWhenPersonHasNoAffiliation() throws Exception {
        context.turnOffAuthorisationSystem();
        Item person = createPerson(ORCID);
        Item publication = createPublication(person);
        promote(publication, person);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);

        // the related person has no affiliation, so no additional value is written at all
        assertThat(itemService.getMetadataByMetadataString(publication, ADDITIONAL_AFFILIATION_FIELD), empty());
    }

    @Test
    public void testReconcileNeverRemovesPrimaryValueOrRelationship() throws Exception {
        context.turnOffAuthorisationSystem();
        Item person = createPerson(ORCID);
        Item publication = createPublication(person);
        Relationship relationship = promote(publication, person);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        // the source changes, so the derived value is deleted and rebuilt
        context.turnOffAuthorisationSystem();
        person = context.reloadEntity(person);
        itemService.clearMetadata(context, person, "person", "identifier", "orcid", Item.ANY);
        itemService.addMetadata(context, person, "person", "identifier", "orcid", "en", "0000-0003-1415-9269");
        itemService.update(context, person);
        itemEnhancerService.enhance(context, context.reloadEntity(publication), true);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        MetadataValue primary = itemService.getMetadata(publication, "dc", "contributor", "author", Item.ANY).get(0);
        assertThat(primary.getRelationship().getID(), equalTo(relationship.getID()));
        assertThat(primary.getAuthority(), equalTo(person.getID().toString()));
        assertThat(context.reloadEntity(relationship), notNullValue());
        assertThat(singleAdditional(publication, ADDITIONAL_ORCID_FIELD).getValue(),
                   equalTo("0000-0003-1415-9269"));
    }

    @Test
    public void testReconcileDeletesAdditionalWhenSourceLosesValueAndKeepsPrimary() throws Exception {
        context.turnOffAuthorisationSystem();
        Item person = createPerson(ORCID);
        Item publication = createPublication(person);
        Relationship relationship = promote(publication, person);
        context.restoreAuthSystemState();
        context.commit();

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, context.reloadEntity(publication), false);
        context.restoreAuthSystemState();
        context.commit();
        assertThat(itemService.getMetadataByMetadataString(context.reloadEntity(publication),
                                                           ADDITIONAL_ORCID_FIELD), hasSize(1));

        // the source loses its value: the derived value is deleted, nothing replaces it
        context.turnOffAuthorisationSystem();
        person = context.reloadEntity(person);
        itemService.clearMetadata(context, person, "person", "identifier", "orcid", Item.ANY);
        itemService.update(context, person);
        itemEnhancerService.enhance(context, context.reloadEntity(publication), true);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        assertThat(itemService.getMetadataByMetadataString(publication, ADDITIONAL_ORCID_FIELD), hasSize(0));
        MetadataValue primary = itemService.getMetadata(publication, "dc", "contributor", "author", Item.ANY).get(0);
        assertThat(primary.getRelationship().getID(), equalTo(relationship.getID()));
        assertThat(primary.getAuthority(), equalTo(person.getID().toString()));
        assertThat(context.reloadEntity(relationship), notNullValue());
    }

    @Test
    public void testPrivateRelatedItemDoesNotProduceAdditionalMetadata() throws Exception {
        context.turnOffAuthorisationSystem();
        Group readers = GroupBuilder.createGroup(context).withName("Private person readers").build();
        Item person = createPerson(ORCID);
        restrictReadToGroup(person, readers);
        Item publication = createPublication(person);
        Relationship relationship = promote(publication, person);
        context.restoreAuthSystemState();
        context.commit();

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, context.reloadEntity(publication), false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        assertThat(itemService.getMetadataByMetadataString(publication, ADDITIONAL_ORCID_FIELD), empty());
        MetadataValue primary = itemService.getMetadata(publication, "dc", "contributor", "author", Item.ANY).get(0);
        assertThat(primary.getRelationship().getID(), equalTo(relationship.getID()));
        assertThat(primary.getAuthority(), equalTo(person.getID().toString()));
        assertThat(context.reloadEntity(relationship), notNullValue());
    }

    @Test
    public void testRelatedItemBecomingPrivateRemovesAdditionalAndKeepsPrimary() throws Exception {
        context.turnOffAuthorisationSystem();
        Group readers = GroupBuilder.createGroup(context).withName("Private person readers").build();
        Item person = createPerson(ORCID);
        Item publication = createPublication(person);
        Relationship relationship = promote(publication, person);
        context.restoreAuthSystemState();
        context.commit();

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, context.reloadEntity(publication), false);
        context.restoreAuthSystemState();
        context.commit();
        assertThat(itemService.getMetadataByMetadataString(context.reloadEntity(publication),
                                                           ADDITIONAL_ORCID_FIELD), hasSize(1));

        context.turnOffAuthorisationSystem();
        person = context.reloadEntity(person);
        restrictReadToGroup(person, readers);
        itemEnhancerService.enhance(context, context.reloadEntity(publication), true);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        assertThat(itemService.getMetadataByMetadataString(publication, ADDITIONAL_ORCID_FIELD), empty());
        MetadataValue primary = itemService.getMetadata(publication, "dc", "contributor", "author", Item.ANY).get(0);
        assertThat(primary.getRelationship().getID(), equalTo(relationship.getID()));
        assertThat(primary.getAuthority(), equalTo(person.getID().toString()));
        assertThat(context.reloadEntity(relationship), notNullValue());
    }

    @Test
    public void testChangeOnOneRelationshipDoesNotTouchValuesOfTheOtherOnTheSameTargetField() throws Exception {
        String editorOrcid = "0000-0001-5109-3700";
        context.turnOffAuthorisationSystem();
        Item author = createPerson(ORCID);
        Item editor = createPerson(editorOrcid);
        Item publication = ItemBuilder.createItem(context, collection)
                                      .withTitle("publication")
                                      .withEntityType("Publication")
                                      .withAuthor("Smith, John", author.getID().toString())
                                      .withEditor("Doe, Jane", editor.getID().toString())
                                      .inArchive()
                                      .build();
        promote(publication, author);
        MetadataValue editorValue = itemService
            .getMetadata(publication, "dc", "contributor", "editor", Item.ANY).get(0);
        authorityBackedRelationshipService.promoteResolvedAuthority(context, publication, editorValue, editor);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        Integer authorValueId = itemService.getMetadataByMetadataString(publication, ADDITIONAL_ORCID_FIELD)
                                           .stream().filter(v -> ORCID.equals(v.getValue())).findFirst().get().getID();

        // the editor's ORCID changes: only the editor-derived value is rebuilt
        context.turnOffAuthorisationSystem();
        editor = context.reloadEntity(editor);
        itemService.clearMetadata(context, editor, "person", "identifier", "orcid", Item.ANY);
        itemService.addMetadata(context, editor, "person", "identifier", "orcid", "en", "0000-0003-1415-9269");
        itemService.update(context, editor);
        itemEnhancerService.enhance(context, context.reloadEntity(publication), false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        List<MetadataValue> additionals =
            itemService.getMetadataByMetadataString(publication, ADDITIONAL_ORCID_FIELD);
        assertThat(additionals, hasSize(2));
        assertThat(additionals.stream().map(MetadataValue::getValue).collect(Collectors.toList()),
                   containsInAnyOrder(ORCID, "0000-0003-1415-9269"));
        assertThat(additionals.stream().filter(v -> ORCID.equals(v.getValue())).findFirst().get().getID(),
                   equalTo(authorValueId));
    }

    @Test
    public void testRemovingOneRoleKeepsOnlyTheOtherAdditional() throws Exception {
        assertOnlyOtherAdditionalSurvivesRemoval("editor");
        assertOnlyOtherAdditionalSurvivesRemoval("author");
    }

    private void assertOnlyOtherAdditionalSurvivesRemoval(String qualifierToRemove) throws Exception {
        String editorOrcid = "0000-0001-5109-3700";
        context.turnOffAuthorisationSystem();
        Item author = createPerson(ORCID);
        Item editor = createPerson(editorOrcid);
        Item publication = ItemBuilder.createItem(context, collection)
                                      .withTitle("publication")
                                      .withEntityType("Publication")
                                      .withAuthor("Smith, John", author.getID().toString())
                                      .withEditor("Doe, Jane", editor.getID().toString())
                                      .inArchive()
                                      .build();
        promote(publication, author);
        MetadataValue editorValue = itemService
            .getMetadata(publication, "dc", "contributor", "editor", Item.ANY).get(0);
        authorityBackedRelationshipService.promoteResolvedAuthority(context, publication, editorValue, editor);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        assertThat(itemService.getMetadataByMetadataString(publication, ADDITIONAL_ORCID_FIELD), hasSize(2));

        MetadataValue toRemove = itemService
            .getMetadata(publication, "dc", "contributor", qualifierToRemove, Item.ANY).get(0);
        context.turnOffAuthorisationSystem();
        itemService.removeMetadataValues(context, publication, List.of(toRemove));
        itemService.update(context, publication);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        List<MetadataValue> additionals =
            itemService.getMetadataByMetadataString(publication, ADDITIONAL_ORCID_FIELD);
        assertThat(additionals, hasSize(1));
        assertThat(additionals.get(0).getValue(), equalTo("editor".equals(qualifierToRemove) ? ORCID : editorOrcid));
    }

    @Test
    public void testHiddenSourceFieldIsNotDerivedAndStaysAbsentAfterReload() throws Exception {
        context.turnOffAuthorisationSystem();
        Item person = ItemBuilder.createItem(context, collection)
                                 .withTitle("person")
                                 .withEntityType("Person")
                                 .withPersonEmail("walter@example.org")
                                 .inArchive()
                                 .build();
        Item publication = ItemBuilder.createItem(context, collection)
                                      .withTitle("publication")
                                      .withEntityType("Publication")
                                      .inArchive()
                                      .build();
        MetadataValue advisor = itemService.addMetadata(context, publication, "dc", "contributor", "advisor", null,
                                                        "Smith, John", person.getID().toString(), Choices.CF_ACCEPTED);
        authorityBackedRelationshipService.promoteResolvedAuthority(context, publication, advisor, person);
        context.restoreAuthSystemState();
        context.commit();

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, context.reloadEntity(publication), false);
        context.restoreAuthSystemState();
        context.commit();

        assertThat(itemService.getMetadataByMetadataString(context.reloadEntity(publication),
                                                           "ds-rel-test.additional.email"), empty());
    }

    @Test
    public void testSourceValueAbovePublicSecurityLevelIsNotDerived() throws Exception {
        context.turnOffAuthorisationSystem();
        Item person = ItemBuilder.createItem(context, collection)
                                 .withTitle("person")
                                 .withEntityType("Person")
                                 .withSecuredMetadata("person", "identifier", "orcid",
                                                      ORCID, ADMIN_AND_OWNER_SECURITY_LEVEL)
                                 .inArchive()
                                 .build();
        Item publication = createPublication(person);
        promote(publication, person);
        context.restoreAuthSystemState();
        context.commit();

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, context.reloadEntity(publication), false);
        context.restoreAuthSystemState();
        context.commit();

        // the restricted source value is never copied, also not after a fresh reload
        assertThat(itemService.getMetadataByMetadataString(context.reloadEntity(publication),
                                                           ADDITIONAL_ORCID_FIELD), empty());
    }

    @Test
    public void testReEnhancementIsIdempotentWithDuplicateAdditionalValues() throws Exception {
        context.turnOffAuthorisationSystem();

        Item person = createPerson(ORCID);

        // Add two identical source metadata values.
        addAffiliation(person, AFFILIATION);
        addAffiliation(person, AFFILIATION);

        Item publication = createPublication(person);
        Relationship relationship = promote(publication, person);
        Integer relationshipId = relationship.getID();

        context.restoreAuthSystemState();
        context.commit();

        person = context.reloadEntity(person);
        publication = context.reloadEntity(publication);

        // Precondition: both identical source values are persisted.
        List<MetadataValue> sourceValues = itemService.getMetadataByMetadataString(
            person, "person.affiliation.name");

        assertThat(sourceValues, hasSize(2));
        assertThat(sourceValues.stream()
                               .map(MetadataValue::getValue)
                               .collect(Collectors.toList()),
                   containsInAnyOrder(AFFILIATION, AFFILIATION));

        // Generate additional metadata.
        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);

        List<MetadataValue> additionals = itemService.getMetadataByMetadataString(
            publication, ADDITIONAL_AFFILIATION_FIELD);

        // Precondition: both duplicate additional values are generated.
        assertThat(additionals, hasSize(2));
        assertThat(additionals.stream()
                              .map(MetadataValue::getValue)
                              .collect(Collectors.toList()),
                   containsInAnyOrder(AFFILIATION, AFFILIATION));

        List<Integer> originalIds = additionals.stream()
                                               .map(MetadataValue::getID)
                                               .sorted()
                                               .collect(Collectors.toList());

        // Re-enhance without changing any source metadata.
        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);

        additionals = itemService.getMetadataByMetadataString(
            publication, ADDITIONAL_AFFILIATION_FIELD);

        assertThat(additionals, hasSize(2));

        assertThat(additionals.stream()
                              .map(MetadataValue::getValue)
                              .collect(Collectors.toList()),
                   containsInAnyOrder(AFFILIATION, AFFILIATION));

        for (MetadataValue additional : additionals) {
            assertThat(additional.getRelationship(), notNullValue());
            assertThat(additional.getRelationship().getID(), equalTo(relationshipId));
        }

        List<Integer> currentIds = additionals.stream()
                                              .map(MetadataValue::getID)
                                              .sorted()
                                              .collect(Collectors.toList());

        // Unchanged additional metadata must not be deleted and recreated.
        assertThat(currentIds, equalTo(originalIds));
    }

    @Test
    public void testReEnhancementConvergesWhenAuthorityAllowedButDerivedAuthorityIsNull() throws Exception {
        MetadataAuthorityService metadataAuthorityService =
            ContentAuthorityServiceFactory.getInstance().getMetadataAuthorityService();
        try {
            // the target field is authority controlled (see setUp) and the source field is too, so the
            // primary authority is not inherited and the source value carries no authority
            configurationService.setProperty(ORCID_AUTHORITY_CONTROL_KEY, "true");
            metadataAuthorityService.clearCache();

            context.turnOffAuthorisationSystem();
            Item person = createPerson(ORCID);
            itemService.getMetadataByMetadataString(person, "person.identifier.orcid")
                       .forEach(value -> value.setConfidence(Choices.CF_ACCEPTED));
            itemService.update(context, person);
            Item publication = createPublication(person);
            promote(publication, person);
            Item reloaded = context.reloadEntity(publication);
            assertThat(itemEnhancerService.enhance(context, reloaded, false), equalTo(true));
            context.restoreAuthSystemState();
            context.commit();

            publication = context.reloadEntity(publication);
            MetadataValue first = singleAdditional(publication, ADDITIONAL_ORCID_FIELD);
            Integer firstId = first.getID();
            assertThat(first.getValue(), equalTo(ORCID));
            assertThat(first.getAuthority(), nullValue());
            int storedConfidence = first.getConfidence();

            context.turnOffAuthorisationSystem();
            boolean changed = itemEnhancerService.enhance(context, publication, false);
            context.restoreAuthSystemState();
            context.commit();
            assertThat(changed, equalTo(false));

            publication = context.reloadEntity(publication);
            MetadataValue second = singleAdditional(publication, ADDITIONAL_ORCID_FIELD);
            assertThat(second.getID(), equalTo(firstId));
            assertThat(second.getAuthority(), nullValue());
            assertThat(second.getConfidence(), equalTo(storedConfidence));
        } finally {
            configurationService.setProperty(ORCID_AUTHORITY_CONTROL_KEY, "false");
            metadataAuthorityService.clearCache();
        }
    }


    /**
     * Happy path with every field authority controlled: the authority of each additional must be the UUID of
     * the real ancestor, not the UUID of the direct parent.
     */
    @Test
    public void testAdditionalsCarryTheAuthorityOfTheRealAncestor() throws Exception {
        configureAuthorityControl(true);

        buildHierarchy();
        enhanceDownTheChain();

        // Volume: Journal is the direct parent, covered by the primary -> no additional at all
        assertThat(itemService.getMetadataByMetadataString(volume, ADDITIONAL_JOURNAL_TITLE), hasSize(0));

        // Issue: 1 additional (journal title, grandparent), authority = Journal
        MetadataValue issueJournal = single(issue, ADDITIONAL_JOURNAL_TITLE);
        assertThat(issueJournal.getValue(), equalTo(JOURNAL_TITLE));
        assertThat(issueJournal.getAuthority(), equalTo(journal.getID().toString()));

        // Publication: 2 additionals (volume title + journal title)
        MetadataValue pubVolume = single(publication, ADDITIONAL_VOLUME_TITLE);
        assertThat(pubVolume.getValue(), equalTo(VOLUME_TITLE));
        assertThat(pubVolume.getAuthority(), equalTo(volume.getID().toString()));

        MetadataValue pubJournal = single(publication, ADDITIONAL_JOURNAL_TITLE);
        assertThat(pubJournal.getValue(), equalTo(JOURNAL_TITLE));
        // This is the hierarchy requirement: the authority must be the ultimate ancestor (Journal)
        assertThat(pubJournal.getAuthority(), equalTo(journal.getID().toString()));
    }

    /**
     * The Volume stores its direct parent (Journal) only as the primary relationship metadata: no additional
     * duplicate of it may be created, not even after repeated enhancement.
     */
    @Test
    public void testVolumeDoesNotReceiveDuplicateAdditional() throws Exception {
        configureAuthorityControl(true);

        buildHierarchy();
        enhanceDownTheChain();
        enhanceDownTheChain();

        assertThat(itemService.getMetadataByMetadataString(volume, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
        assertThat(itemService.getMetadataByMetadataString(volume, ADDITIONAL_VOLUME_TITLE), hasSize(0));
        assertThat(single(volume, PRIMARY_JOURNAL).getAuthority(), equalTo(journal.getID().toString()));
    }

    /**
     * Deep mode cascades down through the hierarchy: moving the Issue to a Volume under another Journal
     * refreshes the Issue and its Publication descendants and removes the now-obsolete additionals.
     */
    @Test
    public void testDeepCascadeRefreshesDescendantsAndRemovesObsoleteAdditionals() throws Exception {
        configureAuthorityControl(true);

        buildHierarchy();
        enhanceDownTheChain();

        context.turnOffAuthorisationSystem();
        Item secondJournal = ItemBuilder.createItem(context, collection)
                                        .withTitle("Second Journal").withEntityType("Journal").inArchive().build();
        Item secondVolume = createChild("JournalVolume", "Second Volume", "ispartof", "journal",
                                        secondJournal, "Second Journal");
        promote(secondVolume, PRIMARY_JOURNAL, secondJournal);
        context.restoreAuthSystemState();
        context.commit();

        // Move the Issue to the second Volume, replacing its primary relationship.
        context.turnOffAuthorisationSystem();
        issue = context.reloadEntity(issue);
        itemService.clearMetadata(context, issue, "ds-rel-test", "ispartof", "volume", Item.ANY);
        itemService.update(context, issue);
        context.restoreAuthSystemState();
        context.commit();

        context.turnOffAuthorisationSystem();
        issue = context.reloadEntity(issue);
        MetadataValue newPrimary = itemService.addMetadata(context, issue, "ds-rel-test", "ispartof", "volume",
                                                           null, "Second Volume", secondVolume.getID().toString(),
                                                           Choices.CF_ACCEPTED);
        itemService.update(context, issue);
        authorityBackedRelationshipService.promoteResolvedAuthority(context, issue, newPrimary, secondVolume);
        context.restoreAuthSystemState();
        context.commit();

        // Deep-enhancing the changed ancestor cascades to its descendants.
        issue = context.reloadEntity(issue);
        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, issue, true);
        context.restoreAuthSystemState();
        context.commit();

        issue = context.reloadEntity(issue);
        publication = context.reloadEntity(publication);

        MetadataValue issueJournal = single(issue, ADDITIONAL_JOURNAL_TITLE);
        assertThat(issueJournal.getValue(), equalTo("Second Journal"));
        assertThat(issueJournal.getAuthority(), equalTo(secondJournal.getID().toString()));

        List<MetadataValue> pubVolume =
            itemService.getMetadataByMetadataString(publication, ADDITIONAL_VOLUME_TITLE);
        assertThat(pubVolume, hasSize(1));
        assertThat(pubVolume.get(0).getValue(), equalTo("Second Volume"));
        assertThat(pubVolume.get(0).getAuthority(), equalTo(secondVolume.getID().toString()));

        MetadataValue pubJournal = single(publication, ADDITIONAL_JOURNAL_TITLE);
        assertThat(pubJournal.getValue(), equalTo("Second Journal"));
        assertThat(pubJournal.getAuthority(), equalTo(secondJournal.getID().toString()));
    }

    /**
     * The cascade must not depend on the WRITE permission of the current user on the refreshed ancestors and
     * descendants: a non-admin user enhancing the leaf (incremental) and the root (deep) still refreshes them.
     */
    @Test
    public void testCascadeWorksForNonAdminUserWithoutWriteOnCascadedItems() throws Exception {
        configureAuthorityControl(true);

        buildHierarchy();
        enhanceDownTheChain();

        context.turnOffAuthorisationSystem();
        MetadataValue volumeJournal = single(volume, PRIMARY_JOURNAL);
        volumeJournal.setValue("Renamed Journal");
        metadataValueService.update(context, volumeJournal);
        itemService.update(context, volume);
        context.restoreAuthSystemState();
        context.commit();

        // The user may write only the item being enhanced, never the cascaded ones.
        context.turnOffAuthorisationSystem();
        grantWrite(publication);
        grantWrite(journal);
        context.restoreAuthSystemState();
        context.commit();

        try {
            // Ancestor cascade: the non-admin user enhances the Publication, the Issue is refreshed on the way.
            context.setCurrentUser(eperson);
            itemEnhancerService.enhance(context, context.reloadEntity(publication), false);
            context.commit();

            issue = context.reloadEntity(issue);
            publication = context.reloadEntity(publication);
            assertThat(single(issue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo("Renamed Journal"));
            assertThat(single(issue, ADDITIONAL_JOURNAL_TITLE).getAuthority(),
                       equalTo(journal.getID().toString()));
            assertThat(single(publication, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo("Renamed Journal"));
            assertThat(single(publication, ADDITIONAL_JOURNAL_TITLE).getAuthority(),
                       equalTo(journal.getID().toString()));

            // Descendant cascade: the non-admin user deep-enhances the Journal.
            context.turnOffAuthorisationSystem();
            volumeJournal = single(context.reloadEntity(volume), PRIMARY_JOURNAL);
            volumeJournal.setValue("Renamed Again");
            metadataValueService.update(context, volumeJournal);
            context.restoreAuthSystemState();
            context.commit();

            itemEnhancerService.enhance(context, context.reloadEntity(journal), true);
            context.commit();

            issue = context.reloadEntity(issue);
            publication = context.reloadEntity(publication);
            assertThat(single(issue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo("Renamed Again"));
            assertThat(single(issue, ADDITIONAL_JOURNAL_TITLE).getAuthority(),
                       equalTo(journal.getID().toString()));
            assertThat(single(publication, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo("Renamed Again"));
            assertThat(single(publication, ADDITIONAL_JOURNAL_TITLE).getAuthority(),
                       equalTo(journal.getID().toString()));
        } finally {
            context.setCurrentUser(admin);
        }
    }

    /**
     * Deep-enhancing a Volume must only cascade down to its own descendants: it must not climb to the parent
     * Journal and from there descend on the sibling Volumes. The sibling Volume primary is changed without
     * re-enhancing; if the cascade reached the sibling's Issue, the Issue would pick up the new value.
     */
    @Test
    public void testDeepEnhanceOfVolumeDoesNotTouchSiblingVolumes() throws Exception {
        configureAuthorityControl(true);

        buildHierarchy();
        enhanceDownTheChain();

        context.turnOffAuthorisationSystem();
        Item siblingVolume = createChild("JournalVolume", "Volume 2", "ispartof", "journal",
                                         journal, JOURNAL_TITLE);
        Item siblingIssue = createChild("JournalIssue", "Sibling Issue", "ispartof", "volume",
                                        siblingVolume, "Volume 2");
        promote(siblingVolume, PRIMARY_JOURNAL, journal);
        promote(siblingIssue, PRIMARY_VOLUME, siblingVolume);
        context.restoreAuthSystemState();
        context.commit();

        for (Item item : new Item[] {siblingVolume, siblingIssue}) {
            context.turnOffAuthorisationSystem();
            itemEnhancerService.enhance(context, context.reloadEntity(item), false);
            context.restoreAuthSystemState();
            context.commit();
        }
        siblingIssue = context.reloadEntity(siblingIssue);
        assertThat(single(siblingIssue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));

        // Make the sibling Issue stale without enhancing anything.
        context.turnOffAuthorisationSystem();
        siblingVolume = context.reloadEntity(siblingVolume);
        MetadataValue siblingPrimary = single(siblingVolume, PRIMARY_JOURNAL);
        siblingPrimary.setValue("Sibling Renamed Journal");
        metadataValueService.update(context, siblingPrimary);
        itemService.update(context, siblingVolume);
        context.restoreAuthSystemState();
        context.commit();

        // Deep-enhance only the first Volume.
        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, context.reloadEntity(volume), true);
        context.restoreAuthSystemState();
        context.commit();

        // The own descendants are correct...
        issue = context.reloadEntity(issue);
        publication = context.reloadEntity(publication);
        assertThat(single(issue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));
        assertThat(single(publication, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));

        // ...while the sibling branch has not been re-enhanced.
        siblingIssue = context.reloadEntity(siblingIssue);
        assertThat(single(siblingIssue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));
    }

    /**
     * Deep-enhancing an already consistent hierarchy must not rewrite the derived values: the persisted
     * metadata keep the same ids.
     */
    @Test
    public void testDeepReEnhancementOfUnchangedHierarchyKeepsMetadataValueIds() throws Exception {
        configureAuthorityControl(true);

        buildHierarchy();
        enhanceDownTheChain();

        issue = context.reloadEntity(issue);
        publication = context.reloadEntity(publication);
        Integer issueJournalId = single(issue, ADDITIONAL_JOURNAL_TITLE).getID();
        Integer pubJournalId = single(publication, ADDITIONAL_JOURNAL_TITLE).getID();
        Integer pubVolumeId = single(publication, ADDITIONAL_VOLUME_TITLE).getID();

        context.turnOffAuthorisationSystem();
        journal = context.reloadEntity(journal);
        itemEnhancerService.enhance(context, journal, true);
        context.restoreAuthSystemState();
        context.commit();

        issue = context.reloadEntity(issue);
        publication = context.reloadEntity(publication);
        assertThat(single(issue, ADDITIONAL_JOURNAL_TITLE).getID(), equalTo(issueJournalId));
        assertThat(single(publication, ADDITIONAL_JOURNAL_TITLE).getID(), equalTo(pubJournalId));
        assertThat(single(publication, ADDITIONAL_VOLUME_TITLE).getID(), equalTo(pubVolumeId));
    }

    /**
     * Multilingual values placed on the primary fields are copied per language and authority, and survive
     * re-enhancement without duplicating or losing the pairing with the real ancestor authority.
     */
    @Test
    public void testMultilingualValuesSurviveEnhancementAndReEnhancement() throws Exception {
        configureAuthorityControl(true);

        buildHierarchy();

        context.turnOffAuthorisationSystem();
        volume = context.reloadEntity(volume);
        itemService.addMetadata(context, volume, "ds-rel-test", "ispartof", "journal", "it",
                                "Journal of Tests IT", journal.getID().toString(), Choices.CF_ACCEPTED);
        itemService.update(context, volume);

        issue = context.reloadEntity(issue);
        itemService.addMetadata(context, issue, "ds-rel-test", "ispartof", "volume", "it",
                                "Volume 1 IT", volume.getID().toString(), Choices.CF_ACCEPTED);
        itemService.update(context, issue);
        context.restoreAuthSystemState();
        context.commit();

        enhanceDownTheChain();

        assertMultilingualAdditionals();

        // Re-enhance the leaf incrementally: no duplicates, no lost languages and authorities stay paired.
        context.turnOffAuthorisationSystem();
        publication = context.reloadEntity(publication);
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        issue = context.reloadEntity(issue);
        publication = context.reloadEntity(publication);
        assertMultilingualAdditionals();
    }

    private void grantWrite(Item item) throws Exception {
        AuthorizeServiceFactory.getInstance().getAuthorizeService()
                               .addPolicy(context, context.reloadEntity(item), Constants.WRITE, eperson);
    }

    private void assertMultilingualAdditionals() {
        List<MetadataValue> issueJournal =
            itemService.getMetadataByMetadataString(issue, ADDITIONAL_JOURNAL_TITLE);
        assertThat(issueJournal, hasSize(2));
        assertValueWithLanguageAndAuthority(issueJournal, "Journal of Tests", null,
                                            journal.getID().toString());
        assertValueWithLanguageAndAuthority(issueJournal, "Journal of Tests IT", "it",
                                            journal.getID().toString());

        List<MetadataValue> publicationVolume =
            itemService.getMetadataByMetadataString(publication, ADDITIONAL_VOLUME_TITLE);
        assertThat(publicationVolume, hasSize(2));
        assertValueWithLanguageAndAuthority(publicationVolume, "Volume 1", null,
                                            volume.getID().toString());
        assertValueWithLanguageAndAuthority(publicationVolume, "Volume 1 IT", "it",
                                            volume.getID().toString());

        List<MetadataValue> publicationJournal =
            itemService.getMetadataByMetadataString(publication, ADDITIONAL_JOURNAL_TITLE);
        assertThat(publicationJournal, hasSize(2));
        assertValueWithLanguageAndAuthority(publicationJournal, "Journal of Tests", null,
                                            journal.getID().toString());
        assertValueWithLanguageAndAuthority(publicationJournal, "Journal of Tests IT", "it",
                                            journal.getID().toString());
    }

    private void assertValueWithLanguageAndAuthority(List<MetadataValue> values, String value,
                                                     String language, String authority) {
        long matches = values.stream()
                             .filter(v -> Objects.equals(value, v.getValue())
                                 && Objects.equals(language, v.getLanguage())
                                 && Objects.equals(authority, v.getAuthority()))
                             .count();
        assertThat(String.format("Expected exactly one value %s (%s) with authority %s",
                                 value, language, authority),
                   matches, equalTo(1L));
    }

    /**
     * A non-copyable ancestor (non-discoverable, withdrawn or not archived) must not be used as a source of
     * derived values.
     */
    @Test
    public void testNonCopyableAncestorStatesAreNotACopySource() throws Exception {
        configureAuthorityControl(true);
        assertNonCopyableAncestorIsNotACopySource(false, true, false);
        assertNonCopyableAncestorIsNotACopySource(true, false, true);
        assertNonCopyableAncestorIsNotACopySource(true, false, false);
    }

    private void assertNonCopyableAncestorIsNotACopySource(boolean discoverable, boolean archived, boolean withdrawn)
        throws Exception {
        buildHierarchy();
        setState(volume, discoverable, archived, withdrawn);

        enhanceDownTheChain();

        assertThat(itemService.getMetadataByMetadataString(issue, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
        assertThat(itemService.getMetadataByMetadataString(publication, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
        // the Volume title comes from the Issue primary, and the Issue is still public
        assertThat(single(publication, ADDITIONAL_VOLUME_TITLE).getValue(), equalTo(VOLUME_TITLE));
    }

    /**
     * A hidden intermediate item must not leak its metadata (or what it copied) to its descendants.
     */
    @Test
    public void testNonDiscoverableIntermediateItemDoesNotFeedDescendants() throws Exception {
        configureAuthorityControl(true);
        buildHierarchy();
        setState(issue, false, true, false);

        enhanceDownTheChain();

        // the hidden item still derives from its own public ancestors
        assertThat(single(issue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));
        // its descendant gets nothing through it
        assertThat(itemService.getMetadataByMetadataString(publication, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
        assertThat(itemService.getMetadataByMetadataString(publication, ADDITIONAL_VOLUME_TITLE), hasSize(0));
    }

    /**
     * Hiding a descendant does not stop it from receiving values from its public ancestors.
     */
    @Test
    public void testNonDiscoverableDescendantStillReceivesPublicAncestorValues() throws Exception {
        configureAuthorityControl(true);
        buildHierarchy();
        setState(publication, false, true, false);

        enhanceDownTheChain();

        assertThat(single(publication, ADDITIONAL_VOLUME_TITLE).getValue(), equalTo(VOLUME_TITLE));
        assertThat(single(publication, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));
    }

    private void setState(Item item, boolean discoverable, boolean archived, boolean withdrawn)
        throws Exception {
        context.turnOffAuthorisationSystem();
        Item reloaded = context.reloadEntity(item);
        reloaded.setDiscoverable(discoverable);
        reloaded.setArchived(archived);
        if (withdrawn) {
            context.setCurrentUser(admin);
            itemService.withdraw(context, reloaded);
        }
        itemService.update(context, reloaded);
        context.restoreAuthSystemState();
        context.commit();
    }

    private void buildHierarchy() throws Exception {
        context.turnOffAuthorisationSystem();
        journal = ItemBuilder.createItem(context, collection)
                             .withTitle(JOURNAL_TITLE).withEntityType("Journal").inArchive().build();
        volume = createChild("JournalVolume", VOLUME_TITLE, "ispartof", "journal", journal, JOURNAL_TITLE);
        issue = createChild("JournalIssue", ISSUE_TITLE, "ispartof", "volume", volume, VOLUME_TITLE);
        publication = createChild("Publication", "publication", "ispartof", "issue", issue, ISSUE_TITLE);

        promote(volume, PRIMARY_JOURNAL, journal);
        promote(issue, PRIMARY_VOLUME, volume);
        promote(publication, PRIMARY_ISSUE, issue);
        context.restoreAuthSystemState();
        context.commit();
    }

    private Item createChild(String entityType, String title, String element, String qualifier, Item parent,
                             String parentTitle) {
        return ItemBuilder.createItem(context, collection)
                          .withTitle(title)
                          .withEntityType(entityType)
                          .withMetadata("ds-rel-test", element, qualifier, null, parentTitle,
                                        parent.getID().toString(), Choices.CF_ACCEPTED)
                          .inArchive()
                          .build();
    }

    private void promote(Item child, String field, Item parent) throws Exception {
        String[] f = field.split("\\.");
        MetadataValue primary = itemService.getMetadata(child, f[0], f[1], f[2], Item.ANY).get(0);
        authorityBackedRelationshipService.promoteResolvedAuthority(context, child, primary, parent);
    }

    /**
     * Cascade performed by hand, top-down, the way the hop-by-hop refresh is meant to work.
     */
    private void enhanceDownTheChain() throws Exception {
        for (Item item : new Item[] {volume, issue, publication}) {
            context.turnOffAuthorisationSystem();
            itemEnhancerService.enhance(context, context.reloadEntity(item), false);
            context.restoreAuthSystemState();
            context.commit();
        }
        volume = context.reloadEntity(volume);
        issue = context.reloadEntity(issue);
        publication = context.reloadEntity(publication);
    }

    /**
     * Restores the authority configuration changed by the tests and drops the authority cache.
     */
    @After
    public void restoreAuthorityControl() {
        originalProperties.forEach((key, value) -> {
            configurationService.setProperty(key, value);
        });
        originalProperties.clear();
        ContentAuthorityServiceFactory.getInstance().getMetadataAuthorityService().clearCache();
    }

    private void setTestProperty(String key, String value) {
        originalProperties.putIfAbsent(key, configurationService.getPropertyValue(key));
        configurationService.setProperty(key, value);
    }

    private void configureAuthorityControl(boolean additionalsControlled) {
        String controlled = Boolean.toString(additionalsControlled);
        // primaries must always be authority controlled to be promoted to a relationship
        setTestProperty("authority.controlled." + PRIMARY_JOURNAL, "true");
        setTestProperty("authority.controlled." + PRIMARY_VOLUME, "true");
        setTestProperty("authority.controlled." + PRIMARY_ISSUE, "true");
        setTestProperty("authority.controlled." + ADDITIONAL_JOURNAL_TITLE, controlled);
        setTestProperty("authority.controlled." + ADDITIONAL_VOLUME_TITLE, controlled);
        ContentAuthorityServiceFactory.getInstance().getMetadataAuthorityService().clearCache();
    }

    private MetadataValue single(Item item, String field) {
        List<MetadataValue> values = itemService.getMetadataByMetadataString(item, field);
        assertThat(values, hasSize(1));
        return values.get(0);
    }


    // ---------------------------------------------------------------------------------------------------------
    // Journal -> Volume -> Issue -> Publication: rename of an ancestor title (production configuration:
    // dc.relation.journal / journalvolume / journalissue and additional.journal.title / additional.volume.title)
    //
    // The text of the primary fields (dc.relation.journal on the Volume, dc.relation.journalvolume on the Issue,
    // dc.relation.journalissue on the Publication) is stored on the child, next to the authority that points at
    // the parent. It is not derived from the parent title. The additionals are copies of those stored texts, hop
    // by hop, so they can never be fresher than the stored text they are copied from.
    //
    // These tests assert the CURRENT behavior (stale titles), they do not assert the desired one.
    // ---------------------------------------------------------------------------------------------------------

    /**
     * Renaming the Journal title (dc.title) and deep-enhancing the Journal changes nothing downstream: the
     * Volume still stores "Nature" in dc.relation.journal, and the descendants copy that stored text.
     * The authorities still point at the (renamed) Journal.
     */
    @Test
    public void testJournalRenameLeavesStoredAndDerivedTitlesStale() throws Exception {
        buildProductionHierarchy();

        renameTitle(journal, "Nature Reviews");

        enhanceItems(true, journal);
        reloadAll();

        assertThat(single(journal, "dc.title").getValue(), equalTo("Nature Reviews"));

        // stored text, written once when the Volume was created
        assertThat(values(volume, JOURNAL_FIELD), equalTo(List.of("Nature")));
        assertThat(values(issue, VOLUME_FIELD), equalTo(List.of("Volume 1")));
        assertThat(values(publication, ISSUE_FIELD), equalTo(List.of("Issue 2")));

        // derived copies of the stored text above
        assertThat(values(issue, ADDITIONAL_JOURNAL_FIELD), equalTo(List.of("Nature")));
        assertThat(values(publication, ADDITIONAL_VOLUME_FIELD), equalTo(List.of("Volume 1")));
        assertThat(values(publication, ADDITIONAL_JOURNAL_FIELD), equalTo(List.of("Nature")));

        // the link to the real ancestor is intact, only the label is stale
        assertThat(single(volume, JOURNAL_FIELD).getAuthority(), equalTo(journal.getID().toString()));
        assertThat(single(issue, ADDITIONAL_JOURNAL_FIELD).getAuthority(), equalTo(journal.getID().toString()));
        assertThat(single(publication, ADDITIONAL_JOURNAL_FIELD).getAuthority(),
                   equalTo(journal.getID().toString()));
    }

    /**
     * Same problem one level down: renaming the Volume title does not reach dc.relation.journalvolume on the Issue,
     * nor additional.volume.title on the Publication.
     */
    @Test
    public void testVolumeRenameLeavesStoredAndDerivedTitlesStale() throws Exception {
        buildProductionHierarchy();

        renameTitle(volume, "Volume One");

        enhanceItems(true, volume);
        reloadAll();

        assertThat(single(volume, "dc.title").getValue(), equalTo("Volume One"));
        assertThat(values(issue, VOLUME_FIELD), equalTo(List.of("Volume 1")));
        assertThat(values(publication, ADDITIONAL_VOLUME_FIELD), equalTo(List.of("Volume 1")));
        assertThat(single(publication, ADDITIONAL_VOLUME_FIELD).getAuthority(),
                   equalTo(volume.getID().toString()));
    }

    /**
     * The derived values are refreshed correctly as soon as the stored text hop is fixed: if
     * dc.relation.journal on the Volume is updated to the new title (in place, keeping the relationship),
     * a deep enhancement of the Journal brings the Issue and Publication additionals up to date. This shows
     * that the enhancer cascade works and the staleness comes only from the stored text.
     */
    @Test
    public void testUpdatingStoredVolumeJournalTextPropagatesToDescendants() throws Exception {
        buildProductionHierarchy();

        renameTitle(journal, "Nature Reviews");

        context.turnOffAuthorisationSystem();
        volume = context.reloadEntity(volume);
        MetadataValue stored = itemService.getMetadataByMetadataString(volume, JOURNAL_FIELD).get(0);
        stored.setValue("Nature Reviews");
        metadataValueService.update(context, stored);
        itemService.update(context, volume);
        context.restoreAuthSystemState();
        context.commit();

        enhanceItems(true, journal);
        reloadAll();

        assertThat(values(volume, JOURNAL_FIELD), equalTo(List.of("Nature Reviews")));
        assertThat(values(issue, ADDITIONAL_JOURNAL_FIELD), equalTo(List.of("Nature Reviews")));
        assertThat(values(publication, ADDITIONAL_JOURNAL_FIELD), equalTo(List.of("Nature Reviews")));
        // the Volume title was not renamed, so these remain as they were
        assertThat(values(issue, VOLUME_FIELD), equalTo(List.of("Volume 1")));
        assertThat(values(publication, ADDITIONAL_VOLUME_FIELD), equalTo(List.of("Volume 1")));
    }

    /**
     * Builds the Nature -> Volume 1 -> Issue 2 -> Publication hierarchy with the production fields, enhances it
     * hop by hop and checks that the additionals are derived.
     */
    private void buildProductionHierarchy() throws Exception {
        context.turnOffAuthorisationSystem();
        journal = ItemBuilder.createItem(context, collection)
                             .withTitle("Nature")
                             .withEntityType("Journal")
                             .inArchive()
                             .build();
        volume = ItemBuilder.createItem(context, collection).withTitle("Volume 1")
                            .withEntityType("JournalVolume").withRelationJournal("Nature", journal.getID().toString())
                            .inArchive()
                            .build();
        issue = ItemBuilder.createItem(context, collection).withTitle("Issue 2")
                           .withEntityType("JournalIssue")
                           .withRelationJournalVolume("Volume 1", volume.getID().toString())
                           .inArchive()
                           .build();
        publication = ItemBuilder.createItem(context, collection).withTitle("Publication")
                                 .withEntityType("Publication")
                                 .withRelationJournalIssue("Issue 2", issue.getID().toString())
                                 .inArchive()
                                 .build();
        promote(volume, JOURNAL_FIELD, journal);
        promote(issue, VOLUME_FIELD, volume);
        promote(publication, ISSUE_FIELD, issue);
        context.restoreAuthSystemState();
        context.commit();

        enhanceItems(false, volume, issue, publication);
        reloadAll();

        // Baseline: everything says "Nature" / "Volume 1"
        assertThat(values(volume, JOURNAL_FIELD), equalTo(List.of("Nature")));
        assertThat(values(issue, VOLUME_FIELD), equalTo(List.of("Volume 1")));
        assertThat(values(issue, ADDITIONAL_JOURNAL_FIELD), equalTo(List.of("Nature")));
        assertThat(values(publication, ISSUE_FIELD), equalTo(List.of("Issue 2")));
        assertThat(values(publication, ADDITIONAL_VOLUME_FIELD), equalTo(List.of("Volume 1")));
        assertThat(values(publication, ADDITIONAL_JOURNAL_FIELD), equalTo(List.of("Nature")));
    }

    private void renameTitle(Item item, String title) throws Exception {
        context.turnOffAuthorisationSystem();
        Item target = context.reloadEntity(item);
        itemService.clearMetadata(context, target, "dc", "title", null, Item.ANY);
        itemService.addMetadata(context, target, "dc", "title", null, null, title);
        itemService.update(context, target);
        context.restoreAuthSystemState();
        context.commit();
    }

    private void enhanceItems(boolean deep, Item... items) throws Exception {
        for (Item item : items) {
            context.turnOffAuthorisationSystem();
            itemEnhancerService.enhance(context, context.reloadEntity(item), deep);
            context.restoreAuthSystemState();
            context.commit();
        }
    }

    private void reloadAll() throws Exception {
        journal = context.reloadEntity(journal);
        volume = context.reloadEntity(volume);
        issue = context.reloadEntity(issue);
        publication = context.reloadEntity(publication);
    }

    private List<String> values(Item item, String field) {
        return itemService.getMetadataByMetadataString(item, field).stream().map(MetadataValue::getValue).toList();
    }

    // ---------------------------------------------------------------------------------------------------------
    // Characterization of stale derived values (production code leaves them stale or never repairs them).
    // Every assertion describes what the code does today; where the desired behaviour differs, the test says so
    // in a DESIRED: comment next to the assertion. When the production code is fixed, flip those assertions.
    // Hierarchy: Journal <- Volume <- Issue <- Publication; "the ancestor title changes" is simulated by
    // renaming the Volume primary value (ds-rel-test.ispartof.journal) in place. The itemenhancer event
    // consumer is disabled so that each test controls exactly which enhancements run.
    // ---------------------------------------------------------------------------------------------------------

    private Item journal;
    private Item volume;
    private Item issue;
    private Item publication;

    private void buildJournalAndVolume() throws Exception {
        setTestProperty("itemenhancer.enabled", "false");
        configureAuthorityControl(true);
        context.turnOffAuthorisationSystem();
        journal = ItemBuilder.createItem(context, collection)
                             .withTitle(JOURNAL_TITLE).withEntityType("Journal").inArchive().build();
        volume = child("JournalVolume", VOLUME_TITLE, "journal", journal, JOURNAL_TITLE);
        promote(volume, PRIMARY_JOURNAL, journal);
        context.restoreAuthSystemState();
        context.commit();
    }

    /**
     * A non-deep enhancement of the changed ancestor (the Volume) returns false because the Volume has no
     * additionals of its own. Since {@code ItemEnhancerServiceImpl.enhance} only calls
     * {@code saveAffectedItemsForUpdate} when the item itself changed, nothing is queued and every descendant
     * keeps the old Journal title.
     */
    @Test
    public void testNonDeepEnhanceOfUnchangedAncestorQueuesNothingAndLeavesDescendantsStale() throws Exception {
        buildJournalAndVolume();
        Item issue = child("JournalIssue", "Issue 1", "volume", volume, VOLUME_TITLE);
        Item publication = child("Publication", "Pub 1", "issue", issue, "Issue 1");
        promoteAll(issue, PRIMARY_VOLUME, volume);
        promoteAll(publication, PRIMARY_ISSUE, issue);
        enhanceNonDeep(volume, issue, publication);
        drainQueue();

        renameVolumeJournal(RENAMED_JOURNAL);

        boolean updated = enhance(volume, false);

        assertThat(updated, equalTo(false));
        // DESIRED: the Volume changed (its primary was renamed), so Issue and Publication should be queued.
        assertThat(drainQueue(), empty());
        // DESIRED: RENAMED_JOURNAL (once the queue / cascade has run). Today they keep the old title forever.
        assertThat(journalTitles(issue), contains(JOURNAL_TITLE));
        assertThat(journalTitles(publication), contains(JOURNAL_TITLE));
    }

    /**
     * Non-deep enhancement of one Issue refreshes that Issue and queues its own children, but the sibling
     * Issue under the same Volume is neither refreshed nor queued: it stays stale.
     */
    @Test
    public void testNonDeepEnhanceOfOneIssueDoesNotRefreshSiblingIssue() throws Exception {
        buildJournalAndVolume();
        Item issue1 = child("JournalIssue", "Issue 1", "volume", volume, VOLUME_TITLE);
        Item issue2 = child("JournalIssue", "Issue 2", "volume", volume, VOLUME_TITLE);
        Item pub1 = child("Publication", "Pub 1", "issue", issue1, "Issue 1");
        Item pub2 = child("Publication", "Pub 2", "issue", issue1, "Issue 1");
        promoteAll(issue1, PRIMARY_VOLUME, volume);
        promoteAll(issue2, PRIMARY_VOLUME, volume);
        promoteAll(pub1, PRIMARY_ISSUE, issue1);
        promoteAll(pub2, PRIMARY_ISSUE, issue1);
        enhanceNonDeep(volume, issue1, issue2, pub1, pub2);
        drainQueue();

        renameVolumeJournal(RENAMED_JOURNAL);

        assertThat(enhance(issue1, false), equalTo(true));
        assertThat(journalTitles(issue1), contains(RENAMED_JOURNAL));

        // Only the children of the enhanced Issue are queued.
        Set<UUID> queued = drainQueue();
        assertThat(queued, equalTo(Set.of(pub1.getID(), pub2.getID())));
        // DESIRED: issue2 (same Volume, same renamed ancestor) should also be refreshed/queued.
        assertThat(queued.contains(issue2.getID()), equalTo(false));

        // Processing the queue fixes the children of issue1 ...
        enhanceNonDeep(pub1, pub2);
        assertThat(journalTitles(pub1), contains(RENAMED_JOURNAL));
        assertThat(journalTitles(pub2), contains(RENAMED_JOURNAL));
        // ... but the sibling Issue keeps the old value.  DESIRED: RENAMED_JOURNAL.
        assertThat(journalTitles(issue2), contains(JOURNAL_TITLE));
    }

    // ------------------------------------------------------------------------------------------------
    // (b) deep mode
    // ------------------------------------------------------------------------------------------------

    /**
     * The visited set is keyed only by item id, not by (id, deepMode). A Publication with two Issues as parents
     * (diamond) is reached while cascading down from the Volume: while processing the first Issue's
     * dependents, the Publication shallow-refreshes the other Issue ({@code enhanceWithDependencies(..,false)})
     * and marks it visited. When the Volume loop later reaches that Issue in deep mode it is skipped, so the
     * Issue's own other children are never deep-refreshed.
     *
     * <p>Which Issue is hit first depends on relationship order, so the test asserts that exactly one of the two
     * "only-child" Publications stays stale.</p>
     */
    @Test
    public void testDeepCascadeSkipsDeepVisitOfItemAlreadyVisitedShallowInDiamond() throws Exception {
        buildJournalAndVolume();
        Item issue1 = child("JournalIssue", "Issue 1", "volume", volume, VOLUME_TITLE);
        Item issue2 = child("JournalIssue", "Issue 2", "volume", volume, VOLUME_TITLE);
        Item both = child("Publication", "Both", "issue", issue1, "Issue 1");
        Item only1 = child("Publication", "Only1", "issue", issue1, "Issue 1");
        Item only2 = child("Publication", "Only2", "issue", issue2, "Issue 2");
        promoteAll(issue1, PRIMARY_VOLUME, volume);
        promoteAll(issue2, PRIMARY_VOLUME, volume);
        promoteAll(both, PRIMARY_ISSUE, issue1);
        promoteAll(only1, PRIMARY_ISSUE, issue1);
        promoteAll(only2, PRIMARY_ISSUE, issue2);
        // second parent of "both"
        context.turnOffAuthorisationSystem();
        both = context.reloadEntity(both);
        MetadataValue second = itemService.addMetadata(context, both, "ds-rel-test", "ispartof", "issue", null,
                                                       "Issue 2", issue2.getID().toString(), Choices.CF_ACCEPTED);
        itemService.update(context, both);
        authorityBackedRelationshipService.promoteResolvedAuthority(context, both, second, issue2);
        context.restoreAuthSystemState();
        context.commit();
        enhanceNonDeep(volume, issue1, issue2, both, only1, only2);
        drainQueue();
        assertThat(journalTitles(only1), contains(JOURNAL_TITLE));
        assertThat(journalTitles(only2), contains(JOURNAL_TITLE));

        renameVolumeJournal(RENAMED_JOURNAL);
        enhance(volume, true);

        assertThat(journalTitles(issue1), contains(RENAMED_JOURNAL));
        assertThat(journalTitles(issue2), contains(RENAMED_JOURNAL));
        assertThat(new HashSet<>(journalTitles(both)), equalTo(Set.of(RENAMED_JOURNAL)));
        // DESIRED: both are RENAMED_JOURNAL. Today exactly one of them is still JOURNAL_TITLE (the one whose
        // Issue was visited shallow through "both" before the deep loop reached it).
        long stale = (journalTitles(only1).contains(JOURNAL_TITLE) ? 1 : 0)
            + (journalTitles(only2).contains(JOURNAL_TITLE) ? 1 : 0);
        assertThat(stale, equalTo(1L));
    }

    /**
     * {@code deepMode} is not used by the reconcile step: deep and non-deep both compare current against
     * desired and rewrite nothing when equal. The javadoc ("all derived values are rebuilt from scratch") and
     * the {@code --force} option therefore do not rewrite anything on a consistent hierarchy: the
     * metadata value ids stay the same and the method returns false.
     */
    @Test
    public void testDeepModeAndForceDoNotRewriteConsistentValues() throws Exception {
        buildJournalAndVolume();
        Item issue = child("JournalIssue", "Issue 1", "volume", volume, VOLUME_TITLE);
        Item publication = child("Publication", "Pub 1", "issue", issue, "Issue 1");
        promoteAll(issue, PRIMARY_VOLUME, volume);
        promoteAll(publication, PRIMARY_ISSUE, issue);
        enhanceNonDeep(volume, issue, publication);

        Integer issueId = singleReloaded(issue, ADDITIONAL_JOURNAL_TITLE).getID();
        Integer pubJournalId = singleReloaded(publication, ADDITIONAL_JOURNAL_TITLE).getID();
        Integer pubVolumeId = singleReloaded(publication, ADDITIONAL_VOLUME_TITLE).getID();

        // Same call the script makes with --force (enhance(context, item, true)).
        assertThat(enhance(issue, true), equalTo(false));
        assertThat(enhance(publication, true), equalTo(false));
        assertThat(enhance(volume, true), equalTo(false));

        // DESIRED (if deep/--force is meant to rebuild from scratch): ids change. Today they do not.
        assertThat(singleReloaded(issue, ADDITIONAL_JOURNAL_TITLE).getID(), equalTo(issueId));
        assertThat(singleReloaded(publication, ADDITIONAL_JOURNAL_TITLE).getID(), equalTo(pubJournalId));
        assertThat(singleReloaded(publication, ADDITIONAL_VOLUME_TITLE).getID(), equalTo(pubVolumeId));
    }

    /**
     * The only effect of deepMode at {@code ItemEnhancerService} level besides the cascade: the item is removed
     * from the update queue. Non-deep leaves it queued.
     */
    @Test
    public void testDeepModeRemovesItemFromQueueNonDeepDoesNot() throws Exception {
        buildJournalAndVolume();
        Item issue = child("JournalIssue", "Issue 1", "volume", volume, VOLUME_TITLE);
        Item publication = child("Publication", "Pub 1", "issue", issue, "Issue 1");
        promoteAll(issue, PRIMARY_VOLUME, volume);
        promoteAll(publication, PRIMARY_ISSUE, issue);
        enhanceNonDeep(volume, issue, publication);
        drainQueue();

        queueChildrenOf(issue);
        enhance(publication, false);
        assertThat(drainQueueFrom(issue), equalTo(Set.of(publication.getID())));

        queueChildrenOf(issue);
        enhance(publication, true);
        assertThat(drainQueueFrom(issue), empty());
    }

    /**
     * The "unchanged" check ({@code equivalentToDesired}) compares values as a multiset and ignores the order
     * ({@code place}). If the stored additionals are reordered (here: the "it" value is moved before the
     * default one), neither a non-deep nor a deep enhancement repairs the order.
     */
    @Test
    public void testReorderedAdditionalsAreNeverRepairedNotEvenInDeepMode() throws Exception {
        buildJournalAndVolume();
        context.turnOffAuthorisationSystem();
        itemService.addMetadata(context, context.reloadEntity(volume), "ds-rel-test", "ispartof", "journal",
                                "it", "Giornale IT", journal.getID().toString(), Choices.CF_ACCEPTED);
        itemService.update(context, context.reloadEntity(volume));
        context.restoreAuthSystemState();
        context.commit();

        Item issue = child("JournalIssue", "Issue 1", "volume", volume, VOLUME_TITLE);
        promoteAll(issue, PRIMARY_VOLUME, volume);
        enhanceNonDeep(volume, issue);

        List<MetadataValue> values = itemService.getMetadataByMetadataString(context.reloadEntity(issue),
                                                                             ADDITIONAL_JOURNAL_TITLE);
        assertThat(values, hasSize(2));
        String firstBefore = values.get(0).getValue();
        assertThat(firstBefore, equalTo(JOURNAL_TITLE));

        // Swap the places directly in the DB.
        context.turnOffAuthorisationSystem();
        MetadataValue a = values.get(0);
        MetadataValue b = values.get(1);
        int placeA = a.getPlace();
        int placeB = b.getPlace();
        a.setPlace(placeB);
        b.setPlace(placeA);
        metadataValueService.update(context, a);
        metadataValueService.update(context, b);
        context.restoreAuthSystemState();
        context.commit();
        assertThat(itemService.getMetadataByMetadataString(context.reloadEntity(issue),
                                                           ADDITIONAL_JOURNAL_TITLE).get(0).getValue(),
                   equalTo("Giornale IT"));

        assertThat(enhance(issue, false), equalTo(false));
        assertThat(enhance(issue, true), equalTo(false));

        // DESIRED: the original order is restored (JOURNAL_TITLE first). Today the drifted order is kept.
        List<MetadataValue> after = itemService.getMetadataByMetadataString(context.reloadEntity(issue),
                                                                            ADDITIONAL_JOURNAL_TITLE);
        assertThat(after.get(0).getValue(), equalTo("Giornale IT"));
        assertThat(after.get(1).getValue(), equalTo(JOURNAL_TITLE));
    }

    // ------------------------------------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------------------------------------

    private boolean enhance(Item item, boolean deep) throws Exception {
        context.turnOffAuthorisationSystem();
        boolean result = itemEnhancerService.enhance(context, context.reloadEntity(item), deep);
        context.restoreAuthSystemState();
        context.commit();
        return result;
    }

    private void enhanceNonDeep(Item... items) throws Exception {
        for (Item item : items) {
            enhance(item, false);
        }
    }

    private Set<UUID> drainQueue() {
        Set<UUID> result = new HashSet<>();
        UUID uuid;
        while ((uuid = itemEnhancerService.pollItemToUpdate(context)) != null) {
            result.add(uuid);
        }
        return result;
    }

    private Set<UUID> drainQueueFrom(Item ignored) {
        return drainQueue();
    }

    private void queueChildrenOf(Item parent) throws Exception {
        drainQueue();
        itemEnhancerService.saveAffectedItemsForUpdate(context, parent.getID());
        context.commit();
    }

    private void renameVolumeJournal(String newTitle) throws Exception {
        context.turnOffAuthorisationSystem();
        MetadataValue primary = singleReloaded(context.reloadEntity(volume), PRIMARY_JOURNAL);
        primary.setValue(newTitle);
        metadataValueService.update(context, primary);
        itemService.update(context, context.reloadEntity(volume));
        context.restoreAuthSystemState();
        context.commit();
    }

    private List<String> journalTitles(Item item) throws Exception {
        return itemService.getMetadataByMetadataString(context.reloadEntity(item), ADDITIONAL_JOURNAL_TITLE)
                          .stream().map(MetadataValue::getValue).toList();
    }

    private Item child(String entityType, String title, String qualifier, Item parent, String parentTitle) {
        context.turnOffAuthorisationSystem();
        Item item = ItemBuilder.createItem(context, collection)
                               .withTitle(title)
                               .withEntityType(entityType)
                               .withMetadata("ds-rel-test", "ispartof", qualifier, null, parentTitle,
                                             parent.getID().toString(), Choices.CF_ACCEPTED)
                               .inArchive()
                               .build();
        context.restoreAuthSystemState();
        return item;
    }

    private void promoteAll(Item child, String field, Item parent) throws Exception {
        context.turnOffAuthorisationSystem();
        promote(context.reloadEntity(child), field, parent);
        context.restoreAuthSystemState();
        context.commit();
    }

    private MetadataValue singleReloaded(Item item, String field) {
        List<MetadataValue> values;
        try {
            values = itemService.getMetadataByMetadataString(context.reloadEntity(item), field);
        } catch (java.sql.SQLException e) {
            throw new RuntimeException(e);
        }
        assertThat(values, hasSize(1));
        return values.get(0);
    }

    private Item createPerson(String orcid) {
        return ItemBuilder.createItem(context, collection)
                          .withTitle("person")
                          .withEntityType("Person")
                          .withOrcidIdentifier(orcid)
                          .inArchive()
                          .build();
    }

    private void addAffiliation(Item person, String affiliation) throws Exception {
        itemService.addMetadata(context, person, "person", "affiliation", "name", null, affiliation);
        itemService.update(context, person);
    }

    private void restrictReadToGroup(Item item, Group readers) throws Exception {
        resourcePolicyService.removePolicies(context, item, Constants.READ);
        ResourcePolicyBuilder.createResourcePolicy(context, null, readers)
                             .withAction(Constants.READ)
                             .withDspaceObject(item)
                             .build();
    }

    private Item createPublication(Item person) throws Exception {
        return ItemBuilder.createItem(context, collection)
                          .withTitle("publication")
                          .withEntityType("Publication")
                          .withAuthor("Smith, John", person.getID().toString())
                          .inArchive()
                          .build();
    }

    private Relationship promote(Item publication, Item person) throws Exception {
        MetadataValue author = itemService
            .getMetadata(publication, "dc", "contributor", "author", Item.ANY).get(0);
        return authorityBackedRelationshipService.promoteResolvedAuthority(context, publication, author, person);
    }

    private MetadataValue singleAdditional(Item publication, String field) {
        List<MetadataValue> additionals =
            itemService.getMetadataByMetadataString(publication, field);
        assertThat(additionals, hasSize(1));
        return additionals.get(0);
    }

    private String primaryAuthority(Item publication) {
        return itemService.getMetadata(publication, "dc", "contributor", "author", Item.ANY)
                          .get(0).getAuthority();
    }

}
