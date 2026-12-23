/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.dspace.content.authority.Choices.CF_ACCEPTED;
import static org.dspace.content.authority.Choices.CF_UNSET;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import jakarta.ws.rs.core.MediaType;
import org.dspace.app.rest.model.patch.AddOperation;
import org.dspace.app.rest.model.patch.Operation;
import org.dspace.app.rest.repository.SubmissionFormRestRepository;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.builder.WorkspaceItemBuilder;
import org.dspace.content.Collection;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.Relationship;
import org.dspace.content.WorkspaceItem;
import org.dspace.content.authority.DCInputAuthority;
import org.dspace.content.authority.service.ChoiceAuthorityService;
import org.dspace.content.authority.service.MetadataAuthorityService;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.RelationshipService;
import org.dspace.core.service.PluginService;
import org.dspace.services.ConfigurationService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Verifies the authority-based fields used by the default unified relationship submission forms.
 * Uses the default authority and relationship configurations, with dedicated submission fixtures
 * so that tests for the legacy relationship model remain unaffected.
 */
public class UnifiedRelationshipSubmissionIT extends AbstractControllerIntegrationTest {

    private static final String ORCID = "0000-0002-1825-0097";
    private static final String AFFILIATION = "Test Research Institute";
    private static final String ROR = "https://ror.org/03yrm5c26";
    private static final String ISSN = "1234-5679";
    private static final String PLAIN_AUTHOR = "Wilson, James";
    private static final String AUTHOR_FIELD = "dc.contributor.author";
    private static final String AUTHOR_CONFIG = "authority:dc.contributor.author";

    @Autowired
    private ConfigurationService configurationService;
    @Autowired
    private ChoiceAuthorityService choiceAuthorityService;
    @Autowired
    private MetadataAuthorityService metadataAuthorityService;
    @Autowired
    private PluginService pluginService;
    @Autowired
    private SubmissionFormRestRepository submissionFormRestRepository;

    private ItemService itemService;
    private RelationshipService relationshipService;
    private String token;

    @Before
    public void setupUnifiedSubmission() throws Exception {
        // The shared test local.cfg enables virtual metadata for the legacy regression tests.
        configurationService.setProperty("relationship.enable-virtual-metadata", false);
        refreshAuthorityConfiguration();

        itemService = ContentServiceFactory.getInstance().getItemService();
        relationshipService = ContentServiceFactory.getInstance().getRelationshipService();

        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).withName("Unified submissions").build();
        context.restoreAuthSystemState();
        token = getAuthToken(eperson.getEmail(), password);
    }

    @After
    @Override
    public void destroy() throws Exception {
        try {
            super.destroy();
        } finally {
            // Configuration defaults are restored by the superclass; discard cached test settings as well.
            refreshAuthorityConfiguration();
        }
    }

    @Test
    public void testUnifiedSubmissionFormDefinitions() throws Exception {
        assertFormField("publicationStep", 0, "Author", AUTHOR_FIELD, "AuthorAuthority",
                        "lookup", true, false, false);
        assertFormField("publicationStep", 1, "Research Data", "dc.relation.product", "DatasetAuthority",
                        "lookup", true, false, false);
        assertFormField("datasetStep", 0, "Author", AUTHOR_FIELD, "AuthorAuthority",
                        "lookup", true, false, false);
        assertFormField("datasetStep", 1, "Publications", "dc.relation.publication", "PublicationAuthority",
                        "onebox", true, false, false);
        assertFormField("personStep", 0, "Publication", "person.relation.publication", "PublicationAuthority",
                        "lookup", false, false, true);
        assertFormField("projectStep", 0, "Investigator", "project.investigator", "PersonAuthority",
                        "onebox", true, false, false);
        assertFormField("projectStep", 1, "Organization", "dc.contributor.other", "OrgUnitAuthority",
                        "onebox", false, false, false);
        assertFormField("journalVolumeStep", 0, "Journal", "journal.title", "JournalAuthority",
                        "lookup", false, false, true);
        assertFormField("journalIssueStep", 0, "Journal Volume", "journalvolume.identifier.name",
                        "JournalVolumeAuthority", "lookup", false, false, true);
        assertFormField("openairePublicationPageoneForm", 0, "Author", AUTHOR_FIELD, "AuthorAuthority",
                        null, true, true, false);
        assertFormField("openairePublicationPagetwoForm", 0, "Funding", "dc.relation.project",
                        "ProjectAuthority", "onebox", true, false, false);
        assertFormField("openaireProjectForm", 0, "Funding Agency", "project.funder.name",
                        "FundingAgencyAuthority", "lookup", false, true, false);

        // External source configuration has moved from the legacy form field to the authority vocabulary.
        getClient(token).perform(get("/api/submission/vocabularies/AuthorAuthority"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.entity", is("Person")))
                        .andExpect(jsonPath("$.externalSource['dc.contributor.author']", is("orcid")));

        assertThat(configurationService.getBooleanProperty("authority.required.project.funder.name"), is(true));
    }

    @Test
    public void testPublicationAndDatasetSubmission() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection publicationCollection = createCollection("unified-publication", "Publication");
        Collection datasetCollection = createCollection("unified-dataset", "Dataset");
        Collection personCollection = createCollection("unified-person", "Person");
        Item person = createPerson(personCollection);
        Item existingDataset = ItemBuilder.createItem(context, datasetCollection)
                                          .withTitle("Unified Lookup Dataset").build();
        context.restoreAuthSystemState();

        assertLookup("AuthorAuthority", AUTHOR_FIELD, publicationCollection, "Unified Lookup", person);
        assertLookup("DatasetAuthority", "dc.relation.product", publicationCollection, "Unified Lookup",
                     existingDataset);

        WorkspaceItem workspace = createWorkspace(publicationCollection, "Publication", "Unified Test Publication");
        addMetadata(workspace, "publicationStep", AUTHOR_FIELD,
                    List.of(selected(person), plain(PLAIN_AUTHOR)));
        addMetadata(workspace, "publicationStep", "dc.relation.product", List.of(selected(existingDataset)));

        Item publication = archive(workspace);
        assertThat(relationshipService.findByItem(context, publication), hasSize(2));
        Relationship author = assertRelationship(publication, AUTHOR_FIELD, person, AUTHOR_CONFIG, false);
        assertPersonMetadata(publication, author);
        assertPlainMetadata(publication, AUTHOR_FIELD, PLAIN_AUTHOR);
        Relationship dataset = assertRelationship(publication, "dc.relation.product", existingDataset,
                                                  "publication-dataset", false);
        assertGenerated(publication, "dc.relation.isbasedon", singleMetadata(existingDataset, "dc.identifier.uri"),
                        dataset);

        // Submit the opposite endpoint using the same relationship configuration.
        assertLookup("PublicationAuthority", "dc.relation.publication", datasetCollection,
                     "Unified Test Publication", publication);
        workspace = createWorkspace(datasetCollection, "Dataset", "Unified Test Dataset");
        addMetadata(workspace, "datasetStep", AUTHOR_FIELD, List.of(selected(person)));
        addMetadata(workspace, "datasetStep", "dc.relation.publication", List.of(selected(publication)));

        Item newDataset = archive(workspace);
        assertThat(relationshipService.findByItem(context, newDataset), hasSize(2));
        Relationship datasetAuthor = assertRelationship(newDataset, AUTHOR_FIELD, person, "dataset-author", false);
        assertPersonMetadata(newDataset, datasetAuthor);
        Relationship relatedPublication = assertRelationship(newDataset, "dc.relation.publication",
                                                             publication, "publication-dataset", true);
        assertGenerated(newDataset, "dc.relation.isreferencedby", singleMetadata(publication, "dc.identifier.uri"),
                        relatedPublication);
    }

    @Test
    public void testPersonSubmissionWithPublication() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection publicationCollection = createCollection("unified-publication", "Publication");
        Collection personCollection = createCollection("unified-person", "Person");
        Item publication = ItemBuilder.createItem(context, publicationCollection)
                                      .withTitle("Unified Test Publication").build();
        context.restoreAuthSystemState();

        assertLookup("PublicationAuthority", "person.relation.publication", personCollection,
                     "Unified Test Publication", publication);
        WorkspaceItem workspace = createWorkspace(personCollection, "Person", "Unified Test Person");
        addMetadata(workspace, "personStep", "person.relation.publication", List.of(selected(publication)));

        Item person = archive(workspace);
        assertThat(relationshipService.findByItem(context, person), hasSize(1));
        assertRelationship(person, "person.relation.publication", publication, AUTHOR_CONFIG, true);
    }

    @Test
    public void testProjectSubmission() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection projectCollection = createCollection("unified-project", "Project");
        Collection personCollection = createCollection("unified-person", "Person");
        Collection orgCollection = CollectionBuilder.createCollection(context, parentCommunity)
                                                    .withName("Organizations").withEntityType("OrgUnit").build();
        Item investigator = createPerson(personCollection);
        Item organization = ItemBuilder.createItem(context, orgCollection)
                                       .withTitle("Unified Lookup Organization").build();
        context.restoreAuthSystemState();

        assertLookup("PersonAuthority", "project.investigator", projectCollection, "Unified Lookup", investigator);
        assertLookup("OrgUnitAuthority", "dc.contributor.other", projectCollection, "Unified Lookup", organization);

        WorkspaceItem workspace = createWorkspace(projectCollection, "Project", "Unified Test Project");
        addMetadata(workspace, "projectStep", "project.investigator", List.of(selected(investigator)));
        addMetadata(workspace, "projectStep", "dc.contributor.other", List.of(selected(organization)));

        Item project = archive(workspace);
        assertThat(relationshipService.findByItem(context, project), hasSize(2));
        assertRelationship(project, "project.investigator", investigator, "authority:project.investigator", false);
        assertRelationship(project, "dc.contributor.other", organization, "authority:dc.contributor.other", false);
    }

    @Test
    public void testJournalVolumeAndIssueSubmission() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection journalCollection = CollectionBuilder.createCollection(context, parentCommunity)
                                                        .withName("Journals").withEntityType("Journal").build();
        Collection volumeCollection = createCollection("unified-journal-volume", "JournalVolume");
        Collection issueCollection = createCollection("unified-journal-issue", "JournalIssue");
        Item journal = ItemBuilder.createItem(context, journalCollection)
                                  .withTitle("Unified Lookup Journal")
                                  .withMetadata("creativeworkseries", "issn", null, null, ISSN, null, CF_UNSET)
                                  .build();
        context.restoreAuthSystemState();

        assertLookup("JournalAuthority", "journal.title", volumeCollection, "Unified Lookup", journal);
        WorkspaceItem workspace = createWorkspace(volumeCollection, "JournalVolume", "Unified Lookup Volume");
        addMetadata(workspace, "journalVolumeStep", "journal.title", List.of(selected(journal)));
        addMetadata(workspace, "journalVolumeStep", "publicationvolume.volumeNumber", List.of(plain("11")));

        Item volume = archive(workspace);
        assertThat(relationshipService.findByItem(context, volume), hasSize(1));
        Relationship journalRelationship = assertRelationship(volume, "journal.title", journal,
                                                              "authority:journal.title", false);
        assertGenerated(volume, "creativeworkseries.issn", ISSN, journalRelationship);

        assertLookup("JournalVolumeAuthority", "journalvolume.identifier.name", issueCollection, "Unified Lookup",
                     volume);
        workspace = createWorkspace(issueCollection, "JournalIssue", "Unified Test Issue");
        addMetadata(workspace, "journalIssueStep", "journalvolume.identifier.name", List.of(selected(volume)));

        Item issue = archive(workspace);
        assertThat(relationshipService.findByItem(context, issue), hasSize(1));
        Relationship volumeRelationship = assertRelationship(issue, "journalvolume.identifier.name", volume,
                                                             "authority:journalvolume.identifier.name", false);
        assertGenerated(issue, "publicationvolume.volumeNumber", "11", volumeRelationship);
    }

    @Test
    public void testOpenaireAuthorAndFundingSubmission() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection publicationCollection = createCollection("unified-openaire-publication", "Publication");
        Collection projectCollection = createCollection("unified-openaire-project", "Project");
        Collection personCollection = createCollection("unified-person", "Person");
        Collection orgCollection = CollectionBuilder.createCollection(context, parentCommunity)
                                                    .withName("Organizations").withEntityType("OrgUnit").build();
        Item person = createPerson(personCollection);
        Item funder = ItemBuilder.createItem(context, orgCollection)
                                 .withTitle("Unified Lookup Funder").withType("FundingOrganization")
                                 .withMetadata("organization", "identifier", "ror", null, ROR, null, CF_UNSET)
                                 .build();
        Item nonFunder = ItemBuilder.createItem(context, orgCollection)
                                    .withTitle("Unified Lookup Non-funding Organization")
                                    .withType("Company").build();
        context.restoreAuthSystemState();

        // An organization of another type must not appear in the Funding Agency lookup.
        assertLookup("FundingAgencyAuthority", "project.funder.name", projectCollection, "Unified Lookup", funder);
        WorkspaceItem workspace = createWorkspace(projectCollection, "Project", "Unified Lookup Project");
        getClient(token).perform(post("/api/workflow/workflowitems")
                                     .content("/api/submission/workspaceitems/" + workspace.getID())
                                     .contentType(textUriContentType))
                        .andExpect(status().isUnprocessableEntity());
        addMetadata(workspace, "openaireProjectForm", "project.funder.name", List.of(selected(funder)));

        Item project = archive(workspace);
        assertThat(relationshipService.findByItem(context, project), hasSize(1));
        assertRelationship(project, "project.funder.name", funder, "authority:project.funder.name", false);

        assertLookup("ProjectAuthority", "dc.relation.project", publicationCollection, "Unified Lookup", project);

        // Both Person and OrgUnit are valid author targets (unlike the investigator authority).
        assertLookup("AuthorAuthority", AUTHOR_FIELD, publicationCollection, "Unified Lookup",
                     person, funder, nonFunder);

        workspace = createWorkspace(publicationCollection, "Publication", "Unified Test OpenAIRE Publication");
        addMetadata(workspace, "openairePublicationPageoneForm", AUTHOR_FIELD,
                    List.of(selected(person), selected(funder), plain(PLAIN_AUTHOR)));
        addMetadata(workspace, "openairePublicationPagetwoForm", "dc.relation.project",
                    List.of(selected(project)));

        Item publication = archive(workspace);
        assertThat(relationshipService.findByItem(context, publication), hasSize(3));
        Relationship personAuthor = assertRelationship(publication, AUTHOR_FIELD, person, AUTHOR_CONFIG, false);
        Relationship orgAuthor = assertRelationship(publication, AUTHOR_FIELD, funder, AUTHOR_CONFIG, false);
        assertPersonMetadata(publication, personAuthor);
        assertGenerated(publication, "organization.identifier.ror", ROR, orgAuthor);
        assertGenerated(publication, "dspace.relatedentity.type", "OrgUnit", orgAuthor);
        assertRelationship(publication, "dc.relation.project", project, "authority:dc.relation.project", false);
        assertPlainMetadata(publication, AUTHOR_FIELD, PLAIN_AUTHOR);
    }

    /**
     * The authority-controlled field is returned as a regular metadata field, not a legacy relation field.
     */
    private void assertFormField(String form, int row, String label, String field, String authority,
                                 String inputType, boolean repeatable, boolean mandatory, boolean closed)
        throws Exception {
        String path = "$.rows[" + row + "].fields[0]";
        ResultActions result = getClient(token).perform(get("/api/config/submissionforms/" + form))
                                               .andExpect(status().isOk())
                                               .andExpect(jsonPath(path + ".label", is(label)))
                                               .andExpect(jsonPath(path + ".repeatable", is(repeatable)))
                                               .andExpect(jsonPath(path + ".mandatory", is(mandatory)))
                                               .andExpect(jsonPath(path + ".selectableMetadata", hasSize(1)))
                                               .andExpect(jsonPath(path + ".selectableMetadata[0].metadata",
                                                                   is(field)))
                                               .andExpect(jsonPath(path + ".selectableMetadata[0].controlledVocabulary",
                                                                   is(authority)))
                                               .andExpect(jsonPath(path + ".selectableMetadata[0].closed", is(closed)))
                                               .andExpect(jsonPath(path + ".selectableRelationship").doesNotExist());
        if (inputType != null) {
            result.andExpect(jsonPath(path + ".input.type", is(inputType)));
        } else {
            // The OpenAIRE author field uses the name input rather than onebox.
            result.andExpect(jsonPath(path + ".input.type", anyOf(is("lookup"), is("lookup-name"))));
        }
    }

    private void assertLookup(String authority, String field, Collection collection, String filter, Item... targets)
        throws Exception {
        String[] expected = Arrays.stream(targets).map(item -> item.getID().toString()).toArray(String[]::new);
        getClient(token).perform(get("/api/submission/vocabularies/" + authority + "/entries")
                                     .param("metadata", field)
                                     .param("collection", collection.getID().toString())
                                     .param("filter", filter))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$._embedded.entries[*].authority", containsInAnyOrder(expected)));
    }

    private Collection createCollection(String name, String entityType) throws Exception {
        return CollectionBuilder.createCollection(context, parentCommunity, "123456789/" + name)
                                .withName(name).withEntityType(entityType).withSubmitterGroup(eperson).build();
    }

    private Item createPerson(Collection collection) throws Exception {
        return ItemBuilder.createItem(context, collection).withTitle("Unified Lookup Person")
                          .withOrcidIdentifier(ORCID).withPersonMainAffiliation(AFFILIATION).build();
    }

    private WorkspaceItem createWorkspace(Collection collection, String entityType, String title) throws Exception {
        context.turnOffAuthorisationSystem();
        try {
            return WorkspaceItemBuilder.createWorkspaceItem(context, collection)
                                       .withSubmitter(eperson).withEntityType(entityType).withTitle(title).build();
        } finally {
            context.restoreAuthSystemState();
        }
    }

    private Map<String, Object> selected(Item target) {
        return Map.of("value", target.getName(), "display", target.getName(),
                      "authority", target.getID().toString(), "confidence", CF_ACCEPTED);
    }

    private Map<String, Object> plain(String value) {
        return Map.of("value", value);
    }

    /**
     * PATCH the submission metadata through REST and assert its transient, unlinked state in the database.
     */
    private void addMetadata(WorkspaceItem workspace, String section, String field, List<Map<String, Object>> values)
        throws Exception {
        List<Operation> operations = List.of(new AddOperation("/sections/" + section + "/" + field, values));
        String path = "$.sections." + section + "['" + field + "']";
        String[] expectedValues = values.stream().map(value -> (String) value.get("value")).toArray(String[]::new);
        getClient(token).perform(patch("/api/submission/workspaceitems/" + workspace.getID())
                                     .content(getPatchContent(operations))
                                     .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath(path, hasSize(values.size())))
                        .andExpect(jsonPath(path + "[*].value", containsInAnyOrder(expectedValues)));

        Item item = context.reloadEntity(workspace.getItem());
        assertThat(item.isArchived(), is(false));
        assertThat(relationshipService.findByItem(context, item), hasSize(0));
        assertThat(itemService.getMetadataByMetadataString(item, field), hasSize(values.size()));
        for (Map<String, Object> expected : values) {
            MetadataValue actual = metadataValue(item, field, (String) expected.get("value"));
            assertThat(actual.getAuthority(), is((String) expected.get("authority")));
            assertThat(actual.getRelationship(), nullValue());
            if (expected.containsKey("authority")) {
                assertThat(actual.getConfidence(), is(CF_ACCEPTED));
            }
        }
    }

    private Item archive(WorkspaceItem workspace) throws Exception {
        Item item = workspace.getItem();
        getClient(token).perform(post("/api/workflow/workflowitems")
                                     .content("/api/submission/workspaceitems/" + workspace.getID())
                                     .contentType(textUriContentType))
                        .andExpect(status().isCreated());
        getClient(token).perform(get("/api/core/items/" + item.getID()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.inArchive", is(true)));
        return context.reloadEntity(item);
    }

    /**
     * Verify the persisted configuration-backed relationship and its primary metadata association.
     */
    private Relationship assertRelationship(Item owner, String field, Item target, String key, boolean reverse)
        throws Exception {
        MetadataValue primary = metadataValue(owner, field, target.getName());
        assertThat(primary.getAuthority(), is(target.getID().toString()));
        assertThat(primary.getConfidence(), is(CF_ACCEPTED));
        Relationship relationship = primary.getRelationship();
        assertThat(relationship, notNullValue());
        assertThat(relationship.getRelationshipType(), nullValue());
        assertThat(relationship.getRelationshipConfigKey(), is(key));
        assertThat(relationship.getLeftItem().getID(), is((reverse ? target : owner).getID()));
        assertThat(relationship.getRightItem().getID(), is((reverse ? owner : target).getID()));
        return relationship;
    }

    private void assertPersonMetadata(Item item, Relationship relationship) {
        assertGenerated(item, "additional.identifier.orcid", ORCID, relationship);
        assertGenerated(item, "additional.affiliation.name", AFFILIATION, relationship);
        assertGenerated(item, "dspace.relatedentity.type", "Person", relationship);
    }

    private void assertGenerated(Item item, String field, String value, Relationship relationship) {
        MetadataValue metadata = metadataValue(item, field, value);
        assertThat(metadata.getAuthority(), nullValue());
        assertThat(metadata.getConfidence(), is(CF_UNSET));
        assertThat(metadata.getRelationship(), notNullValue());
        assertThat(metadata.getRelationship().getID(), is(relationship.getID()));
    }

    private void assertPlainMetadata(Item item, String field, String value) {
        MetadataValue metadata = metadataValue(item, field, value);
        assertThat(metadata.getAuthority(), nullValue());
        assertThat(metadata.getRelationship(), nullValue());
    }

    private MetadataValue metadataValue(Item item, String field, String value) {
        List<MetadataValue> matching = itemService.getMetadataByMetadataString(item, field).stream()
                                                  .filter(metadata -> value.equals(metadata.getValue())).toList();
        assertThat(field + ": " + value, matching, hasSize(1));
        return matching.get(0);
    }

    private String singleMetadata(Item item, String field) {
        List<MetadataValue> values = itemService.getMetadataByMetadataString(item, field);
        assertThat(field, values, hasSize(1));
        return values.get(0).getValue();
    }

    private void refreshAuthorityConfiguration() throws Exception {
        choiceAuthorityService.getChoiceAuthoritiesNames();
        DCInputAuthority.reset();
        pluginService.clearNamedPluginClasses();
        choiceAuthorityService.clearCache();
        metadataAuthorityService.clearCache();
        submissionFormRestRepository.reload();
    }
}
