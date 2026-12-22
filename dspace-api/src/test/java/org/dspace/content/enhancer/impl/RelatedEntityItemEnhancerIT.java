/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.enhancer.impl;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.util.List;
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
import org.dspace.core.Constants;
import org.dspace.eperson.Group;
import org.dspace.services.ConfigurationService;
import org.dspace.utils.DSpace;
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
 * @author Adamo Fapohunda (adamo.fapohunda at 4science.com)
 */
public class RelatedEntityItemEnhancerIT extends AbstractIntegrationTestWithDatabase {

    private static final String ADDITIONAL_ORCID_FIELD = "additional.identifier.orcid";
    private static final String ADDITIONAL_AFFILIATION_FIELD = "additional.affiliation.name";
    private static final String ORCID = "0000-0002-1825-0097";
    private static final String AFFILIATION = "University of Milan";
    private static final String ORCID_AUTHORITY_CONTROL_KEY = "authority.controlled.person.identifier.orcid";
    private static final int ADMIN_AND_OWNER_SECURITY_LEVEL = 2;

    private ItemService itemService;
    private ItemEnhancerService itemEnhancerService;
    private AuthorityBackedRelationshipService authorityBackedRelationshipService;
    private ResourcePolicyService resourcePolicyService;
    private ConfigurationService configurationService;

    private Collection collection;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();

        DSpace dspace = new DSpace();
        itemService = ContentServiceFactory.getInstance().getItemService();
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
        assertThat(additional.getAuthority(), equalTo(primaryAuthority(publication)));
    }

    @Test
    public void testAuthorityInheritedFromPrimaryWhenDerivedAuthorityIsBlank() throws Exception {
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

        assertThat(additional.getAuthority(), equalTo(person.getID().toString()));
        assertThat(additional.getRelationship().getID(), equalTo(relationship.getID()));
    }

    /**
     * Regression test for a non-hierarchical relationship (the author relationship, which copies the
     * Person ORCID into {@code additional.identifier.orcid}).
     *
     * <p>Questo comportamento e' cambiato con DURACOM-558: prima dell'introduzione della gerarchia
     * Journal-Volume-Issue-Publication, l'authority del valore additional veniva sempre ereditata dal
     * genitore diretto. Ora questo avviene solo se il sourceField non e' authority-controlled. Questo test
     * documenta e blocca eventuali regressioni su configurazioni non gerarchiche esistenti.</p>
     *
     * <ul>
     *   <li>(a) {@code person.identifier.orcid} not authority controlled: the additional value inherits the
     *   authority of the direct parent (the Person UUID), as before.</li>
     *   <li>(b) {@code person.identifier.orcid} authority controlled: the additional value does not inherit
     *   the direct parent authority.</li>
     * </ul>
     */
    @Test
    public void testAuthorityInheritanceAppliesOnlyWhenSourceFieldIsNotAuthorityControlled() throws Exception {
        MetadataAuthorityService metadataAuthorityService =
            ContentAuthorityServiceFactory.getInstance().getMetadataAuthorityService();

        // (a) source field not authority controlled (default): authority inherited from the direct parent
        context.turnOffAuthorisationSystem();
        Item person = createPerson(ORCID);
        Item publication = createPublication(person);
        promote(publication, person);
        context.restoreAuthSystemState();
        context.commit();

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, context.reloadEntity(publication), false);
        context.restoreAuthSystemState();
        context.commit();

        MetadataValue inherited = singleAdditional(context.reloadEntity(publication), ADDITIONAL_ORCID_FIELD);
        assertThat(inherited.getAuthority(), equalTo(person.getID().toString()));

        // (b) source field authority controlled: authority of the direct parent is not inherited
        Object originalOrcidControl = configurationService.getPropertyValue(ORCID_AUTHORITY_CONTROL_KEY);
        try {
            configurationService.setProperty(ORCID_AUTHORITY_CONTROL_KEY, "true");
            metadataAuthorityService.clearCache();

            context.turnOffAuthorisationSystem();
            Item otherPerson = createPerson(ORCID);
            Item otherPublication = createPublication(otherPerson);
            promote(otherPublication, otherPerson);
            context.restoreAuthSystemState();
            context.commit();

            context.turnOffAuthorisationSystem();
            itemEnhancerService.enhance(context, context.reloadEntity(otherPublication), false);
            context.restoreAuthSystemState();
            context.commit();

            MetadataValue notInherited =
                singleAdditional(context.reloadEntity(otherPublication), ADDITIONAL_ORCID_FIELD);
            assertThat(notInherited.getValue(), equalTo(ORCID));
            assertThat(notInherited.getAuthority(), nullValue());
        } finally {
            configurationService.setProperty(ORCID_AUTHORITY_CONTROL_KEY, originalOrcidControl);
            metadataAuthorityService.clearCache();
        }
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
    public void testReEnhancementIsIdempotentPerRelationshipAndTargetField() throws Exception {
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
        Integer firstId = singleAdditional(publication, ADDITIONAL_ORCID_FIELD).getID();

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        List<MetadataValue> additionals =
            itemService.getMetadataByMetadataString(publication, ADDITIONAL_ORCID_FIELD);

        assertThat(additionals, hasSize(1));
        assertThat(additionals.get(0).getID(), equalTo(firstId));
        assertThat(additionals.get(0).getRelationship().getID(), equalTo(relationship.getID()));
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
    public void testRemovingEditorKeepsOnlyAuthorAdditional() throws Exception {
        assertOnlyOtherAdditionalSurvivesRemoval("editor");
    }

    @Test
    public void testRemovingAuthorKeepsOnlyEditorAdditional() throws Exception {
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
    public void testPublicSourceOrcidDerivedOntoTarget() throws Exception {
        context.turnOffAuthorisationSystem();
        Item person = createPerson(ORCID);
        Item publication = createPublication(person);
        promote(publication, person);
        context.restoreAuthSystemState();
        context.commit();

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, context.reloadEntity(publication), false);
        context.restoreAuthSystemState();
        context.commit();

        // persisted and still visible after a fresh reload
        assertThat(singleAdditional(context.reloadEntity(publication), ADDITIONAL_ORCID_FIELD).getValue(),
            equalTo(ORCID));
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
    public void testReEnhancementIsIdempotentWhenSourceValueHasNonDefaultConfidence() throws Exception {
        context.turnOffAuthorisationSystem();
        Item person = createPerson(ORCID);
        addAffiliation(person, AFFILIATION);
        itemService.getMetadataByMetadataString(person, "person.affiliation.name")
                   .forEach(value -> value.setConfidence(Choices.CF_ACCEPTED));
        itemService.update(context, person);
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
        Integer firstId = singleAdditional(publication, ADDITIONAL_AFFILIATION_FIELD).getID();

        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, publication, false);
        context.restoreAuthSystemState();
        context.commit();

        publication = context.reloadEntity(publication);
        assertThat(singleAdditional(publication, ADDITIONAL_AFFILIATION_FIELD).getID(), equalTo(firstId));
    }

    @Test
    public void testReEnhancementConvergesWhenAuthorityAllowedButDerivedAuthorityIsNull() throws Exception {
        MetadataAuthorityService metadataAuthorityService =
            ContentAuthorityServiceFactory.getInstance().getMetadataAuthorityService();
        try {
            // the target field is authority controlled (see setUp) and the source field is too, so the
            // primary authority is not inherited and the source value carries no authority
            configurationService.setProperty("authority.controlled.person.identifier.orcid", "true");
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
            configurationService.setProperty("authority.controlled.person.identifier.orcid", "false");
            metadataAuthorityService.clearCache();
        }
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
