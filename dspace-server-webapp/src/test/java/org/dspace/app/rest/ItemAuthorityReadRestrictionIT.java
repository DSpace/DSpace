/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.EPersonBuilder;
import org.dspace.builder.GroupBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.Collection;
import org.dspace.content.Item;
import org.dspace.content.authority.service.ChoiceAuthorityService;
import org.dspace.core.service.PluginService;
import org.dspace.eperson.EPerson;
import org.dspace.eperson.Group;
import org.dspace.orcid.client.OrcidClient;
import org.dspace.orcid.factory.OrcidServiceFactory;
import org.dspace.orcid.factory.OrcidServiceFactoryImpl;
import org.dspace.services.ConfigurationService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.orcid.jaxb.model.v3.release.search.expanded.ExpandedSearch;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Checks that the item authorities only return the items, and the item metadata, that the current user can read.
 */
public class ItemAuthorityReadRestrictionIT extends AbstractControllerIntegrationTest {

    private static final String AUTHORITY = "AuthorAuthority";

    private static final String ENTRIES = "/api/submission/vocabularies/" + AUTHORITY + "/entries";

    private static final String CHOICE_AUTHORITY_PLUGIN =
        "plugin.named.org.dspace.content.authority.ChoiceAuthority";

    private static final String ENTITY_TYPE = "cris.ItemAuthority." + AUTHORITY + ".entityType";

    private static final String CHOICES_PLUGIN = "choices.plugin.dc.contributor.author";

    @Autowired
    private ConfigurationService configurationService;

    @Autowired
    private PluginService pluginService;

    @Autowired
    private ChoiceAuthorityService choiceAuthorityService;

    @Autowired
    private OrcidClient orcidClient;

    private final OrcidClient orcidClientMock = mock(OrcidClient.class);

    private String[] originalChoiceAuthorities;

    private String originalEntityType;

    private String originalChoicesPlugin;

    private EPerson outsider;
    private Collection collection;
    private Item publicAuthor;
    private Item restrictedAuthor;
    private Item secondPublicAuthor;

    @Before
    public void setup() throws Exception {
        saveOriginalConfiguration();
        choiceAuthorityService.getChoiceAuthoritiesNames();
        ((OrcidServiceFactoryImpl) OrcidServiceFactory.getInstance()).setOrcidClient(orcidClientMock);
        when(orcidClientMock.expandedSearch(any(), anyInt(), anyInt())).thenReturn(new ExpandedSearch());

        configurationService.setProperty(CHOICE_AUTHORITY_PLUGIN,
            new String[] {"org.dspace.content.authority.ItemAuthority = " + AUTHORITY});
        configurationService.setProperty(ENTITY_TYPE, "Person");
        configurationService.setProperty(CHOICES_PLUGIN, AUTHORITY);
        clearCaches();

        context.turnOffAuthorisationSystem();
        outsider = EPersonBuilder.createEPerson(context)
            .withEmail("outsider@example.com")
            .withPassword(password)
            .build();
        Group readers = GroupBuilder.createGroup(context).withName("Readers").addMember(eperson).build();

        parentCommunity = CommunityBuilder.createCommunity(context).build();
        collection = CollectionBuilder.createCollection(context, parentCommunity).withName("Authors").build();

        publicAuthor = ItemBuilder.createItem(context, collection)
            .withTitle("Public author")
            .withEntityType("Person")
            .withPersonMainAffiliation("Public org")
            .build();
        restrictedAuthor = ItemBuilder.createItem(context, collection)
            .withTitle("Restricted author")
            .withEntityType("Person")
            .withReaderGroup(readers)
            .build();
        secondPublicAuthor = ItemBuilder.createItem(context, collection)
            .withTitle("Second public author")
            .withEntityType("Person")
            .build();
        context.restoreAuthSystemState();
    }

    @After
    public void after() throws Exception {
        ((OrcidServiceFactoryImpl) OrcidServiceFactory.getInstance()).setOrcidClient(orcidClient);
        configurationService.setProperty(CHOICE_AUTHORITY_PLUGIN, originalChoiceAuthorities);
        configurationService.setProperty(ENTITY_TYPE, originalEntityType);
        configurationService.setProperty(CHOICES_PLUGIN, originalChoicesPlugin);
        clearCaches();
    }

    @Test
    public void groupMemberSeesRestrictedItems() throws Exception {
        getClient(getAuthToken(eperson.getEmail(), password)).perform(get(ENTRIES).param("filter", "author"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.entries[*].authority", containsInAnyOrder(
                publicAuthor.getID().toString(), restrictedAuthor.getID().toString(),
                secondPublicAuthor.getID().toString())));
    }

    @Test
    public void outsiderDoesNotSeeRestrictedItems() throws Exception {
        getClient(getAuthToken(outsider.getEmail(), password)).perform(get(ENTRIES).param("filter", "author"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.entries[*].authority", containsInAnyOrder(
                publicAuthor.getID().toString(), secondPublicAuthor.getID().toString())));
    }

    @Test
    public void adminSeesAllItems() throws Exception {
        getClient(getAuthToken(admin.getEmail(), password)).perform(get(ENTRIES).param("filter", "author"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.entries[*].authority", containsInAnyOrder(
                publicAuthor.getID().toString(), restrictedAuthor.getID().toString(),
                secondPublicAuthor.getID().toString())));
    }

    @Test
    public void multiAuthorityDoesNotReturnRestrictedItems() throws Exception {
        configurationService.setProperty(CHOICE_AUTHORITY_PLUGIN,
            new String[] {"org.dspace.content.authority.ItemMultiAuthority = " + AUTHORITY});
        clearCaches();

        getClient(getAuthToken(outsider.getEmail(), password)).perform(get(ENTRIES).param("filter", "author"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.entries[*].authority", hasItem(publicAuthor.getID().toString())))
            .andExpect(jsonPath("$._embedded.entries[*].authority",
                not(hasItem(restrictedAuthor.getID().toString()))));
    }

    private void saveOriginalConfiguration() {
        originalChoiceAuthorities = configurationService.getArrayProperty(CHOICE_AUTHORITY_PLUGIN);
        originalEntityType = configurationService.getProperty(ENTITY_TYPE);
        originalChoicesPlugin = configurationService.getProperty(CHOICES_PLUGIN);
    }

    private void clearCaches() throws Exception {
        pluginService.clearNamedPluginClasses();
        choiceAuthorityService.clearCache();
    }
}
