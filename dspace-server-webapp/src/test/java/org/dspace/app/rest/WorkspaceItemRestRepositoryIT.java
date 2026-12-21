/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static com.jayway.jsonpath.JsonPath.read;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.hasJsonPath;
import static org.dspace.app.matcher.ResourcePolicyMatcher.matches;
import static org.dspace.app.rest.matcher.MetadataMatcher.matchMetadata;
import static org.dspace.app.rest.matcher.MetadataMatcher.matchMetadataDoesNotExist;
import static org.dspace.app.rest.matcher.SupervisionOrderMatcher.matchSuperVisionOrder;
import static org.dspace.authorize.ResourcePolicy.TYPE_CUSTOM;
import static org.dspace.authorize.ResourcePolicy.TYPE_SUBMISSION;
import static org.dspace.content.BitstreamLinkingServiceImpl.BITSTREAM;
import static org.dspace.content.BitstreamLinkingServiceImpl.DSPACE;
import static org.dspace.content.BitstreamLinkingServiceImpl.IS_REPLACED_BY;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.springframework.data.rest.webmvc.RestMediaTypes.TEXT_URI_LIST_VALUE;
import static org.springframework.http.MediaType.parseMediaType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.matchers.JsonPathMatchers;
import jakarta.ws.rs.core.MediaType;
import org.apache.commons.codec.CharEncoding;
import org.apache.commons.io.IOUtils;
import org.dspace.app.ldn.NotifyServiceEntity;
import org.dspace.app.rest.converter.ItemConverter;
import org.dspace.app.rest.matcher.CollectionMatcher;
import org.dspace.app.rest.matcher.ItemMatcher;
import org.dspace.app.rest.matcher.MetadataMatcher;
import org.dspace.app.rest.matcher.ResourcePolicyMatcher;
import org.dspace.app.rest.matcher.WorkspaceItemMatcher;
import org.dspace.app.rest.model.ItemRest;
import org.dspace.app.rest.model.patch.AddOperation;
import org.dspace.app.rest.model.patch.Operation;
import org.dspace.app.rest.model.patch.RemoveOperation;
import org.dspace.app.rest.model.patch.ReplaceOperation;
import org.dspace.app.rest.projection.Projection;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.app.rest.utils.Utils;
import org.dspace.authorize.ResourcePolicy;
import org.dspace.authorize.factory.AuthorizeServiceFactory;
import org.dspace.authorize.service.AuthorizeService;
import org.dspace.authorize.service.ResourcePolicyService;
import org.dspace.builder.BitstreamBuilder;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.EPersonBuilder;
import org.dspace.builder.EntityTypeBuilder;
import org.dspace.builder.GroupBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.builder.NotifyServiceBuilder;
import org.dspace.builder.NotifyServiceInboundPatternBuilder;
import org.dspace.builder.RelationshipBuilder;
import org.dspace.builder.RelationshipTypeBuilder;
import org.dspace.builder.ResourcePolicyBuilder;
import org.dspace.builder.SupervisionOrderBuilder;
import org.dspace.builder.WorkspaceItemBuilder;
import org.dspace.content.Bitstream;
import org.dspace.content.Bundle;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.EntityType;
import org.dspace.content.Item;
import org.dspace.content.MetadataFieldName;
import org.dspace.content.MetadataValue;
import org.dspace.content.Relationship;
import org.dspace.content.RelationshipType;
import org.dspace.content.WorkspaceItem;
import org.dspace.content.authority.Choices;
import org.dspace.content.authority.service.ChoiceAuthorityService;
import org.dspace.content.authority.service.MetadataAuthorityService;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.BitstreamService;
import org.dspace.content.service.CollectionService;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.RelationshipService;
import org.dspace.content.service.WorkspaceItemService;
import org.dspace.core.Constants;
import org.dspace.core.service.PluginService;
import org.dspace.eperson.EPerson;
import org.dspace.eperson.Group;
import org.dspace.eperson.factory.EPersonServiceFactory;
import org.dspace.eperson.service.GroupService;
import org.dspace.services.ConfigurationService;
import org.dspace.supervision.SupervisionOrder;
import org.dspace.validation.CclicenseValidator;
import org.dspace.validation.LicenseValidator;
import org.hamcrest.Matchers;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Test suite for the WorkspaceItem endpoint
 * @author Andrea Bollini (andrea.bollini at 4science.it)
 *
 */
public class WorkspaceItemRestRepositoryIT extends AbstractControllerIntegrationTest {

    public static final String LICENSE_ERROR_MESSAGE_PATH =
        "$.errors[?(@.message=='" + LicenseValidator.ERROR_VALIDATION_LICENSEREQUIRED + "')]";
    public static final String CCLICENSE_ERROR_MESSAGE_PATH =
        "$.errors[?(@.message=='" + CclicenseValidator.ERROR_VALIDATION_CCLICENSEREQUIRED + "')]";
    @Autowired
    private CollectionService cs;
    @Autowired
    private ItemService itemService;
    @Autowired
    private ConfigurationService configurationService;
    @Autowired
    private WorkspaceItemService workspaceItemService;
    @Autowired
    private AuthorizeService authorizeService;
    @Autowired
    private PluginService pluginService;
    @Autowired
    private ChoiceAuthorityService choiceAuthorityService;
    @Autowired
    private MetadataAuthorityService metadataAuthorityService;
    @Autowired
    private ItemConverter itemConverter;
    @Autowired
    private Utils utils;

    @Autowired
    private ObjectMapper mapper;

    private GroupService groupService;

    private BitstreamService bitstreamService;

    private ResourcePolicyService resourcePolicyService;

    private Group embargoedGroups;
    private Group embargoedGroup1;
    private Group embargoedGroup2;
    private Group anonymousGroup;
    private Group adminGroup;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        choiceAuthorityService.getChoiceAuthoritiesNames(); // initialize the ChoiceAuthorityService
        context.turnOffAuthorisationSystem();
        this.groupService = EPersonServiceFactory.getInstance().getGroupService();
        this.bitstreamService = ContentServiceFactory.getInstance().getBitstreamService();
        this.resourcePolicyService = AuthorizeServiceFactory.getInstance().getResourcePolicyService();

        embargoedGroups = GroupBuilder.createGroup(context)
                .withName("Embargoed Groups")
                .build();

        embargoedGroup1 = GroupBuilder.createGroup(context)
                .withName("Embargoed Group 1")
                .withParent(embargoedGroups)
                .build();

        embargoedGroup2 = GroupBuilder.createGroup(context)
                .withName("Embargoed Group 2")
                .withParent(embargoedGroups)
                .build();

        anonymousGroup = EPersonServiceFactory.getInstance().getGroupService().findByName(context, Group.ANONYMOUS);
        adminGroup = EPersonServiceFactory.getInstance().getGroupService().findByName(context, Group.ADMIN);

        context.restoreAuthSystemState();
    }

    @Test
    /**
     * All the workspaceitem should be returned regardless of the collection where they were created
     *
     * @throws Exception
     */
    public void findAllTest() throws Exception {
        context.setCurrentUser(admin);

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();
        Collection col2 = CollectionBuilder.createCollection(context, child1).withName("Collection 2").build();


        //2. Three workspace items in two different collections
        WorkspaceItem workspaceItem1 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                      .withTitle("Workspace Item 1")
                                      .withIssueDate("2017-10-17")
                                      .build();

        WorkspaceItem workspaceItem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
                                      .withTitle("Workspace Item 2")
                                      .withIssueDate("2016-02-13")
                                      .build();

        WorkspaceItem workspaceItem3 = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
                                      .withTitle("Workspace Item 3")
                                      .withIssueDate("2016-02-13")
                                      .build();

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);

        getClient(token).perform(get("/api/submission/workspaceitems"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$._embedded.workspaceitems", Matchers.containsInAnyOrder(
                        WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem1, "Workspace Item 1",
                                "2017-10-17"),
                        WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem2, "Workspace Item 2",
                                "2016-02-13"),
                        WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem3, "Workspace Item 3",
                                "2016-02-13"))))
                   .andExpect(jsonPath("$._links.self.href", Matchers.containsString("/api/submission/workspaceitems")))
                   .andExpect(jsonPath("$.page.size", is(20)))
                   .andExpect(jsonPath("$.page.totalElements", is(3)));
    }

    @Test
    public void findAllUnAuthenticatedTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();
        Collection col2 = CollectionBuilder.createCollection(context, child1).withName("Collection 2").build();

        WorkspaceItem workspaceItem1 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2020-11-13")
                .build();

        WorkspaceItem workspaceItem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
                .withTitle("Workspace Item 2")
                .withIssueDate("2019-09-13")
                .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/submission/workspaceitems"))
                   .andExpect(status().isUnauthorized());
    }

    @Test
    public void findAllForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson eperson1 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson1@mail.com")
                .withPassword("qwerty01")
                .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        Collection col2 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 2")
                .build();

        context.setCurrentUser(eperson1);
        WorkspaceItem workspaceItem1 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2019-01-13")
                .build();

        WorkspaceItem workspaceItem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
                .withTitle("Workspace Item 2")
                .withIssueDate("2018-09-20")
                .build();

        context.restoreAuthSystemState();

        String authTokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(authTokenAdmin).perform(get("/api/submission/workspaceitems"))
                 .andExpect(status().isOk())
                 .andExpect(jsonPath("$._embedded.workspaceitems", Matchers.containsInAnyOrder(
                   WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem1, "Workspace Item 1",
                        "2019-01-13"),
                   WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem2, "Workspace Item 2",
                        "2018-09-20"))))
                 .andExpect(jsonPath("$._links.self.href", Matchers.containsString("/api/submission/workspaceitems")))
                 .andExpect(jsonPath("$.page.size", is(20)))
                 .andExpect(jsonPath("$.page.totalElements", is(2)));

        String authToken = getAuthToken(eperson1.getEmail(), "qwerty01");
        getClient(authToken).perform(get("/api/submission/workspaceitems"))
                 .andExpect(status().isForbidden());
    }

    @Test
    /**
     * The workspaceitem endpoint must provide proper pagination
     *
     * @throws Exception
     */
    public void findAllWithPaginationTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();
        Collection col2 = CollectionBuilder.createCollection(context, child1).withName("Collection 2").build();


        //2. Three workspace items in two different collections
        WorkspaceItem workspaceItem1 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                      .withTitle("Workspace Item 1")
                                      .withIssueDate("2017-10-17")
                                      .build();

        WorkspaceItem workspaceItem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
                                      .withTitle("Workspace Item 2")
                                      .withIssueDate("2016-02-13")
                                      .build();

        WorkspaceItem workspaceItem3 = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
                                      .withTitle("Workspace Item 3")
                                      .withIssueDate("2016-02-13")
                                      .build();

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);

        getClient(token).perform(get("/api/submission/workspaceitems").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems",
                        Matchers.containsInAnyOrder(
                                WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem1, "Workspace Item 1",
                                        "2017-10-17"),
                                WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem2, "Workspace Item 2",
                                        "2016-02-13"))))
                .andExpect(jsonPath("$._embedded.workspaceitems",
                        Matchers.not(contains(WorkspaceItemMatcher
                                .matchItemWithTitleAndDateIssued(workspaceItem3, "Workspace Item 3", "2016-02-13")))));

        getClient(token).perform(get("/api/submission/workspaceitems").param("size", "2").param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems",
                        contains(WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem3,
                                "Workspace Item 3", "2016-02-13"))))
                .andExpect(jsonPath("$._embedded.workspaceitems",
                        Matchers.not(contains(
                                WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem1, "Workspace Item 1",
                                        "2017-10-17"),
                                WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem2, "Workspace Item 2",
                                        "2016-02-13")))))
                .andExpect(jsonPath("$.page.size", is(2))).andExpect(jsonPath("$.page.totalElements", is(3)));
    }

    @Test
    /**
     * The workspaceitem resource endpoint must expose the proper structure
     *
     * @throws Exception
     */
    public void findOneTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        //2. a workspace item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .withAuthor("Smith, Donald")
                .withIssn("222731-0582")
                .withAuthor("Doe, John")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(get("/api/submission/workspaceitems/" + witem.getID())).andExpect(status().isOk())
                .andExpect(jsonPath("$",
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                                "Workspace Item 1", "2017-10-17", "ExtraEntry"))));
    }

    @Test
    public void findOneForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson eperson1 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson1@mail.com")
                .withPassword("qwerty01")
                .build();

        EPerson eperson2 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson2@mail.com")
                .withPassword("qwerty02")
                .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        context.setCurrentUser(eperson1);
        WorkspaceItem witem1 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2019-09-09")
                .withAuthor("Smith, Donald")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        String tokenEperson1 = getAuthToken(eperson1.getEmail(), "qwerty01");
        getClient(tokenEperson1).perform(get("/api/submission/workspaceitems/" + witem1.getID()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$",
                       Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem1,
                                    "Workspace Item 1", "2019-09-09", "ExtraEntry"))));

        String tokenEperson2 = getAuthToken(eperson2.getEmail(), "qwerty02");
        getClient(tokenEperson2).perform(get("/api/submission/workspaceitems/" + witem1.getID()))
                        .andExpect(status().isForbidden());
    }

    @Test
    /**
     * The workspaceitem resource endpoint must expose the proper structure
     *
     * @throws Exception
     */
    public void findOneRelsTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        //2. a workspace item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .withAuthor("Smith, Donald").withAuthor("Doe, John")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(admin.getEmail(), password);

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID() + "/collection"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers
                        .is(CollectionMatcher.matchCollectionEntry(col1.getName(), col1.getID(), col1.getHandle()))
                ));

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID() + "/item"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(ItemMatcher.matchItemWithTitleAndDateIssued(witem.getItem(),
                        "Workspace Item 1", "2017-10-17"))));

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID() + "/submissionDefinition"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.is(hasJsonPath("$.id", is("traditional")))));

    }

    @Test
    /**
     * Check the response code for unexistent workspaceitem
     *
     * @throws Exception
     */
    public void findOneWrongUUIDTest() throws Exception {
        String token = getAuthToken(eperson.getEmail(), password);

        getClient(token).perform(get("/api/submission/workspaceitems/" + Integer.MAX_VALUE))
                   .andExpect(status().isNotFound());
    }

    @Test
    /**
     * Removing a workspaceitem should result in delete of all the underline resources (item and bitstreams)
     *
     * @throws Exception
     */
    public void deleteOneTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community with one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection 1").build();

        //2. a workspace item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .build();

        Item item = witem.getItem();

        //Add a bitstream to the item
        String bitstreamContent = "ThisIsSomeDummyText";
        Bitstream bitstream = null;
        try (InputStream is = IOUtils.toInputStream(bitstreamContent, StandardCharsets.UTF_8)) {
            bitstream = BitstreamBuilder
                    .createBitstream(context, item, is)
                    .withName("Bitstream1")
                    .withMimeType("text/plain").build();
        }

        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);

        //Delete the workspaceitem
        getClient(token).perform(delete("/api/submission/workspaceitems/" + witem.getID()))
                    .andExpect(status().is(204));

        //Trying to get deleted item should fail with 404
        getClient(token).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                   .andExpect(status().is(404));

        //Trying to get deleted workspaceitem's item should fail with 404
        getClient(token).perform(get("/api/core/items/" + item.getID()))
                   .andExpect(status().is(404));

        //Trying to get deleted workspaceitem's bitstream should fail with 404
        getClient(token).perform(get("/api/core/biststreams/" + bitstream.getID()))
                   .andExpect(status().is(404));
    }

    @Test
    public void deleteOneUnAuthenticatedTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                .withName("Collection 1")
                .build();
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2019-01-01")
                .build();

        Item item = witem.getItem();

        //Add a bitstream to the item
        String bitstreamContent = "ThisIsSomeDummyText";
        Bitstream bitstream = null;
        try (InputStream is = IOUtils.toInputStream(bitstreamContent, StandardCharsets.UTF_8)) {
            bitstream = BitstreamBuilder
                    .createBitstream(context, item, is)
                    .withName("Bitstream1")
                    .withMimeType("text/plain").build();
        }

        context.restoreAuthSystemState();

        getClient().perform(delete("/api/submission/workspaceitems/" + witem.getID()))
                   .andExpect(status().isUnauthorized());
    }

    @Test
    public void deleteOneForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                .withEmail("submitter1@example.com")
                .withPassword("qwerty01")
                .build();
        EPerson submitter2 = EPersonBuilder.createEPerson(context)
                .withEmail("submitter2@example.com")
                .withPassword("qwerty02")
                .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                .withName("Collection 1")
                .withSubmitterGroup(submitter1, submitter2)
                .build();

        context.setCurrentUser(submitter1);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2020-01-01")
                .build();

        Item item = witem.getItem();

        //Add a bitstream to the item
        String bitstreamContent = "ThisIsSomeDummyText";
        Bitstream bitstream = null;
        try (InputStream is = IOUtils.toInputStream(bitstreamContent, StandardCharsets.UTF_8)) {
            bitstream = BitstreamBuilder
                    .createBitstream(context, item, is)
                    .withName("Bitstream1")
                    .withMimeType("text/plain").build();
        }

        context.setCurrentUser(submitter2);
        WorkspaceItem witem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 2")
                .withIssueDate("2020-02-02")
                .build();

        Item item2 = witem2.getItem();

        String bitstreamContent2 = "ThisIsSomeDummyText2";
        Bitstream bitstream2 = null;
        try (InputStream is2 = IOUtils.toInputStream(bitstreamContent2, StandardCharsets.UTF_8)) {
            bitstream2 = BitstreamBuilder
                    .createBitstream(context, item2, is2)
                    .withName("Bitstream 2")
                    .withMimeType("text/plain").build();
        }
        context.restoreAuthSystemState();

        // submitter2 attempt to delete the workspaceitem of submitter1
        String tokenSubmitter2 = getAuthToken(submitter2.getEmail(), "qwerty02");
        getClient(tokenSubmitter2).perform(delete("/api/submission/workspaceitems/" + witem.getID()))
                                  .andExpect(status().isForbidden());

        // check that workspaceitem was not deleted
        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                            .andExpect(status().isOk());

        // a normal user, without any special submission rights, attempt to delete the workspaceitem of submitter1
        String tokenEPerson = getAuthToken(eperson.getEmail(), password);
        getClient(tokenEPerson).perform(delete("/api/submission/workspaceitems/" + witem.getID()))
                                  .andExpect(status().isForbidden());

        // check that workspaceitem was not deleted
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                            .andExpect(status().isOk());
    }

    @Test
    /**
     * Create three workspaceitem with two different submitter and verify that the findBySubmitter return the proper
     * list of workspaceitem for each submitter also paginating
     *
     * @throws Exception
     */
    public void findBySubmitterTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();
        Collection col2 = CollectionBuilder.createCollection(context, child1).withName("Collection 2").build();

        //2. create two users to use as submitters
        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                .withEmail("submitter1@example.com")
                .withPassword("qwerty01")
                .build();
        EPerson submitter2 = EPersonBuilder.createEPerson(context)
                .withEmail("submitter2@example.com")
                .withPassword("qwerty02")
                .build();

        // create two workspaceitems with the first submitter
        context.setCurrentUser(submitter1);


        //3. Two workspace items in two different collections
        WorkspaceItem workspaceItem1 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                      .withTitle("Workspace Item 1")
                                      .withIssueDate("2017-10-17")
                                      .build();

        WorkspaceItem workspaceItem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
                                      .withTitle("Workspace Item 2")
                                      .withIssueDate("2016-02-13")
                                      .build();

        //4. A workspaceitem for the second submitter
        context.setCurrentUser(submitter2);
        WorkspaceItem workspaceItem3 = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
                                      .withTitle("Workspace Item 3")
                                      .withIssueDate("2016-02-13")
                                      .build();

        context.restoreAuthSystemState();
        // the first submitter has two workspace
        String tokenSubmitter1 = getAuthToken(submitter1.getEmail(), "qwerty01");
        getClient(tokenSubmitter1).perform(get("/api/submission/workspaceitems/search/findBySubmitter")
                .param("size", "20")
                .param("uuid", submitter1.getID().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.workspaceitems",
                    Matchers.containsInAnyOrder(
                            WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem1, "Workspace Item 1",
                                    "2017-10-17"),
                            WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem2, "Workspace Item 2",
                                    "2016-02-13"))))
            .andExpect(jsonPath("$._embedded.workspaceitems",
                    Matchers.not(contains(WorkspaceItemMatcher
                            .matchItemWithTitleAndDateIssued(workspaceItem3, "Workspace Item 3", "2016-02-13")))))
            .andExpect(jsonPath("$.page.size", is(20)))
            .andExpect(jsonPath("$.page.totalElements", is(2)));

        // the first submitter has two workspace so if we paginate with a 1-size windows the page 1 will contains the
        // second workspace
        getClient(tokenSubmitter1).perform(get("/api/submission/workspaceitems/search/findBySubmitter")
                .param("size", "1")
                .param("page", "1")
                .param("uuid", submitter1.getID().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.workspaceitems",
                    contains(WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem2,
                            "Workspace Item 2", "2016-02-13"))))
            .andExpect(jsonPath("$._embedded.workspaceitems",
                    Matchers.not(contains(
                            WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem1, "Workspace Item 1",
                                    "2017-10-17"),
                            WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem3, "Workspace Item 3",
                                    "2016-02-13")))))
            .andExpect(jsonPath("$.page.size", is(1)))
            .andExpect(jsonPath("$.page.totalElements", is(2)));

        // the second submitter has a single workspace
        String tokenSubmitter2 = getAuthToken(submitter2.getEmail(), "qwerty02");
        getClient(tokenSubmitter2).perform(get("/api/submission/workspaceitems/search/findBySubmitter")
                .param("size", "20")
                .param("uuid", submitter2.getID().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.workspaceitems",
                    contains(
                            WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem3, "Workspace Item 3",
                                    "2016-02-13"))))
            .andExpect(jsonPath("$.page.size", is(20)))
            .andExpect(jsonPath("$.page.totalElements", is(1)));

        // also the admin should be able to retrieve the submission of an another user
        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/search/findBySubmitter")
                             .param("uuid", submitter1.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.workspaceitems", Matchers.containsInAnyOrder(
                                        WorkspaceItemMatcher.matchItemWithTitleAndDateIssued
                                                  (workspaceItem1, "Workspace Item 1", "2017-10-17"),
                                        WorkspaceItemMatcher.matchItemWithTitleAndDateIssued
                                                  (workspaceItem2, "Workspace Item 2", "2016-02-13"))))
                             .andExpect(jsonPath("$.page.totalElements", is(2)));
    }

    @Test
    public void findBySubmitterForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                .withEmail("submitter1@example.com")
                .withPassword("qwerty01")
                .build();

        EPerson submitter2 = EPersonBuilder.createEPerson(context)
                .withEmail("submitter2@example.com")
                .withPassword("qwerty02")
                .build();

        context.setCurrentUser(submitter1);

        WorkspaceItem workspaceItem1 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                      .withTitle("Workspace Item 1")
                                      .withIssueDate("2019-10-17")
                                      .build();

        WorkspaceItem workspaceItem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                      .withTitle("Workspace Item 2")
                                      .withIssueDate("2018-02-13")
                                      .build();

        context.restoreAuthSystemState();
        String tokenSubmitter1 = getAuthToken(submitter1.getEmail(), "qwerty01");
        getClient(tokenSubmitter1).perform(get("/api/submission/workspaceitems/search/findBySubmitter")
                .param("uuid", submitter1.getID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems", Matchers.containsInAnyOrder(
                            WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem1, "Workspace Item 1",
                                    "2019-10-17"),
                            WorkspaceItemMatcher.matchItemWithTitleAndDateIssued(workspaceItem2, "Workspace Item 2",
                                    "2018-02-13"))));

        String tokenSubmitter2 = getAuthToken(submitter2.getEmail(), "qwerty02");
        getClient(tokenSubmitter2).perform(get("/api/submission/workspaceitems/search/findBySubmitter")
                .param("uuid", submitter1.getID().toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    /**
     * Test the creation of workspaceitem POSTing to the resource collection endpoint. It should respect the collection
     * param if present or use a default if it is not used
     *
     * @throws Exception
     */
    public void createEmptyWorkspateItemTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 2")
                                           .withSubmitterGroup(eperson)
                                           .build();
        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef1 = new AtomicReference<>();
        AtomicReference<Integer> idRef2 = new AtomicReference<>();
        AtomicReference<Integer> idRef3 = new AtomicReference<>();
        try {

        String authToken = getAuthToken(eperson.getEmail(), password);

        // create a workspaceitem explicitly in the col1
        getClient(authToken).perform(post("/api/submission/workspaceitems")
                    .param("owningCollection", col1.getID().toString())
                    .param("embed", "collection")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$._embedded.collection.id", is(col1.getID().toString())))
                .andDo(result -> idRef1.set(read(result.getResponse().getContentAsString(), "$.id")));

        // create a workspaceitem explicitly in the col2
        getClient(authToken).perform(post("/api/submission/workspaceitems")
                    .param("owningCollection", col2.getID().toString())
                    .param("embed", "collection")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$._embedded.collection.id", is(col2.getID().toString())))
                .andDo(result -> idRef2.set(read(result.getResponse().getContentAsString(), "$.id")));

        // create a workspaceitem without an explicit collection, this will go in the first valid collection for the
        // user: the col1
        getClient(authToken).perform(post("/api/submission/workspaceitems")
                    .param("embed", "collection")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$._embedded.collection.id", is(col1.getID().toString())))
                .andDo(result -> idRef3.set(read(result.getResponse().getContentAsString(), "$.id")));


        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef1.get());
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef2.get());
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef3.get());
        }
    }

    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint a bibtex file
     *
     * @throws Exception
     */
    public void createSingleWorkspaceItemFromBibtexFileWithOneEntryTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 2")
                                           .withSubmitterGroup(eperson)
                                           .build();

        InputStream bibtex = getClass().getResourceAsStream("bibtex-test.bib");
        final MockMultipartFile bibtexFile = new MockMultipartFile("file", "/local/path/bibtex-test.bib",
            "application/x-bibtex", bibtex);

        context.restoreAuthSystemState();

        AtomicReference<List<Integer>> idRef = new AtomicReference<>();
        String authToken = getAuthToken(eperson.getEmail(), password);
        try {
            // create a workspaceitem from a single bibliographic entry file explicitly in the default collection (col1)
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(bibtexFile)
                    .param("embed", "collection"))
                // create should return 200, 201 (created) is better for single resource
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                        is("My Article")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id", is(col1.getID().toString())))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.source'][0].value",
                        is("/local/path/bibtex-test.bib")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.title'][0].value",
                        is("bibtex-test.bib")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                    "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }

        // create a workspaceitem from a single bibliographic entry file explicitly in the col2
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(bibtexFile)
                    .param("embed", "collection")
                    .param("owningCollection", col2.getID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                        is("My Article")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id", is(col2.getID().toString())))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.source'][0].value",
                        is("/local/path/bibtex-test.bib")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload"
                     + ".files[0].metadata['dc.title'][0].value",
                        is("bibtex-test.bib")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                        "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }
        bibtex.close();
    }

    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint a bibtex file
     *
     * @throws Exception
     */
    public void createSingleWorkspaceItemFromBibtexArticleFileWithOneEntryTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .withSubmitterGroup(eperson)
                .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 2")
                .withSubmitterGroup(eperson)
                .build();

        InputStream bibtex = getClass().getResourceAsStream("bibtex-test-article.bib");
        final MockMultipartFile bibtexFile = new MockMultipartFile("file", "/local/path/bibtex-test-article.bib",
                "application/x-bibtex", bibtex);

        context.restoreAuthSystemState();

        AtomicReference<List<Integer>> idRef = new AtomicReference<>();
        String authToken = getAuthToken(eperson.getEmail(), password);
        try {
            // create a workspaceitem from a single bibliographic entry file explicitly in the default collection (col1)
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                            .file(bibtexFile)
                            .param("embed", "collection"))
                    // create should return 200, 201 (created) is better for single resource
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$._embedded.workspaceitems[0]" +
                                    ".sections.traditionalpageone['dc.title'][0].value",
                            is("My Article")))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0]" +
                                    ".sections.traditionalpageone['dc.type'][0].value",
                            is("article")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id",
                                    is(col1.getID().toString())))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                                    + ".metadata['dc.source'][0].value",
                            is("/local/path/bibtex-test-article.bib")))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                                    + ".metadata['dc.title'][0].value",
                            is("bibtex-test-article.bib")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                    .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                            "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }

        // create a workspaceitem from a single bibliographic entry file explicitly in the col2
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                            .file(bibtexFile)
                            .param("embed", "collection")
                            .param("owningCollection", col2.getID().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$._embedded.workspaceitems[0]" +
                                    ".sections.traditionalpageone['dc.title'][0].value",
                            is("My Article")))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0]" +
                                    ".sections.traditionalpageone['dc.type'][0].value",
                            is("article")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id",
                                    is(col2.getID().toString())))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                                    + ".metadata['dc.source'][0].value",
                            is("/local/path/bibtex-test-article.bib")))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload"
                                    + ".files[0].metadata['dc.title'][0].value",
                            is("bibtex-test-article.bib")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                    .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                            "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }
        bibtex.close();
    }

    @Test
    public void createSingleWorkspaceItemFromBibtexFileWithDiacriticsTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .withSubmitterGroup(eperson)
                .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 2")
                .withSubmitterGroup(eperson)
                .build();

        InputStream bibtex = getClass().getResourceAsStream("bibtex-test-diacritics.bib");
        final MockMultipartFile bibtexFile = new MockMultipartFile("file", "/local/path/bibtex-test-diacritics.bib",
                "application/x-bibtex", bibtex);

        context.restoreAuthSystemState();

        AtomicReference<List<Integer>> idRef = new AtomicReference<>();
        String authToken = getAuthToken(eperson.getEmail(), password);
        try {
            // create a workspaceitem from a single bibliographic entry file explicitly in the default collection (col1)
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                            .file(bibtexFile)
                            .param("embed", "collection"))
                    // create should return 200, 201 (created) is better for single resource
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections." +
                                    "traditionalpageone['dc.title'][0].value",
                            is("The German umlauts: ÄÖüß")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id",
                                    is(col1.getID().toString())))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                                    + ".metadata['dc.source'][0].value",
                            is("/local/path/bibtex-test-diacritics.bib")))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                                    + ".metadata['dc.title'][0].value",
                            is("bibtex-test-diacritics.bib")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                    .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                            "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }

        // create a workspaceitem from a single bibliographic entry file explicitly in the col2
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                            .file(bibtexFile)
                            .param("embed", "collection")
                            .param("owningCollection", col2.getID().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections." +
                                    "traditionalpageone['dc.title'][0].value",
                            is("The German umlauts: ÄÖüß")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id",
                                    is(col2.getID().toString())))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                                    + ".metadata['dc.source'][0].value",
                            is("/local/path/bibtex-test-diacritics.bib")))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload"
                                    + ".files[0].metadata['dc.title'][0].value",
                            is("bibtex-test-diacritics.bib")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                    .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                            "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }
        bibtex.close();
    }

    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint a bibtex file
     *
     * @throws Exception
     */
    public void createSingleWorkspaceItemFromBibtexFileWithMultipleAuthorsTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .withSubmitterGroup(eperson)
                .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 2")
                .withSubmitterGroup(eperson)
                .build();

        InputStream bibtex = getClass().getResourceAsStream("bibtex-test-multiple-authors.bib");
        final MockMultipartFile bibtexFile = new MockMultipartFile("file",
                "/local/path/bibtex-test-multiple-authors.bib",
                "application/x-bibtex", bibtex);

        context.restoreAuthSystemState();

        AtomicReference<List<Integer>> idRef = new AtomicReference<>();
        String authToken = getAuthToken(eperson.getEmail(), password);
        try {
            // create a workspaceitem from a single bibliographic entry file explicitly in the default collection (col1)
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                            .file(bibtexFile)
                            .param("embed", "collection"))
                    // create should return 200, 201 (created) is better for single resource
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$._embedded.workspaceitems[0]" +
                                    ".sections.traditionalpageone['dc.title'][0].value",
                            is("My Article")))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0]" +
                                    ".sections.traditionalpageone['dc.contributor.author'][0].value",
                            is("A. Nauthor")))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0]" +
                                    ".sections.traditionalpageone['dc.contributor.author'][1].value",
                            is("A. Nother")))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0]" +
                                    ".sections.traditionalpageone['dc.contributor.author'][2].value",
                            is("A. Third")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id",
                                    is(col1.getID().toString())))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                                    + ".metadata['dc.source'][0].value",
                            is("/local/path/bibtex-test-multiple-authors.bib")))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                                    + ".metadata['dc.title'][0].value",
                            is("bibtex-test-multiple-authors.bib")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                    .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                            "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }

        // create a workspaceitem from a single bibliographic entry file explicitly in the col2
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                            .file(bibtexFile)
                            .param("embed", "collection")
                            .param("owningCollection", col2.getID().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$._embedded.workspaceitems[0]" +
                                    ".sections.traditionalpageone['dc.title'][0].value",
                            is("My Article")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id",
                                    is(col2.getID().toString())))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                                    + ".metadata['dc.source'][0].value",
                            is("/local/path/bibtex-test-multiple-authors.bib")))
                    .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload"
                                    + ".files[0].metadata['dc.title'][0].value",
                            is("bibtex-test-multiple-authors.bib")))
                    .andExpect(
                            jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                    .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                            "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }
        bibtex.close();
    }

    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint a csv file
     *
     * @throws Exception
     */
    public void createSingleWorkspaceItemFromCSVWithOneEntryTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 2")
                                           .withSubmitterGroup(eperson)
                                           .build();

        InputStream csv = getClass().getResourceAsStream("csv-test.csv");
        final MockMultipartFile csvFile = new MockMultipartFile("file", "/local/path/csv-test.csv",
            "text/csv", csv);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);
        // create workspaceitems in the default collection (col1)
        AtomicReference<List<Integer>> idRef = new AtomicReference<>();
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(csvFile)
                    .param("embed", "collection"))
                // create should return 200, 201 (created) is better for single resource
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                        is("My Article")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.contributor.author'][0].value",
                        is("Nobody")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.date.issued'][0].value",
                        is("2006")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.identifier.issn'][0].value",
                        is("Mock ISSN")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.type'][0].value",
                        is("Mock subtype")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id", is(col1.getID().toString())))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.source'][0].value",
                        is("/local/path/csv-test.csv")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.title'][0].value",
                        is("csv-test.csv")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                        "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }

        // create workspaceitems explicitly in the col2
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(csvFile)
                    .param("embed", "collection")
                    .param("owningCollection", col2.getID().toString()))
                    .andExpect(status().isOk())
                 .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                     + "['dc.title'][0].value",
                     is("My Article")))
                 .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                     + "['dc.contributor.author'][0].value",
                     is("Nobody")))
                 .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                     + "['dc.date.issued'][0].value",
                     is("2006")))
                 .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                     + "['dc.identifier.issn'][0].value",
                     is("Mock ISSN")))
                 .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.type'][0].value",
                     is("Mock subtype")))
                 .andExpect(
                        jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id", is(col2.getID().toString())))
                 .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.source'][0].value",
                        is("/local/path/csv-test.csv")))
                 .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload"
                     + ".files[0].metadata['dc.title'][0].value",
                        is("csv-test.csv")))
                 .andExpect(
                     jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                 .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                         "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }
        csv.close();
    }

    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint a csv file
     * with some missing data
     *
     * @throws Exception
     */
    public void createSingleWorkspaceItemFromCSVWithOneEntryAndMissingDataTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 2")
                                           .withSubmitterGroup(eperson)
                                           .build();

        InputStream csv = getClass().getResourceAsStream("csv-missing-field-test.csv");
        final MockMultipartFile csvFile = new MockMultipartFile("file", "/local/path/csv-missing-field-test.csv",
            "text/csv", csv);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);
        AtomicReference<List<Integer>> idRef = new AtomicReference<>();
        // create workspaceitems in the default collection (col1)

        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                .file(csvFile)
                .param("embed", "collection"))
            // create should return 200, 201 (created) is better for single resource
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                    is("My Article")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                + "['dc.contributor.author'][0].value",
                    is("Nobody")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                    + "['dc.contributor.author'][1].value",
                        is("Try escape, in item")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                    + "['dc.date.issued'][0].value").isEmpty())
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                    + "['dc.identifier.issn'][0].value",
                    is("Mock ISSN")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.type'][0].value"
                    ).doesNotExist())
            .andExpect(
                    jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id", is(col1.getID().toString())))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                 + ".metadata['dc.source'][0].value",
                    is("/local/path/csv-missing-field-test.csv")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                 + ".metadata['dc.title'][0].value",
                    is("csv-missing-field-test.csv")))
            .andExpect(
                    jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
            .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                    "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }
        csv.close();
    }

    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint a tsv file
     *
     * @throws Exception
     */
    public void createSingleWorkspaceItemFromTSVWithOneEntryTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 2")
                                           .withSubmitterGroup(eperson)
                                           .build();

        InputStream tsv = getClass().getResourceAsStream("tsv-test.tsv");
        final MockMultipartFile tsvFile = new MockMultipartFile("file", "/local/path/tsv-test.tsv",
            "text/tsv", tsv);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);
        AtomicReference<List<Integer>> idRef = new AtomicReference<>();

        // create workspaceitems in the default collection (col1)
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(tsvFile)
                    .param("embed", "collection"))
                // create should return 200, 201 (created) is better for single resource
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                        is("My Article")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.contributor.author'][0].value",
                        is("Nobody")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.date.issued'][0].value",
                        is("2006")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.identifier.issn'][0].value",
                        is("Mock ISSN")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.type'][0].value",
                        is("Mock subtype")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id", is(col1.getID().toString())))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.source'][0].value",
                        is("/local/path/tsv-test.tsv")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.title'][0].value",
                        is("tsv-test.tsv")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                        "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }
        tsv.close();
    }

    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint a ris file
     *
     * @throws Exception
     */
    public void createSingleWorkspaceItemFromRISWithOneEntryTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 2")
                                           .withSubmitterGroup(eperson)
                                           .build();

        InputStream ris = getClass().getResourceAsStream("ris-test.ris");
        final MockMultipartFile tsvFile = new MockMultipartFile("file", "/local/path/ris-test.ris",
            "text/ris", ris);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);
        AtomicReference<List<Integer>> idRef = new AtomicReference<>();

        // create workspaceitems in the default collection (col1)
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(tsvFile)
                    .param("embed", "collection"))
                // create should return 200, 201 (created) is better for single resource
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                        is("Challenge–Response Identification")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][1].value",
                        is("Challenge–Response Identification second title")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.contributor.author'][0].value",
                        is("Just, Mike")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.date.issued'][0].value",
                        is("2005")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.identifier.issn'][0].value",
                        is("978-0-387-23483-0")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.type'][0].value",
                        is("Mock subtype")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id", is(col1.getID().toString())))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.source'][0].value",
                        is("/local/path/ris-test.ris")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.title'][0].value",
                        is("ris-test.ris")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                                "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }
        ris.close();
    }

    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint an endnote file
     *
     * @throws Exception
     */
    public void createSingleWorkspaceItemFromEndnoteWithOneEntryTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 2")
                                           .withSubmitterGroup(eperson)
                                           .build();

        InputStream endnote = getClass().getResourceAsStream("endnote-test.enw");
        final MockMultipartFile endnoteFile = new MockMultipartFile("file", "/local/path/endnote-test.enw",
            "text/endnote", endnote);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);
        AtomicReference<List<Integer>> idRef = new AtomicReference<>();
        // create workspaceitems in the default collection (col1)
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(endnoteFile)
                    .param("embed", "collection"))
                // create should return 200, 201 (created) is better for single resource
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                        is("My Title")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.contributor.author'][0].value",
                        is("Author 1")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.contributor.author'][1].value",
                        is("Author 2")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.date.issued'][0].value",
                        is("2005")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpagetwo"
                        + "['dc.description.abstract'][0].value",
                        is("This is my abstract")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id", is(col1.getID().toString())))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.source'][0].value",
                        is("/local/path/endnote-test.enw")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.title'][0].value",
                        is("endnote-test.enw")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
                .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                        "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                     WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }
        endnote.close();
    }


    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint a csv file
     * with some missing data and inner tab in field (those have to be read as list)
     *
     * @throws Exception
     */
    public void createSingleWorkspaceItemFromTSVWithOneEntryAndMissingDataTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 2")
                                           .withSubmitterGroup(eperson)
                                           .build();

        InputStream tsv = getClass().getResourceAsStream("tsv-missing-field-test.tsv");
        final MockMultipartFile csvFile = new MockMultipartFile("file", "/local/path/tsv-missing-field-test.tsv",
            "text/tsv", tsv);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);
        AtomicReference<List<Integer>> idRef = new AtomicReference<>();

        // create workspaceitems in the default collection (col1)
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                .file(csvFile)
                .param("embed", "collection"))
            // create should return 200, 201 (created) is better for single resource
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                    is("My Article")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                + "['dc.contributor.author'][0].value",
                    is("Nobody")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                    + "['dc.contributor.author'][1].value",
                        is("Try escape \t\t\tin \t\titem")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                    + "['dc.date.issued'][0].value").isEmpty())
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                    + "['dc.identifier.issn'][0].value",
                    is("Mock ISSN")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.type'][0].value"
                    ).doesNotExist())
            .andExpect(
                    jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id", is(col1.getID().toString())))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                 + ".metadata['dc.source'][0].value",
                    is("/local/path/tsv-missing-field-test.tsv")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                 + ".metadata['dc.title'][0].value",
                    is("tsv-missing-field-test.tsv")))
            .andExpect(
                    jsonPath("$._embedded.workspaceitems[*]._embedded.upload").doesNotExist())
            .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                    "$._embedded.workspaceitems[*].id")));
            } finally {
                if (idRef != null && idRef.get() != null) {
                    for (int i : idRef.get()) {
                        WorkspaceItemBuilder.deleteWorkspaceItem(i);
                    }
                }
            }
            tsv.close();
    }

    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint a
     * bibtex and pubmed files
     *
     * @throws Exception
     */
    public void createSingleWorkspaceItemFromMultipleFilesWithOneEntryTest() throws Exception {
        context.turnOffAuthorisationSystem();
        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 2")
                                           .withSubmitterGroup(eperson)
                                           .build();

        InputStream bibtex = getClass().getResourceAsStream("bibtex-test.bib");
        final MockMultipartFile bibtexFile = new MockMultipartFile("file", "/local/path/bibtex-test.bib",
            "application/x-bibtex", bibtex);
        InputStream xmlIS = getClass().getResourceAsStream("pubmed-test.xml");
        final MockMultipartFile pubmedFile = new MockMultipartFile("file", "/local/path/pubmed-test.xml",
            "application/xml", xmlIS);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);
        AtomicReference<List<Integer>> idRef = new AtomicReference<>();

        // create a workspaceitem from a single bibliographic entry file explicitly in the default collection (col1)
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(bibtexFile)
                    .file(pubmedFile)
                    .param("embed", "collection"))
                // create should return 200, 201 (created) is better for single resource
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                        is("My Article")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id", is(col1.getID().toString())))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.source'][0].value",
                        is("/local/path/bibtex-test.bib")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.title'][0].value",
                        is("bibtex-test.bib")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][1].value")
                    .doesNotExist())
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[1]"
                        + ".metadata['dc.source'][0].value",
                            is("/local/path/pubmed-test.xml")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[1]"
                        + ".metadata['dc.title'][0].value",
                            is("pubmed-test.xml")))
                .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                        "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }

        // create a workspaceitem from a single bibliographic entry file explicitly in the col2
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(bibtexFile).file(pubmedFile)
                    .param("embed", "collection")
                    .param("owningCollection", col2.getID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                        is("My Article")))
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[0]._embedded.collection.id", is(col2.getID().toString())))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                     + ".metadata['dc.source'][0].value",
                        is("/local/path/bibtex-test.bib")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload"
                     + ".files[0].metadata['dc.title'][0].value",
                        is("bibtex-test.bib")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][1].value")
                        .doesNotExist())
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[1]"
                     + ".metadata['dc.source'][0].value",
                         is("/local/path/pubmed-test.xml")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[1]"
                     + ".metadata['dc.title'][0].value",
                         is("pubmed-test.xml")))
                .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                        "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }
        bibtex.close();
        xmlIS.close();
    }

    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint a bibtex file
     * contains more than one entry.
     *
     * @throws Exception
     */
    public void createSingleWorkspaceItemsFromSingleFileWithMultipleEntriesTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 2")
                                           .withSubmitterGroup(eperson)
                                           .build();

        InputStream bibtex = getClass().getResourceAsStream("bibtex-test-3-entries.bib");
        final MockMultipartFile bibtexFile = new MockMultipartFile("file", "bibtex-test-3-entries.bib",
            "application/x-bibtex",
                bibtex);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        // create a workspaceitem from a single bibliographic entry file explicitly in the default collection (col1)
        getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(bibtexFile))
                  // create should return return a 422 because we don't allow/support bibliographic files
                 // that have multiple metadata records
                .andExpect(status().is(422));
        bibtex.close();
    }

    @Test
    /**
     * Test the creation of workspaceitems POSTing to the resource collection endpoint a pubmed XML
     * file.
     *
     * @throws Exception
     */
    public void createPubmedWorkspaceItemFromFileTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .build();
        Collection col2 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 2")
                                           .withSubmitterGroup(eperson)
                                           .build();
        InputStream xmlIS = getClass().getResourceAsStream("pubmed-test.xml");
        final MockMultipartFile pubmedFile = new MockMultipartFile("file", "/local/path/pubmed-test.xml",
            "application/xml", xmlIS);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);
        AtomicReference<List<Integer>> idRef = new AtomicReference<>();

        // create a workspaceitem from a single bibliographic entry file explicitly in the default collection (col1)
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(pubmedFile))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                        is("Multistep microreactions with proteins using electrocapture technology.")))
                .andExpect(
                        jsonPath(
                        "$._embedded.workspaceitems[0].sections.traditionalpageone['dc.identifier.other'][0].value",
                        is("15117179")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                        + "['dc.contributor.author'][0].value",
                        is("Astorga-Wells, Juan")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                    + ".metadata['dc.source'][0].value",
                        is("/local/path/pubmed-test.xml")))
                .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0]"
                    + ".metadata['dc.title'][0].value",
                        is("pubmed-test.xml")))
                .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                        "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }


        // create a workspaceitem from a single bibliographic entry file explicitly in the col2
        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(pubmedFile)
                    .param("owningCollection", col2.getID().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone['dc.title'][0].value",
                is("Multistep microreactions with proteins using electrocapture technology.")))
            .andExpect(
                jsonPath(
                "$._embedded.workspaceitems[0].sections.traditionalpageone['dc.identifier.other'][0].value",
                is("15117179")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.traditionalpageone"
                + "['dc.contributor.author'][0].value",
                is("Astorga-Wells, Juan")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0].metadata['dc.source'][0].value",
                    is("/local/path/pubmed-test.xml")))
            .andExpect(jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0].metadata['dc.title'][0].value",
                    is("pubmed-test.xml")))
            .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                    "$._embedded.workspaceitems[*].id")));
        } finally {
            if (idRef != null && idRef.get() != null) {
                for (int i : idRef.get()) {
                    WorkspaceItemBuilder.deleteWorkspaceItem(i);
                }
            }
        }
        xmlIS.close();
    }

    @Test
    /**
     * Test the creation of a workspaceitem POSTing to the resource collection endpoint a PDF file. As a single item
     * will be created we expect to have the pdf file stored as a bitstream
     *
     * @throws Exception
     */
    public void createWorkspaceItemFromPDFFileTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .withSubmitterGroup(eperson)
                .build();

        String authToken = getAuthToken(eperson.getEmail(), password);

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        MockMultipartFile pdfFile = new MockMultipartFile("file", "/local/path/myfile.pdf", "application/pdf", pdf);

        context.restoreAuthSystemState();

        // create a workspaceitem
        getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                    .file(pdfFile))
                // create should return 200, 201 (created) is better for single resource
                .andExpect(status().isOk())
                //FIXME it will be nice to setup a mock grobid server for end to end testing
                // no metadata for now
//              .andExpect(jsonPath("$._embedded.workspaceitems[0]._embedded.traditionalpageone['dc.title'][0].value",
//              is("This is a simple test file")))
                // we can just check that the pdf is stored in the item
                .andExpect(
                        jsonPath("$._embedded.workspaceitems[0].sections.upload.files[0].metadata['dc.title'][0].value",
                                is("myfile.pdf")))
                .andExpect(jsonPath(
                        "$._embedded.workspaceitems[0].sections.upload.files[0].metadata['dc.source'][0].value",
                        is("/local/path/myfile.pdf")))
        ;

        pdf.close();
    }

    @Test
    /**
     * Test the exposition of validation error for missing required metadata both at the creation time than on existent
     * workspaceitems
     *
     * @throws Exception
     */
    public void validationErrorsRequiredMetadataTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .withSubmitterGroup(eperson)
                .build();

        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem workspaceItem1 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .grantLicense()
                .build();

        WorkspaceItem workspaceItem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 2")
                .grantLicense()
                .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef = new AtomicReference<>();
        try {

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + workspaceItem1.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
        ;

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + workspaceItem2.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors[?(@.message=='error.validation.required')]",
                        contains(
                                hasJsonPath("$.paths", contains(
                                        hasJsonPath("$", Matchers.is("/sections/traditionalpageone/dc.date.issued"))
                                )))))
        ;

        // create an empty workspaceitem explicitly in the col1, check validation on creation
        getClient(authToken).perform(post("/api/submission/workspaceitems")
                    .param("owningCollection", col1.getID().toString())
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                // title and dateissued are required in the first panel
                // the json path with a @ selector always return an array
                .andExpect(jsonPath("$.errors[?(@.message=='error.validation.required')]",
                        contains(
                                hasJsonPath("$.paths", Matchers.containsInAnyOrder(
                                        hasJsonPath("$", Matchers.is("/sections/traditionalpageone/dc.title")),
                                        hasJsonPath("$", Matchers.is("/sections/traditionalpageone/dc.date.issued"))
                                )))))
                .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(), "$.id")));
        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
        }

    }

    @Test
    /**
     * Test the update of metadata
     *
     * @throws Exception
     */
    public void patchUpdateMetadataTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();
        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .withSubject("ExtraEntry")
                .grantLicense()
                .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        // a simple patch to update an existent metadata
        List<Operation> updateTitle = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "New Title");
        updateTitle.add(new ReplaceOperation("/sections/traditionalpageone/dc.title/0", value));

        String patchBody = getPatchContent(updateTitle);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
            .content(patchBody)
            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.errors").doesNotExist())
                        .andExpect(jsonPath("$",
                                // check the new title and untouched values
                                Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                                        "New Title", "2017-10-17", "ExtraEntry"))));

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$",
                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                            "New Title", "2017-10-17", "ExtraEntry"))))
        ;
    }

    @Test
    public void patchUpdateNestedMetadataTest() throws Exception {
        context.turnOffAuthorisationSystem();

        eperson = context.reloadEntity(eperson);

        //** GIVEN **
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection nestedMetadataCollection =
            CollectionBuilder.createCollection(context, parentCommunity, "123456789/nested-metadata-test")
                             .withName("Nested Metadata Test Collection")
                             .build();

        String authToken = getAuthToken(eperson.getEmail(), password);
        context.commit();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, nestedMetadataCollection)
                                                  .withTitle("Workspace Item 1")
                                                  .build();

        context.restoreAuthSystemState();

        // ** WHEN **
        // Consolidate all operations into a single list for one PATCH call
        List<Operation> patchOperations = new ArrayList<>();

        // 1. Add Author
        Map<String, String> authorValue = new HashMap<>();
        authorValue.put("value", "Smith, John");
        patchOperations.add(
            new AddOperation("/sections/publicationStepGroup/dc.contributor.author", Arrays.asList(authorValue)));

        // 2. Add Editor (required for validation)
        Map<String, String> editorValue = new HashMap<>();
        editorValue.put("value", "Doe, Jane");
        patchOperations.add(
            new AddOperation("/sections/publicationStepGroup/dc.contributor.editor", Arrays.asList(editorValue)));

        // 3. Add Nested Affiliation (tests recursive resolution)
        Map<String, String> affiliationValue = new HashMap<>();
        affiliationValue.put("value", "University of Example");
        patchOperations.add(new AddOperation("/sections/publicationStepGroup/oairecerif.author.affiliation",
                                             Arrays.asList(affiliationValue)));

        String patchBody = getPatchContent(patchOperations);

        // Perform a single PATCH call
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                         .content(patchBody)
                                         .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist());

        // ** THEN **
        // Verify that all changes have been persisted correctly
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(
                                jsonPath("$.sections.publicationStepGroup['dc.contributor.author'][0].value").value(
                                    "Smith, John"))
                            .andExpect(
                                jsonPath("$.sections.publicationStepGroup['dc.contributor.editor'][0].value").value(
                                    "Doe, Jane"))
                            .andExpect(jsonPath(
                                "$.sections.publicationStepGroup['oairecerif.author.affiliation'][0].value").value(
                                "University of Example"));
    }

    @Test
    /**
     * Test the update of metadata for fields configured with type-bind
     *
     * @throws Exception
     */
    public void patchUpdateMetadataWithBindTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1")
                .withSubmitterGroup(eperson).build();
        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withSubmitter(eperson)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .withSubject("ExtraEntry")
                .grantLicense()
                .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        // Try to add isPartOfSeries (type bound to technical report) - this should not work and instead we'll get
        // no JSON path for that field
        List<Operation> updateSeries = new ArrayList<Operation>();
        List<Map<String, String>> seriesValues = new ArrayList<>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "New Series");
        seriesValues.add(value);
        updateSeries.add(new AddOperation("/sections/traditionalpageone/dc.relation.ispartofseries", seriesValues));

        String patchBody = getPatchContent(updateSeries);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        // Check this - we should match an item with no series or type
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeAndSeries(witem, null, null))));

        // Verify that the metadata isn't in the workspace item
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        // Check this - we should match an item with no series or type
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeAndSeries(witem, null, null))));

        // Set the type to Technical Report confirm it worked
        List<Operation> updateType = new ArrayList<>();
        List<Map<String, String>> typeValues = new ArrayList<>();
        value = new HashMap<String, String>();
        value.put("value", "Technical Report");
        typeValues.add(value);
        updateType.add(new AddOperation("/sections/traditionalpageone/dc.type", typeValues));
        patchBody = getPatchContent(updateType);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        // Check this - we should now match an item with the expected type and series
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeAndSeries(witem, "Technical Report",
                                null))));

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeAndSeries(witem, "Technical Report",
                                null))));

        // Another test, this time adding the series value should be successful and we'll see the value
        patchBody = getPatchContent(updateSeries);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        // Check this - we should match an item with the expected series and type
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeAndSeries(witem,
                                "Technical Report", "New Series"))));

        // Verify that the metadata isn't in the workspace item
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        // Check this - we should match an item with the expected series and type
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeAndSeries(witem,
                                "Technical Report", "New Series"))));

        // One final update, to a different type, this should lose the series as we're back to a non-matching type
        updateType = new ArrayList<>();
        typeValues = new ArrayList<>();
        value = new HashMap<String, String>();
        value.put("value", "Article");
        typeValues.add(value);
        updateType.add(new AddOperation("/sections/traditionalpageone/dc.type", typeValues));
        patchBody = getPatchContent(updateType);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        // Check this - we should NOT match an item with the series "New Series"
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeAndSeries(witem, "Article",
                                null))));

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeAndSeries(witem, "Article",
                                null))));

        // Submit the workspace item to complete the deposit (as there is no workflow configured) and ensure a
        // successful result with no validation errors
        getClient(authToken)
                .perform(post(BASE_REST_SERVER_URL + "/api/workflow/workflowitems")
                        .content("/api/submission/workspaceitems/" + witem.getID())
                        .contentType(textUriContentType))
                .andExpect(status().isCreated());
    }

    @Test
    /**
     * Test the update of metadata for fields configured with type-bind in the specific case where
     * a field is configured more than once and could be bound to one type in a certain case, and another type
     * later on (perhaps with a different label or validation rules)
     *
     * @throws Exception
     */
    public void patchUpdateMetadataWithBindForRepeatedFieldConfigurationTest() throws Exception {
        context.turnOffAuthorisationSystem();

        String testIsbnString = "978-3-16-148410-0";

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1, "123456789/typebind-test")
                .withName("Collection 1")
                .withSubmitterGroup(eperson)
                .build();
        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withSubmitter(eperson)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .withSubject("ExtraEntry")
                .grantLicense()
                .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        // Try to add ISBN (type bound to book and book chapter) - this should not work and instead we'll get
        // no JSON path for that field, because this item has no type yet
        List<Operation> updateOperations = new ArrayList<Operation>();
        List<Map<String, String>> updateValues = new ArrayList<>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "978-3-16-148410-0");
        updateValues.add(value);
        updateOperations.add(new AddOperation("/sections/typebindtest/dc.identifier.isbn", updateValues));

        String patchBody = getPatchContent(updateOperations);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        // Check this - we should match an item with no series or ISBN
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeFieldAndValue
                                (witem, "typebindtest",null, "dc.identifier.isbn", null))));

        // Verify that the metadata isn't in the workspace item
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeFieldAndValue
                                (witem, "typebindtest", null, "dc.identifier.isbn", null))));

        // Set the type to Book (which ISBN is bound to, in one of the two configurations)
        List<Operation> updateType = new ArrayList<>();
        List<Map<String, String>> typeValues = new ArrayList<>();
        value = new HashMap<String, String>();
        value.put("value", "Book");
        typeValues.add(value);
        updateType.add(new AddOperation("/sections/typebindtest/dc.type", typeValues));
        patchBody = getPatchContent(updateType);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
//                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        // Check this - we should now match an item with the expected type and no ISBN
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeFieldAndValue(witem,
                                "typebindtest","Book", "dc.identifier.isbn", null))));

        // Fetch workspace item and confirm type has persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                .andExpect(status().isOk())
//                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeFieldAndValue(witem,
                                "typebindtest", "Book", "dc.identifier.isbn", null))));

        // Now we test that the validate process does NOT strip out ISBN metadata while it's analysing the
        // Book Chapter input config, even though that <type-bind> won't match the current item type (Book)
        patchBody = getPatchContent(updateOperations);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        // Check this - we should now match an item with the expected type and the test ISBN
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeFieldAndValue(witem, "typebindtest",
                                "Book", "dc.identifier.isbn", testIsbnString))));

        // Verify that the metadata is persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeFieldAndValue(witem, "typebindtest",
                                "Book","dc.identifier.isbn", testIsbnString))));

        // Switch type to "Book chapter" - this is also bound to ISBN in a second configuration of the field
        // And should allow us to preserve the ISBN that was set while the type was Book
        updateType = new ArrayList<>();
        typeValues = new ArrayList<>();
        value = new HashMap<String, String>();
        value.put("value", "Book chapter");
        typeValues.add(value);
        updateType.add(new AddOperation("/sections/typebindtest/dc.type", typeValues));
        patchBody = getPatchContent(updateType);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        // Check this - we should now match an item with the expected type and no ISBN
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeFieldAndValue(witem,"typebindtest",
                                "Book chapter", "dc.identifier.isbn", testIsbnString))));

        // Fetch workspace item and confirm type has persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$",
                        Matchers.is(WorkspaceItemMatcher.matchItemWithTypeFieldAndValue(witem,
                                "typebindtest", "Book chapter", "dc.identifier.isbn", testIsbnString))));

        // Submit the workspace item to complete the deposit (as there is no workflow configured) and ensure a
        // successful result with no validation errors
        getClient(authToken)
                .perform(post(BASE_REST_SERVER_URL + "/api/workflow/workflowitems")
                        .content("/api/submission/workspaceitems/" + witem.getID())
                        .contentType(textUriContentType))
                .andExpect(status().isCreated());
    }

    @Test
    public void patchUpdateMetadataForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson eperson1 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson1@mail.com")
                .withPassword("qwerty01")
                .build();

        EPerson eperson2 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson2@mail.com")
                .withPassword("qwerty02")
                .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        context.setCurrentUser(eperson1);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2019-01-01")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        List<Operation> updateIssueDate = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "2020-01-01");
        updateIssueDate.add(new ReplaceOperation("/sections/traditionalpageone/dc.date.issued/0", value));

        String patchBody = getPatchContent(updateIssueDate);
        String tokenEperson2 = getAuthToken(eperson2.getEmail(), "qwerty02");
        getClient(tokenEperson2).perform(patch("/api/submission/workspaceitems/" + witem.getID())
            .content(patchBody)
            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isForbidden());

        String tokenEperson1 = getAuthToken(eperson1.getEmail(), "qwerty01");
        getClient(tokenEperson1).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$",
                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject
                               (witem, "Workspace Item 1", "2019-01-01", "ExtraEntry"))));
    }

    @Test
    public void patchReplaceMetadataOnItemStillInSubmissionTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        context.setCurrentUser(eperson);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        List<Operation> updateTitle = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "New Title");
        updateTitle.add(new ReplaceOperation("/metadata/dc.title/0", value));

        String patchBody = getPatchContent(updateTitle);
        UUID idItem = witem.getItem().getID();

        // Verify submitter cannot modify metadata via item PATCH. They must use submission forms.
        String tokenEperson = getAuthToken(eperson.getEmail(), password);
        getClient(tokenEperson).perform(patch("/api/core/items/" + idItem)
            .content(patchBody)
            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isForbidden());

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/core/items/" + idItem))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", Matchers.is(ItemMatcher.matchItemWithTitleAndDateIssued
                  (witem.getItem(), "Workspace Item 1", "2017-10-17"))));
    }

    @Test
    public void patchAddMetadataOnItemStillInSubmissionTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        context.setCurrentUser(eperson);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        List<Operation> addIssueDate = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "2017-10-17");
        addIssueDate.add(new ReplaceOperation("/metadata/dc.date.issued/0", value));

        String patchBody = getPatchContent(addIssueDate);
        UUID idItem = witem.getItem().getID();

        // Verify submitter cannot modify metadata via item PATCH. They must use submission forms.
        String tokenEperson = getAuthToken(eperson.getEmail(), password);
        getClient(tokenEperson).perform(patch("/api/core/items/" + idItem)
            .content(patchBody)
            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isForbidden());

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/core/items/" + idItem))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasJsonPath("$.metadata", allOf(
              matchMetadata("dc.title", "Workspace")))))
        .andExpect(jsonPath("$.metadata.['dc.date.issued']").doesNotExist());
    }

    @Test
    public void patchUpdateMetadataUnAuthenticatedTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson eperson1 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson1@mail.com")
                .withPassword("qwerty01")
                .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        context.setCurrentUser(eperson1);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2019-01-01")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        List<Operation> updateIssueDate = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "2020-01-01");
        updateIssueDate.add(new ReplaceOperation("/sections/traditionalpageone/dc.date.issued/0", value));

        String patchBody = getPatchContent(updateIssueDate);
        getClient().perform(patch("/api/submission/workspaceitems/" + witem.getID())
            .content(patchBody)
            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isUnauthorized());

        String tokenEperson1 = getAuthToken(eperson1.getEmail(), "qwerty01");
        getClient(tokenEperson1).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$",
                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject
                               (witem, "Workspace Item 1", "2019-01-01", "ExtraEntry"))));
    }

    @Test
    public void patchRemoveMetadataOnItemStillInSubmissionTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        context.setCurrentUser(eperson);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace title")
                .withIssueDate("2017-10-17")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        List<Operation> removeTitle = new ArrayList<Operation>();
        removeTitle.add(new RemoveOperation("/metadata/dc.title/0"));

        String patchBody = getPatchContent(removeTitle);
        UUID idItem = witem.getItem().getID();

        // Verify submitter cannot modify metadata via item PATCH. They must use submission forms.
        String tokenEperson = getAuthToken(eperson.getEmail(), password);
        getClient(tokenEperson).perform(patch("/api/core/items/" + idItem)
            .content(patchBody)
            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isForbidden());

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/core/items/" + idItem))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasJsonPath("$.metadata", allOf(
              matchMetadata("dc.title", "Workspace title"),
              matchMetadata("dc.date.issued", "2017-10-17")))));
    }

    @Test
    /**
     * Test delete of a metadata
     *
     * @throws Exception
     */
    public void patchDeleteMetadataTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();
        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .withSubject("ExtraEntry")
                .grantLicense()
                .build();

        WorkspaceItem witemMultipleSubjects = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .withSubject("Subject1")
                .withSubject("Subject2")
                .withSubject("Subject3")
                .withSubject("Subject4")
                .grantLicense()
                .build();

        WorkspaceItem witemWithTitleDateAndSubjects = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .withSubject("Subject1")
                .withSubject("Subject2")
                .withSubject("Subject3")
                .withSubject("Subject4")
                .grantLicense()
                .build();

        context.restoreAuthSystemState();

        // try to remove the title
        List<Operation> removeTitle = new ArrayList<Operation>();
        removeTitle.add(new RemoveOperation("/sections/traditionalpageone/dc.title/0"));

        String patchBody = getPatchContent(removeTitle);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors[?(@.message=='error.validation.required')]",
                                contains(hasJsonPath("$.paths",
                                        contains(
                                                hasJsonPath("$",
                                                        Matchers.is("/sections/traditionalpageone/dc.title")))))))
                            .andExpect(jsonPath("$",
                                    // check the new title and untouched values
                                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                                            null, "2017-10-17", "ExtraEntry"))));

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors[?(@.message=='error.validation.required')]",
                    contains(
                            hasJsonPath("$.paths", contains(
                                    hasJsonPath("$", Matchers.is("/sections/traditionalpageone/dc.title"))
                            )))))
            .andExpect(jsonPath("$",
                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                            null, "2017-10-17", "ExtraEntry"))))
        ;

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        // try to remove a metadata in a specific position
        List<Operation> removeMidSubject = new ArrayList<Operation>();
        removeMidSubject.add(new RemoveOperation("/sections/traditionalpagetwo/dc.subject/1"));

        patchBody = getPatchContent(removeMidSubject);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witemMultipleSubjects.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value", is("Subject1")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value", is("Subject3")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][2].value", is("Subject4")))
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witemMultipleSubjects.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value", is("Subject1")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value", is("Subject3")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][2].value", is("Subject4")))
        ;

        List<Operation> removeFirstSubject = new ArrayList<Operation>();
        removeFirstSubject.add(new RemoveOperation("/sections/traditionalpagetwo/dc.subject/0"));

        patchBody = getPatchContent(removeFirstSubject);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witemMultipleSubjects.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value", is("Subject3")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value", is("Subject4")))
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witemMultipleSubjects.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value", is("Subject3")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value", is("Subject4")))
        ;

        List<Operation> removeLastSubject = new ArrayList<Operation>();
        removeLastSubject.add(new RemoveOperation("/sections/traditionalpagetwo/dc.subject/1"));

        patchBody = getPatchContent(removeLastSubject);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witemMultipleSubjects.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value", is("Subject3")))
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witemMultipleSubjects.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value", is("Subject3")))
        ;

        List<Operation> removeFinalSubject = new ArrayList<Operation>();
        removeFinalSubject.add(new RemoveOperation("/sections/traditionalpagetwo/dc.subject/0"));

        patchBody = getPatchContent(removeFinalSubject);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witemMultipleSubjects.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject']").doesNotExist())
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witemMultipleSubjects.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject']").doesNotExist())
        ;

        // remove all the subjects with a single operation
        List<Operation> removeSubjectsAllAtOnce = new ArrayList<Operation>();
        removeSubjectsAllAtOnce.add(new RemoveOperation("/sections/traditionalpagetwo/dc.subject"));

        patchBody = getPatchContent(removeSubjectsAllAtOnce);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witemWithTitleDateAndSubjects.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject']").doesNotExist())
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witemWithTitleDateAndSubjects.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject']").doesNotExist())
        ;
    }

    @Test
    public void patchDeleteMetadataForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson eperson1 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson1@mail.com")
                .withPassword("qwerty01")
                .build();

        EPerson eperson2 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson2@mail.com")
                .withPassword("qwerty02")
                .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        context.setCurrentUser(eperson1);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2019-01-01")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        List<Operation> deleteIssueDate = new ArrayList<Operation>();
        deleteIssueDate.add(new RemoveOperation("/sections/traditionalpageone/dc.date.issued/0"));

        String patchBody = getPatchContent(deleteIssueDate);
        String tokenEperson2 = getAuthToken(eperson2.getEmail(), "qwerty02");
        getClient(tokenEperson2).perform(patch("/api/submission/workspaceitems/" + witem.getID())
            .content(patchBody)
            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isForbidden());

        String tokenEperson1 = getAuthToken(eperson1.getEmail(), "qwerty01");
        getClient(tokenEperson1).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$",
                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject
                               (witem, "Workspace Item 1", "2019-01-01", "ExtraEntry"))));
    }

    @Test
    public void patchDeleteMetadataUnAuthenticatedTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson eperson1 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson1@mail.com")
                .withPassword("qwerty01")
                .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        context.setCurrentUser(eperson1);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2019-01-01")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        List<Operation> deleteIssueDate = new ArrayList<Operation>();
        deleteIssueDate.add(new RemoveOperation("/sections/traditionalpageone/dc.date.issued/0"));

        String patchBody = getPatchContent(deleteIssueDate);
        getClient().perform(patch("/api/submission/workspaceitems/" + witem.getID())
            .content(patchBody)
            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isUnauthorized());

        String tokenEperson1 = getAuthToken(eperson1.getEmail(), "qwerty01");
        getClient(tokenEperson1).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$",
                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject
                               (witem, "Workspace Item 1", "2019-01-01", "ExtraEntry"))));
    }

    @Test
    /**
     * Test the addition of metadata
     *
     * @throws Exception
     */
    public void patchAddMetadataTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();
        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withIssueDate("2017-10-17")
                .withSubject("ExtraEntry")
                .grantLicense()
                .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        // try to add the title
        List<Operation> operations = new ArrayList<Operation>();
        // create a list of values to use in add operation
        List<Map<String, String>> titelValues = new ArrayList<Map<String, String>>();
        List<Map<String, String>> uriValues = new ArrayList<Map<String, String>>();
        Map<String, String> value = new HashMap<String, String>();
        Map<String, String> value2 = new HashMap<String, String>();
        value.put("value", "New Title");
        value2.put("value", "https://www.dspace.org");
        titelValues.add(value);
        uriValues.add(value2);
        operations.add(new AddOperation("/sections/traditionalpageone/dc.title", titelValues));
        operations.add(new AddOperation("/sections/traditionalpageone/dc.identifier.uri", uriValues));

        String patchBody = getPatchContent(operations);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$",
                                    // check if the new title if back and the other values untouched
                                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                                            "New Title", "2017-10-17", "ExtraEntry"))))
                            .andExpect(jsonPath("$", Matchers.allOf(
                                    hasJsonPath("$.sections.traditionalpageone['dc.identifier.uri'][0].value",
                                             is("https://www.dspace.org")))));

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$",
                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                            "New Title", "2017-10-17", "ExtraEntry"))))
            .andExpect(jsonPath("$", Matchers.allOf(
                    hasJsonPath("$.sections.traditionalpageone['dc.identifier.uri'][0].value",
                             is("https://www.dspace.org")))))
        ;
    }

    @Test
    /**
     * Test the addition of metadata of a null value
     *
     * @throws Exception
     */
    public void patchAddMetadataNullValueTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();
        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withIssueDate("2017-10-17")
                .withSubject("ExtraEntry")
                .grantLicense()
                .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        // try to add the title
        List<Operation> operations = new ArrayList<Operation>();
        // create a list of values to use in add operation
        List<Map<String, String>> titelValues = new ArrayList<Map<String, String>>();
        List<Map<String, String>> uriValues = new ArrayList<Map<String, String>>();
        Map<String, String> value = new HashMap<String, String>();
        Map<String, String> value2 = new HashMap<String, String>();
        value.put("value", "New Title");
        value2.put("value", null);
        titelValues.add(value);
        uriValues.add(value2);
        operations.add(new AddOperation("/sections/traditionalpageone/dc.title", titelValues));
        operations.add(new AddOperation("/sections/traditionalpageone/dc.identifier.uri", uriValues));

        String patchBody = getPatchContent(operations);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$",
                                    // check if the new title if back and the other values untouched
                                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                                            "New Title", "2017-10-17", "ExtraEntry"))))
                            .andExpect(jsonPath("$", JsonPathMatchers
                                    .hasNoJsonPath("$.sections.traditionalpageone['dc.identifier.uri']")));


        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$",
                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                            "New Title", "2017-10-17", "ExtraEntry"))))
            .andExpect(jsonPath("$", JsonPathMatchers
                    .hasNoJsonPath("$.sections.traditionalpageone['dc.identifier.uri']")))
        ;
    }

    @Test
    public void patchAddMetadataUpdateExistValueTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson eperson1 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson1@mail.com")
                .withPassword("qwerty01")
                .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        context.setCurrentUser(eperson1);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Workspace Item 1")
                .withIssueDate("2017-10-17")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        List<Operation> addTitle = new ArrayList<Operation>();
        List<Map<String, String>> values = new ArrayList<Map<String, String>>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "New Title");
        values.add(value);
        addTitle.add(new AddOperation("/sections/traditionalpageone/dc.title", values));

        String patchBody = getPatchContent(addTitle);
        String authToken = getAuthToken(eperson1.getEmail(), "qwerty01");
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
            .content(patchBody)
            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isOk());

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$",
                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                            "New Title", "2017-10-17", "ExtraEntry"))))
        ;
    }

    @Test
    public void patchAddMetadataUnAuthenticatedTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withIssueDate("2020-01-13")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        List<Operation> addTitle = new ArrayList<Operation>();
        List<Map<String, String>> values = new ArrayList<Map<String, String>>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "New Title");
        values.add(value);
        addTitle.add(new AddOperation("/sections/traditionalpageone/dc.title", values));

        String patchBody = getPatchContent(addTitle);
        getClient().perform(patch("/api/submission/workspaceitems/" + witem.getID())
                   .content(patchBody)
                   .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                   .andExpect(status().isUnauthorized());

        String authToken = getAuthToken(admin.getEmail(), password);
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$",
                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject
                               (witem, null, "2020-01-13", "ExtraEntry"))));
    }

    @Test
    public void patchAddMetadataForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson eperson1 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson1@mail.com")
                .withPassword("qwerty01")
                .build();

        EPerson eperson2 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson2@mail.com")
                .withPassword("qwerty02")
                .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        context.setCurrentUser(eperson1);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withIssueDate("2019-11-25")
                .withSubject("ExtraEntry")
                .build();

        context.restoreAuthSystemState();

        List<Operation> addTitle = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "New Title");
        addTitle.add(new AddOperation("/sections/traditionalpageone/dc.title", value));

        String patchBody = getPatchContent(addTitle);
        String tokenEperson2 = getAuthToken(eperson2.getEmail(), "qwerty02");
        getClient(tokenEperson2).perform(patch("/api/submission/workspaceitems/" + witem.getID())
            .content(patchBody)
            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isForbidden());

        String tokenEperson1 = getAuthToken(eperson1.getEmail(), "qwerty01");
        getClient(tokenEperson1).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$",
                    Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject
                               (witem, null, "2019-11-25", "ExtraEntry"))));
    }

    @Test
    /**
     * Test the addition of metadata
     *
     * @throws Exception
     */
    public void patchAddMultipleMetadataValuesTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();
        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem")
                .withIssueDate("2017-10-17")
                .grantLicense()
                .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        // try to add multiple subjects at once
        List<Operation> addSubjects = new ArrayList<Operation>();
        // create a list of values to use in add operation
        List<Map<String, String>> values = new ArrayList<Map<String, String>>();
        Map<String, String> value1 = new HashMap<String, String>();
        value1.put("value", "Subject1");
        Map<String, String> value2 = new HashMap<String, String>();
        value2.put("value", "Subject2");
        values.add(value1);
        values.add(value2);

        addSubjects.add(new AddOperation("/sections/traditionalpagetwo/dc.subject", values));

        String patchBody = getPatchContent(addSubjects);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value",
                                    is("Subject1")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value",
                                    is("Subject2")))
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value", is("Subject1")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value", is("Subject2")))
        ;

        // add a subject in the first position
        List<Operation> addFirstSubject = new ArrayList<Operation>();
        Map<String, String> firstSubject = new HashMap<String, String>();
        firstSubject.put("value", "First Subject");

        addFirstSubject.add(new AddOperation("/sections/traditionalpagetwo/dc.subject/0", firstSubject));

        patchBody = getPatchContent(addFirstSubject);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value",
                                    is("First Subject")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value",
                                    is("Subject1")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][2].value",
                                    is("Subject2")))
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value", is("First Subject")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value", is("Subject1")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][2].value", is("Subject2")))
        ;

        // add a subject in a central position
        List<Operation> addMidSubject = new ArrayList<Operation>();
        Map<String, String> midSubject = new HashMap<String, String>();
        midSubject.put("value", "Mid Subject");

        addMidSubject.add(new AddOperation("/sections/traditionalpagetwo/dc.subject/2", midSubject));

        patchBody = getPatchContent(addMidSubject);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value",
                                    is("First Subject")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value",
                                    is("Subject1")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][2].value",
                                    is("Mid Subject")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][3].value",
                                    is("Subject2")))
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value", is("First Subject")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value", is("Subject1")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][2].value", is("Mid Subject")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][3].value", is("Subject2")))
        ;

        // append a last subject without specifying the index
        List<Operation> addLastSubject = new ArrayList<Operation>();
        Map<String, String> lastSubject = new HashMap<String, String>();
        lastSubject.put("value", "Last Subject");

        addLastSubject.add(new AddOperation("/sections/traditionalpagetwo/dc.subject/4", lastSubject));

        patchBody = getPatchContent(addLastSubject);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value",
                                    is("First Subject")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value",
                                    is("Subject1")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][2].value",
                                    is("Mid Subject")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][3].value",
                                    is("Subject2")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][4].value",
                                    is("Last Subject")))
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value", is("First Subject")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value", is("Subject1")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][2].value", is("Mid Subject")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][3].value", is("Subject2")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][4].value", is("Last Subject")))
        ;

        // append a last subject without specifying the index
        List<Operation> addFinalSubject = new ArrayList<Operation>();
        Map<String, String> finalSubject = new HashMap<String, String>();
        finalSubject.put("value", "Final Subject");

        addFinalSubject.add(new AddOperation("/sections/traditionalpagetwo/dc.subject/-", finalSubject));

        patchBody = getPatchContent(addFinalSubject);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value",
                                    is("First Subject")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value",
                                    is("Subject1")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][2].value",
                                    is("Mid Subject")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][3].value",
                                    is("Subject2")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][4].value",
                                    is("Last Subject")))
                            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][5].value",
                                    is("Final Subject")))
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][0].value", is("First Subject")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][1].value", is("Subject1")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][2].value", is("Mid Subject")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][3].value", is("Subject2")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][4].value", is("Last Subject")))
            .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject'][5].value", is("Final Subject")))
        ;
    }

    @Test
    /**
     * Test moving a workspaceitem into a different Collection.
     */
    public void patchMoveWorkspaceItemToDifferentCollection() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        EPerson eperson1 = EPersonBuilder.createEPerson(context)
            .withEmail("eperson1@mail.com")
            .withPassword(password)
            .build();
        EPerson eperson2 = EPersonBuilder.createEPerson(context)
            .withEmail("eperson2@mail.com")
            .withPassword(password)
            .build();
        String authToken = getAuthToken(eperson1.getEmail(), password);

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1")
            .withSubmitterGroup(eperson1)
            .build();
        Collection col2 = CollectionBuilder.createCollection(context, parentCommunity)
            .withSubmitterGroup(eperson1)
            .withName("Collection 2")
            .build();
        Collection col3 = CollectionBuilder.createCollection(context, parentCommunity)
            .withSubmitterGroup(eperson2)
            .withName("Collection 3")
            .build();

        context.setCurrentUser(eperson1);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
            .withTitle("Workspace Item")
            .withIssueDate("2019-11-25")
            .withSubject("ExtraEntry")
            .grantLicense()
            .build();
        context.restoreAuthSystemState();

        // Test simple move operation to col2
        List<Operation> operations = new ArrayList<Operation>();
        operations.add(new ReplaceOperation("/sections/collection", col2.getID()));
        String patchBody = getPatchContent(operations);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .param("embed", "collection")
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$._embedded.collection.id", is(col2.getID().toString())));
        // Test move operation to col3, where eperson1 has no submitter rights (expecting forbidden)
        operations = new ArrayList<Operation>();
        operations.add(new ReplaceOperation("/sections/collection", col3.getID()));
        patchBody = getPatchContent(operations);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isForbidden());
    }

    @Test
    /**
     * Test the acceptance of the deposit license
     *
     * @throws Exception
     */
    public void patchAcceptLicenseTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();
        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem")
                .withIssueDate("2017-10-17")
                .build();

        WorkspaceItem witem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem 2")
                .withIssueDate("2017-10-17")
                .build();

        WorkspaceItem witem3 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem 3")
                .withIssueDate("2017-10-17")
                .build();

        WorkspaceItem witem4 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem 4")
                .withIssueDate("2017-10-17")
                .build();

        context.restoreAuthSystemState();

        // check that our workspaceitems come without a license (all are build in the same way, just check the first)
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.license.granted",
                    is(false)))
            .andExpect(jsonPath("$.sections.license.acceptanceDate").isEmpty())
            .andExpect(jsonPath("$.sections.license.url").isEmpty())
        ;

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        // try to grant the license with an add operation
        List<Operation> addGrant = new ArrayList<Operation>();
        addGrant.add(new AddOperation("/sections/license/granted", true));

        String patchBody = getPatchContent(addGrant);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.license.granted",
                                    is(true)))
                            .andExpect(jsonPath("$.sections.license.acceptanceDate").isNotEmpty())
                            .andExpect(jsonPath("$.sections.license.url").isNotEmpty())
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.license.granted",
                    is(true)))
            .andExpect(jsonPath("$.sections.license.acceptanceDate").isNotEmpty())
            .andExpect(jsonPath("$.sections.license.url").isNotEmpty())
        ;

        // try to grant the license with an add operation supplying a string instead than a boolean
        List<Operation> addGrantString = new ArrayList<Operation>();
        addGrantString.add(new AddOperation("/sections/license/granted", "true"));

        patchBody = getPatchContent(addGrantString);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem2.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.license.granted",
                                    is(true)))
                            .andExpect(jsonPath("$.sections.license.acceptanceDate").isNotEmpty())
                            .andExpect(jsonPath("$.sections.license.url").isNotEmpty())
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem2.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.license.granted",
                    is(true)))
            .andExpect(jsonPath("$.sections.license.acceptanceDate").isNotEmpty())
            .andExpect(jsonPath("$.sections.license.url").isNotEmpty())
        ;

        // try to grant the license with a replace operation
        List<Operation> replaceGrant = new ArrayList<Operation>();
        replaceGrant.add(new ReplaceOperation("/sections/license/granted", true));

        patchBody = getPatchContent(replaceGrant);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem3.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.license.granted",
                                    is(true)))
                            .andExpect(jsonPath("$.sections.license.acceptanceDate").isNotEmpty())
                            .andExpect(jsonPath("$.sections.license.url").isNotEmpty())
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem3.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.license.granted",
                    is(true)))
            .andExpect(jsonPath("$.sections.license.acceptanceDate").isNotEmpty())
            .andExpect(jsonPath("$.sections.license.url").isNotEmpty())
        ;

        // try to grant the license with a replace operation supplying a string
        List<Operation> replaceGrantString = new ArrayList<Operation>();
        replaceGrant.add(new ReplaceOperation("/sections/license/granted", "true"));

        patchBody = getPatchContent(replaceGrant);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem4.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$.sections.license.granted",
                                    is(true)))
                            .andExpect(jsonPath("$.sections.license.acceptanceDate").isNotEmpty())
                            .andExpect(jsonPath("$.sections.license.url").isNotEmpty())
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem4.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.sections.license.granted",
                    is(true)))
            .andExpect(jsonPath("$.sections.license.acceptanceDate").isNotEmpty())
            .andExpect(jsonPath("$.sections.license.url").isNotEmpty())
        ;
    }

    @Test
    /**
     * Test the reject of the deposit license
     *
     * @throws Exception
     */
    public void patchRejectLicenseTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();
        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem")
                .withIssueDate("2017-10-17")
                .grantLicense()
                .build();

        WorkspaceItem witem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem 2")
                .withIssueDate("2017-10-17")
                .grantLicense()
                .build();

        WorkspaceItem witem3 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem 3")
                .withIssueDate("2017-10-17")
                .grantLicense()
                .build();

        WorkspaceItem witem4 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem 4")
                .withIssueDate("2017-10-17")
                .grantLicense()
                .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        // check that our workspaceitems come with a license (all are build in the same way, just check the first)
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.license.granted",
                    is(true)))
            .andExpect(jsonPath("$.sections.license.acceptanceDate").isNotEmpty())
            .andExpect(jsonPath("$.sections.license.url").isNotEmpty())
        ;

        // try to reject the license with an add operation
        List<Operation> addGrant = new ArrayList<Operation>();
        addGrant.add(new AddOperation("/sections/license/granted", false));

        String patchBody = getPatchContent(addGrant);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(
                                jsonPath(

                                    LICENSE_ERROR_MESSAGE_PATH,
                                    contains(
                                        hasJsonPath(
                                            "$.paths",
                                            contains(hasJsonPath("$", is("/sections/license")))
                                        )
                                    )
                                )
                            )
                            .andExpect(jsonPath("$.sections.license.granted",
                                    is(false)))
                            .andExpect(jsonPath("$.sections.license.acceptanceDate").isEmpty())
                            .andExpect(jsonPath("$.sections.license.url").isEmpty())
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
                            .andExpect(jsonPath(LICENSE_ERROR_MESSAGE_PATH,
                                                contains(hasJsonPath("$.paths", contains(
                                                    hasJsonPath("$", is("/sections/license")))))))
            .andExpect(jsonPath("$.sections.license.granted",
                    is(false)))
            .andExpect(jsonPath("$.sections.license.acceptanceDate").isEmpty())
            .andExpect(jsonPath("$.sections.license.url").isEmpty())
        ;

        // try to reject the license with an add operation supplying a string instead than a boolean
        List<Operation> addGrantString = new ArrayList<Operation>();
        addGrantString.add(new AddOperation("/sections/license/granted", "false"));

        patchBody = getPatchContent(addGrantString);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem2.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath(LICENSE_ERROR_MESSAGE_PATH,
                                                contains(
                                                    hasJsonPath("$.paths",
                                                                contains(hasJsonPath("$", is("/sections/license"))))
                                                )
                            ))
                            .andExpect(jsonPath("$.sections.license.granted",
                                    is(false)))
                            .andExpect(jsonPath("$.sections.license.acceptanceDate").isEmpty())
                            .andExpect(jsonPath("$.sections.license.url").isEmpty())
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem2.getID()))
            .andExpect(status().isOk())
                            .andExpect(jsonPath(LICENSE_ERROR_MESSAGE_PATH,
                                                contains(hasJsonPath("$.paths", contains(
                                                    hasJsonPath("$", is("/sections/license")))))))
            .andExpect(jsonPath("$.sections.license.granted",
                    is(false)))
            .andExpect(jsonPath("$.sections.license.acceptanceDate").isEmpty())
            .andExpect(jsonPath("$.sections.license.url").isEmpty())
        ;

        // try to reject the license with a replace operation
        List<Operation> replaceGrant = new ArrayList<Operation>();
        replaceGrant.add(new ReplaceOperation("/sections/license/granted", false));

        patchBody = getPatchContent(replaceGrant);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem3.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath(LICENSE_ERROR_MESSAGE_PATH,
                                                contains(
                                                    hasJsonPath("$.paths",
                                                                contains(hasJsonPath("$", is("/sections/license")))
                                                    )
                                                )
                            ))
                            .andExpect(jsonPath("$.sections.license.granted",
                                    is(false)))
                            .andExpect(jsonPath("$.sections.license.acceptanceDate").isEmpty())
                            .andExpect(jsonPath("$.sections.license.url").isEmpty())
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem3.getID()))
            .andExpect(status().isOk())
                            .andExpect(jsonPath(LICENSE_ERROR_MESSAGE_PATH,
                                                contains(
                                                    hasJsonPath("$.paths",
                                                                contains(hasJsonPath("$", is("/sections/license")))
                                                    )
                                                )
                            ))
            .andExpect(jsonPath("$.sections.license.granted",
                    is(false)))
            .andExpect(jsonPath("$.sections.license.acceptanceDate").isEmpty())
            .andExpect(jsonPath("$.sections.license.url").isEmpty())
        ;

        // try to reject the license with a replace operation supplying a string
        List<Operation> replaceGrantString = new ArrayList<Operation>();
        replaceGrant.add(new ReplaceOperation("/sections/license/granted", "false"));

        patchBody = getPatchContent(replaceGrant);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem4.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath(LICENSE_ERROR_MESSAGE_PATH,
                                                contains(
                                                    hasJsonPath(
                                                        "$.paths",
                                                        contains(hasJsonPath("$", is("/sections/license")))
                                                    )
                                                )
                            ))
                            .andExpect(jsonPath("$.sections.license.granted",
                                    is(false)))
                            .andExpect(jsonPath("$.sections.license.acceptanceDate").isEmpty())
                            .andExpect(jsonPath("$.sections.license.url").isEmpty())
        ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem4.getID()))
            .andExpect(status().isOk())
                            .andExpect(jsonPath(LICENSE_ERROR_MESSAGE_PATH,
                                                contains(hasJsonPath("$.paths", contains(
                                                    hasJsonPath("$", is("/sections/license")))))))
            .andExpect(jsonPath("$.sections.license.granted",
                    is(false)))
            .andExpect(jsonPath("$.sections.license.acceptanceDate").isEmpty())
            .andExpect(jsonPath("$.sections.license.url").isEmpty())
        ;

    }

    @Test
    /**
     * Test update of bitstream metadata in the upload section
     *
     * @throws Exception
     */
    public void patchUploadTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        String authToken = getAuthToken(eperson.getEmail(), password);

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem")
                .withIssueDate("2017-10-17")
                .withFulltext("simple-article.pdf", "/local/path/simple-article.pdf", pdf)
                .build();

        context.restoreAuthSystemState();

        // check the file metadata
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.source'][0].value",
                    is("/local/path/simple-article.pdf")))
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                    is("simple-article.pdf")))
        ;

        // try to change the filename and add a description
        List<Operation> addOpts = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "newfilename.pdf");
        Map<String, String> valueDesc  = new HashMap<String, String>();
        valueDesc.put("value", "Description");
        List valueDescs = new ArrayList();
        valueDescs.add(valueDesc);
        addOpts.add(new AddOperation("/sections/upload/files/0/metadata/dc.title/0", value));
        addOpts.add(new AddOperation("/sections/upload/files/0/metadata/dc.description", valueDescs));

        String patchBody = getPatchContent(addOpts);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            // is the source still here?
                            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.source'][0].value",
                                    is("/local/path/simple-article.pdf")))
                            // check the new filename
                            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                                    is("newfilename.pdf")))
                            // check the description
                            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.description'][0].value",
                                    is("Description")))
        ;

        // check that changes persist
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.source'][0].value",
                    is("/local/path/simple-article.pdf")))
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                    is("newfilename.pdf")))
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.description'][0].value",
                    is("Description")))
        ;

        // try to remove the description
        List<Operation> removeOpts = new ArrayList<Operation>();
        removeOpts.add(new RemoveOperation("/sections/upload/files/0/metadata/dc.description"));

        patchBody = getPatchContent(removeOpts);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            // check the filename still here
                            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                                    is("newfilename.pdf")))
                            // check the removed description
                            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.description']").doesNotExist())
        ;

        // check that changes persist
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.source'][0].value",
                    is("/local/path/simple-article.pdf")))
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                    is("newfilename.pdf")))
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.description']").doesNotExist())        ;

        // try to update the filename with an update opt
        List<Operation> updateOpts = new ArrayList<Operation>();
        Map<String, String> updateValue = new HashMap<String, String>();
        updateValue.put("value", "another-filename.pdf");
        updateOpts.add(new ReplaceOperation("/sections/upload/files/0/metadata/dc.title/0", updateValue));

        patchBody = getPatchContent(updateOpts);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            // check the filename still here
                            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                                    is("another-filename.pdf")))
        ;

        // check that changes persist
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                    is("another-filename.pdf")))
        ;
    }

    @Test
    public void patchUploadAddAndRemoveAccessConditionTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();

        Collection collection1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, collection1)
                .withTitle("Test WorkspaceItem")
                .withIssueDate("2019-10-01")
                .withFulltext("simple-article.pdf", "/local/path/simple-article.pdf", pdf)
                .build();

        context.restoreAuthSystemState();

        // date in YYYY-MM-DD format
        DateTimeFormatter dateFmt = DateTimeFormatter.ISO_LOCAL_DATE;
        String startDateStr = dateFmt.format(LocalDate.now());

        // create a list of values to use in add operation
        List<Operation> addAccessCondition = new ArrayList<>();
        Map<String, String> value = new HashMap<>();
        value.put("name", "embargo");
        value.put("startDate", startDateStr);
        addAccessCondition.add(new AddOperation("/sections/upload/files/0/accessConditions/-", value));

        String patchBody = getPatchContent(addAccessCondition);
        String authToken = getAuthToken(eperson.getEmail(), password);

        getClient(authToken)
            .perform(
                patch("/api/submission/workspaceitems/" + witem.getID())
                    .content(patchBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
            )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("embargo")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate", is(startDateStr)))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", nullValue()));

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("embargo")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate", is(startDateStr)))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", nullValue()));

        // create a list of values to use in remove operation
        List<Operation> removeAccessCondition = new ArrayList<>();
        removeAccessCondition.add(new RemoveOperation("/sections/upload/files/0/accessConditions"));

        // remove and verify that access conditions are removed
        String patchReplaceBody = getPatchContent(removeAccessCondition);
        getClient(authToken)
            .perform(
                patch("/api/submission/workspaceitems/" + witem.getID())
                    .content(patchReplaceBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
            )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", empty()));

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", empty()));
    }

    @Test
    /**
     * Test the upload of files in the upload over section
     *
     * @throws Exception
     */
    public void uploadTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem")
                .withIssueDate("2017-10-17")
                .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        final MockMultipartFile pdfFile = new MockMultipartFile("file", "/local/path/simple-article.pdf",
                "application/pdf", pdf);

        context.restoreAuthSystemState();

        // upload the file in our workspaceitem
        getClient(authToken).perform(multipart("/api/submission/workspaceitems/" + witem.getID())
                .file(pdfFile))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                            is("simple-article.pdf")))
                    .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.source'][0].value",
                            is("/local/path/simple-article.pdf")))
        ;

        // check the file metadata
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                    is("simple-article.pdf")))
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.source'][0].value",
                    is("/local/path/simple-article.pdf")))
        ;
    }

    @Test
    public void uploadUnAuthenticatedTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem")
                .withIssueDate("2017-10-17")
                .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        final MockMultipartFile pdfFile = new MockMultipartFile("file", "/local/path/simple-article.pdf",
                "application/pdf", pdf);

        context.restoreAuthSystemState();

        // upload the file in our workspaceitem
        getClient().perform(multipart("/api/submission/workspaceitems/" + witem.getID())
                .file(pdfFile))
                .andExpect(status().isUnauthorized());

        String authToken = getAuthToken(admin.getEmail(), password);
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.upload.files", hasSize(0)));
    }

    @Test
    public void uploadForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson eperson1 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson1@mail.com")
                .withPassword("qwerty01")
                .build();

        EPerson eperson2 = EPersonBuilder.createEPerson(context)
                .withEmail("eperson2@mail.com")
                .withPassword("qwerty02")
                .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        context.setCurrentUser(eperson1);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("WorkspaceItem")
                .withIssueDate("2019-10-27")
                .grantLicense()
                .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        final MockMultipartFile pdfFile = new MockMultipartFile("file", "/local/path/simple-article.pdf",
                "application/pdf", pdf);

        context.restoreAuthSystemState();

        // upload the file in our workspaceitem
        String authToken = getAuthToken(eperson2.getEmail(), "qwerty02");
        getClient(authToken).perform(multipart("/api/submission/workspaceitems/" + witem.getID())
                .file(pdfFile))
                .andExpect(status().isForbidden());

        String authToken2 = getAuthToken(eperson1.getEmail(), "qwerty01");
        getClient(authToken2).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.upload.files", hasSize(0)));
    }

    @Test
    public void createWorkspaceWithFiles_UploadRequired() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
            .withTitle("Test WorkspaceItem")
            .withIssueDate("2017-10-17")
            .grantLicense()
            .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        final MockMultipartFile pdfFile = new MockMultipartFile("file", "/local/path/simple-article.pdf",
            "application/pdf", pdf);

        context.restoreAuthSystemState();
        // upload the file in our workspaceitem
        getClient(authToken).perform(multipart("/api/submission/workspaceitems/" + witem.getID())
            .file(pdfFile))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                is("simple-article.pdf")))
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.source'][0].value",
                is("/local/path/simple-article.pdf")))
        ;

        //Verify there are no errors since file was uploaded (with upload required set to true)
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    public void createWorkspaceWithoutFiles_UploadRequired() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        String authToken = getAuthToken(eperson.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
            .withTitle("Test WorkspaceItem")
            .withIssueDate("2017-10-17")
            .build();

        context.restoreAuthSystemState();
        //Verify there is an error since no file was uploaded (with upload required set to true)
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors").isNotEmpty())
            .andExpect(jsonPath("$.errors[?(@.message=='error.validation.filerequired')]",
                contains(
                    hasJsonPath("$.paths", contains(
                        hasJsonPath("$", Matchers.is("/sections/upload"))
                    )))));
    }

    @Test
    public void createWorkspaceItemFromExternalSources() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();
        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        context.restoreAuthSystemState();

        Integer workspaceItemId = null;
        try {
        // You have to be an admin to create an Item from an ExternalDataObject
        String token = getAuthToken(admin.getEmail(), password);
        MvcResult mvcResult = getClient(token).perform(post("/api/submission/workspaceitems?owningCollection="
                                                                + col1.getID().toString())
                                                           .param("embed", "item")
                                                           .contentType(parseMediaType(TEXT_URI_LIST_VALUE))
                                                           .content("https://localhost:8080/server/api/integration/" +
                                                                        "externalsources/mock/entryValues/one"))
                                            .andExpect(status().isCreated()).andReturn();

        String content = mvcResult.getResponse().getContentAsString();
        Map<String,Object> map = mapper.readValue(content, Map.class);
        workspaceItemId = (Integer) map.get("id");
        String itemUuidString = String.valueOf(((Map) ((Map) map.get("_embedded")).get("item")).get("uuid"));

        getClient(token).perform(get("/api/submission/workspaceitems/" + workspaceItemId)
                        .param("embed", "item"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", Matchers.allOf(
                            hasJsonPath("$.id", is(workspaceItemId)),
                            hasJsonPath("$.type", is("workspaceitem")),
                            hasJsonPath("$._embedded.item", Matchers.allOf(
                                hasJsonPath("$.id", is(itemUuidString)),
                                hasJsonPath("$.uuid", is(itemUuidString)),
                                hasJsonPath("$.type", is("item")),
                                hasJsonPath("$.metadata", Matchers.allOf(
                                    MetadataMatcher.matchMetadata("dc.contributor.author", "Donald, Smith")
                                )))))
                        ));
        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(workspaceItemId);
        }
    }

    @Test
    public void createWorkspaceItemFromExternalSourcesNoOwningCollectionUuidBadRequest() throws Exception {
        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(post("/api/submission/workspaceitems")
                                     .contentType(parseMediaType(
                                         TEXT_URI_LIST_VALUE))
                                     .content("https://localhost:8080/server/api/integration/externalsources/" +
                                                "mock/entryValues/one"))
                        .andExpect(status().isBadRequest());
    }

    @Test
    public void createWorkspaceItemFromExternalSourcesRandomOwningCollectionUuidBadRequest() throws Exception {
        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(post("/api/submission/workspaceitems?owningCollection=" + UUID.randomUUID())
                                     .contentType(parseMediaType(
                                         TEXT_URI_LIST_VALUE))
                                     .content("https://localhost:8080/server/api/integration/externalsources/" +
                                                  "mock/entryValues/one"))
                        .andExpect(status().isBadRequest());
    }

    @Test
    public void createWorkspaceItemFromExternalSourcesWrongUriList() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();
        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(post("/api/submission/workspaceitems?owningCollection="
                                          + col1.getID().toString())
                                     .contentType(parseMediaType(
                                         TEXT_URI_LIST_VALUE))
                                     .content("https://localhost:8080/server/mock/mock/mock/" +
                                                  "mock/entryValues/one")).andExpect(status().isBadRequest());
    }

    @Test
    public void createWorkspaceItemFromExternalSourcesWrongSourceBadRequest() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();
        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(post("/api/submission/workspaceitems?owningCollection="
                                          + col1.getID().toString())
                                     .contentType(parseMediaType(
                                         TEXT_URI_LIST_VALUE))
                                     .content("https://localhost:8080/server/api/integration/externalsources/" +
                                                  "mockWrongSource/entryValues/one"))
                        .andExpect(status().isBadRequest());

    }

    @Test
    public void createWorkspaceItemFromExternalSourcesWrongIdResourceNotFound() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();
        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(post("/api/submission/workspaceitems?owningCollection="
                                          + col1.getID().toString())
                                     .contentType(parseMediaType(
                                         TEXT_URI_LIST_VALUE))
                                     .content("https://localhost:8080/server/api/integration/externalsources/" +
                                                  "mock/entryValues/azeazezaezeaz"))
                        .andExpect(status().is(404));

    }

    @Test
    public void createWorkspaceItemFromExternalSourcesForbidden() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();
        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(post("/api/submission/workspaceitems?owningCollection="
                                          + col1.getID().toString())
                                     .contentType(parseMediaType(
                                         TEXT_URI_LIST_VALUE))
                                     .content("https://localhost:8080/server/api/integration/externalsources/" +
                                                  "mock/entryValues/one"))
                        .andExpect(status().isForbidden());
    }

    @Test
    public void createWorkspaceItemFromExternalSourcesUnauthorized() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();
        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        context.restoreAuthSystemState();

        getClient().perform(post("/api/submission/workspaceitems?owningCollection="
                                     + col1.getID().toString())
                                .contentType(parseMediaType(
                                    TEXT_URI_LIST_VALUE))
                                .content("https://localhost:8080/server/api/integration/externalsources/" +
                                             "mock/entryValues/one"))
                   .andExpect(status().isUnauthorized());
    }

    @Test
    public void createWorkspaceItemFromExternalSourcesNonAdminWithPermission() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();
        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1")
                .withSubmitterGroup(eperson).build();

        context.restoreAuthSystemState();

        Integer workspaceItemId = null;
        AtomicReference<Integer> idRef = new AtomicReference<>();

        try {

        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(post("/api/submission/workspaceitems")
                            .param("embed", "collection")
                            .param("owningCollection", col1.getID().toString())
                            .contentType(parseMediaType(TEXT_URI_LIST_VALUE))
                            .content("https://localhost:8080/server/api/integration/externalsources/" +
                                                          "mock/entryValues/one"))
                            .andExpect(status().isCreated())
                            .andExpect(jsonPath("$._embedded.collection.id", is(col1.getID().toString())))
                            .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(), "$.id")));
        workspaceItemId = idRef.get();

        getClient(token).perform(get("/api/submission/workspaceitems/" + workspaceItemId)
                                    .param("embed", "collection")
                                    .param("embed", "item"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", Matchers.allOf(
            hasJsonPath("$.id", is(workspaceItemId)),
            hasJsonPath("$.type", is("workspaceitem")),
            hasJsonPath("$._embedded.item", Matchers.allOf(
                hasJsonPath("$.metadata", Matchers.allOf(
                    MetadataMatcher.matchMetadata("dc.contributor.author", "Donald, Smith")
            )))),
            hasJsonPath("$._embedded.collection", Matchers.allOf(
                hasJsonPath("$.id", is(col1.getID().toString())
            )))
        )));

        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
        }

    }

    @Test
    public void findByItemUuidTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        //2. a workspace item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Workspace Item 1")
                                                  .withIssueDate("2017-10-17")
                                                  .withAuthor("Smith, Donald").withAuthor("Doe, John")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        context.restoreAuthSystemState();
        String token = getAuthToken(admin.getEmail(), password);
        getClient(token).perform(get("/api/submission/workspaceitems/search/item")
                                .param("uuid", String.valueOf(witem.getItem().getID())))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$",
                                       Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject
                                           (witem, "Workspace Item 1", "2017-10-17",
                                            "ExtraEntry"))));
    }

    @Test
    public void findByItemUuidMissingParameterTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        //2. a workspace item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Workspace Item 1")
                                                  .withIssueDate("2017-10-17")
                                                  .withAuthor("Smith, Donald").withAuthor("Doe, John")
                                                  .withSubject("ExtraEntry")
                                                  .build();
        context.restoreAuthSystemState();
        String token = getAuthToken(admin.getEmail(), password);
        getClient(token).perform(get("/api/submission/workspaceitems/search/item"))
                   .andExpect(status().isBadRequest());
    }

    @Test
    public void findByItemUuidDoesntExistTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item item = ItemBuilder.createItem(context, col1).build();
        //2. a workspace item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Workspace Item 1")
                                                  .withIssueDate("2017-10-17")
                                                  .withAuthor("Smith, Donald").withAuthor("Doe, John")
                                                  .withSubject("ExtraEntry")
                                                  .build();
        context.restoreAuthSystemState();
        String token = getAuthToken(admin.getEmail(), password);
        getClient(token).perform(get("/api/submission/workspaceitems/search/item")
                                .param("uuid", String.valueOf(item.getID())))
                   .andExpect(status().isNoContent());
    }

    @Test
    public void findByItemUuidForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(admin);
        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        //2. a workspace item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Workspace Item 1")
                                                  .withIssueDate("2017-10-17")
                                                  .withAuthor("Smith, Donald").withAuthor("Doe, John")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(get("/api/submission/workspaceitems/search/item")
                                .param("uuid", String.valueOf(witem.getItem().getID())))
                   .andExpect(status().isForbidden());
    }

    @Test
    public void findByItemUuidUnAuthenticatedTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        //2. a workspace item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Workspace Item 1")
                                                  .withIssueDate("2017-10-17")
                                                  .withAuthor("Smith, Donald").withAuthor("Doe, John")
                                                  .withSubject("ExtraEntry")
                                                  .build();
        context.restoreAuthSystemState();
        getClient().perform(get("/api/submission/workspaceitems/search/item")
                                     .param("uuid", String.valueOf(witem.getItem().getID())))
                        .andExpect(status().isUnauthorized());
    }

    @Test
    public void patchAddMetadataOnSectionNotExistentTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                         .withName("Parent Community")
                         .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                          .withName("Sub Community")
                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1)
                         .withName("Collection 1")
                         .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                             .withIssueDate("2019-04-25")
                             .withSubject("ExtraEntry")
                             .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> addTitle = new ArrayList<Operation>();
        List<Map<String, String>> values = new ArrayList<Map<String, String>>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "New Title");
        values.add(value);
        addTitle.add(new AddOperation("/sections/not-existing-section/dc.title", values));

        String patchBody = getPatchContent(addTitle);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isUnprocessableEntity());

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                 .andExpect(status().isOk())
                 .andExpect(jsonPath("$.sections.traditionalpageone['dc.title']").doesNotExist());

    }

    @Test
    public void patchAddMetadataWrongAttributeTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                         .withName("Parent Community")
                         .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                          .withName("Sub Community")
                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1)
                         .withName("Collection 1")
                         .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                             .withIssueDate("2019-04-25")
                             .withSubject("ExtraEntry")
                             .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> addTitle = new ArrayList<Operation>();
        List<Map<String, String>> values = new ArrayList<Map<String, String>>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "New Title");
        values.add(value);
        addTitle.add(new AddOperation("/sections/traditionalpageone/dc.not.existing", values));

        String patchBody = getPatchContent(addTitle);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isUnprocessableEntity());
    }

    @Test
    // try to add Title on tradiotionalpagetwo, but attribute title is placed on tradiotionalpageone
    public void patchAddTitleOnSectionThatNotContainAttributeTitleTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                         .withName("Parent Community")
                         .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                          .withName("Sub Community")
                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1)
                         .withName("Collection 1")
                         .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                             .withIssueDate("2019-11-21")
                             .withSubject("ExtraEntry")
                             .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> addTitle = new ArrayList<Operation>();
        List<Map<String, String>> values = new ArrayList<Map<String, String>>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "New Title");
        values.add(value);
        addTitle.add(new AddOperation("/sections/traditionalpagetwo/dc.title", values));

        String patchBody = getPatchContent(addTitle);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isUnprocessableEntity());

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                 .andExpect(status().isOk())
                 .andExpect(jsonPath("$.sections.traditionalpageone['dc.title']").doesNotExist());
    }

    @Test
    /**
     * Test the metadata extraction step adding an identifier
     *
     * @throws Exception
     */
    public void lookupPubmedMetadataTest() throws Exception {
        context.turnOffAuthorisationSystem();
        //** GIVEN **
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1, "123456789/extraction-test")
                .withName("Collection 1").build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .build();
        WorkspaceItem witem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("This is a test title")
                .build();
        context.restoreAuthSystemState();

        String authToken = getAuthToken(admin.getEmail(), password);

        // try to add the pmid identifier
        List<Operation> addId = new ArrayList<Operation>();
        // create a list of values to use in add operation
        List<Map<String, String>> values = new ArrayList<Map<String, String>>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "18926410");
        values.add(value);
        addId.add(new AddOperation("/sections/traditionalpageone/dc.identifier.other", values));

        String patchBody = getPatchContent(addId);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                    .andExpect(status().isOk())
                    // testing lookup
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.identifier.other'][0].value",
                        is("18926410")))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.title'][0].value",
                        is("Transfer of peanut allergy from the donor to a lung transplant recipient.")))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.date.issued'][0].value",
                        is(Matchers.notNullValue())))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.contributor.author'][0].value",
                        is(Matchers.notNullValue())))
                    .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.description.abstract'][0].value",
                        is(Matchers.notNullValue())))
            ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                .andExpect(status().isOk())
                // testing lookup
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.identifier.other'][0].value",
                    is("18926410")))
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.title'][0].value",
                    is("Transfer of peanut allergy from the donor to a lung transplant recipient.")))
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.date.issued'][0].value",
                    is(Matchers.notNullValue())))
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.contributor.author'][0].value",
                    is(Matchers.notNullValue())))
                .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.description.abstract'][0].value",
                    is(Matchers.notNullValue())))
            ;

        // verify that adding a pmid to a wsitem with already a title metadata will not alter the user input
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem2.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                    .andExpect(status().isOk())
                    // testing lookup
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.identifier.other'][0].value",
                        is("18926410")))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.title'][0].value",
                        is("This is a test title")))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.date.issued'][0].value",
                        is(Matchers.notNullValue())))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.contributor.author'][0].value",
                        is(Matchers.notNullValue())))
                    .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.description.abstract'][0].value",
                        is(Matchers.notNullValue())))
            ;

        // verify that we can remove metadata provided by pubmed
        List<Operation> removeTitle = new ArrayList<Operation>();
        removeTitle.add(new RemoveOperation("/sections/traditionalpageone/dc.title/0"));
        String rmPatchBody = getPatchContent(removeTitle);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem2.getID())
                .content(rmPatchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                    .andExpect(status().isOk())
                    // testing lookup
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.identifier.other'][0].value",
                        is("18926410")))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.title']").doesNotExist())
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.date.issued'][0].value",
                        is(Matchers.notNullValue())))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.contributor.author'][0].value",
                        is(Matchers.notNullValue())))
                    .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.description.abstract'][0].value",
                        is(Matchers.notNullValue())))
            ;
        // verify that if we add more values to the listened metadata the lookup is not triggered again
        // (i.e. the title stays empty)
        List<Operation> addId2 = new ArrayList<Operation>();
        addId2.add(new AddOperation("/sections/traditionalpageone/dc.identifier.other/-", value));

        patchBody = getPatchContent(addId2);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem2.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                    .andExpect(status().isOk())
                    // testing lookup
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.identifier.other'][0].value",
                        is("18926410")))
                    // second copy of the added identifier
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.identifier.other'][1].value",
                            is("18926410")))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.title']").doesNotExist())
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.date.issued'][0].value",
                        is(Matchers.notNullValue())))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.contributor.author'][0].value",
                        is(Matchers.notNullValue())))
                    .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.description.abstract'][0].value",
                        is(Matchers.notNullValue())))
            ;

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem2.getID()))
                .andExpect(status().isOk())
                // testing lookup
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.identifier.other'][0].value",
                    is("18926410")))
                // second copy of the added identifier
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.identifier.other'][1].value",
                        is("18926410")))
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.title']").doesNotExist())
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.date.issued'][0].value",
                    is(Matchers.notNullValue())))
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.contributor.author'][0].value",
                    is(Matchers.notNullValue())))
                .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.description.abstract'][0].value",
                    is(Matchers.notNullValue())))
            ;

    }

    @Test
    public void uploadBibtexFileOnExistingSubmissionTest() throws Exception {
        context.turnOffAuthorisationSystem();
        //** GIVEN **
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1, "123456789/extraction-test")
                .withName("Collection 1").build();
        String authToken = getAuthToken(admin.getEmail(), password);

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .build();
        WorkspaceItem witem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("This is a test title")
                .build();
        context.restoreAuthSystemState();


        InputStream bibtex = getClass().getResourceAsStream("bibtex-test.bib");
        final MockMultipartFile bibtexFile = new MockMultipartFile("file", "/local/path/bibtex-test.bib",
            "application/x-bibtex", bibtex);

        try {
            // adding a bibtex file with a single entry should automatically put the metadata in the bibtex file into
            // the item
            getClient(authToken).perform(multipart("/api/submission/workspaceitems/" + witem.getID())
                        .file(bibtexFile))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.title'][0].value",
                            is("My Article")))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.contributor.author'][0].value",
                            is("Nobody Jr")))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.date.issued'][0].value",
                            is("2006")))
                    .andExpect(jsonPath("$.sections.upload.files[0]"
                         + ".metadata['dc.source'][0].value",
                            is("/local/path/bibtex-test.bib")))
                    .andExpect(jsonPath("$.sections.upload.files[0]"
                         + ".metadata['dc.title'][0].value",
                            is("bibtex-test.bib")));

            // do again over a submission that already has a title, the manual input should be preserved
            getClient(authToken).perform(multipart("/api/submission/workspaceitems/" + witem2.getID())
                        .file(bibtexFile))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.title'][0].value",
                            is("This is a test title")))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.contributor.author'][0].value",
                            is("Nobody Jr")))
                    .andExpect(jsonPath("$.sections.traditionalpageone['dc.date.issued'][0].value",
                            is("2006")))
                    .andExpect(jsonPath("$.sections.upload.files[0]"
                         + ".metadata['dc.source'][0].value",
                            is("/local/path/bibtex-test.bib")))
                    .andExpect(jsonPath("$.sections.upload.files[0]"
                         + ".metadata['dc.title'][0].value",
                            is("bibtex-test.bib")));
        } finally {
            bibtex.close();
        }
    }

    @Test
    public void patchAcceptLicenseWrongPathTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                         .withName("Parent Community")
                         .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                          .withName("Sub Community")
                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1)
                         .withName("Collection 1")
                         .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                             .withTitle("Example Title")
                             .withIssueDate("2019-11-21")
                             .withSubject("ExtraEntry")
                             .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> replaceGrant = new ArrayList<Operation>();
        replaceGrant.add(new ReplaceOperation("/sections/license/not-existing", true));

        String patchBody = getPatchContent(replaceGrant);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void patchAcceptLicenseTryToChangeLicenseUrlTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                         .withName("Parent Community")
                         .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                          .withName("Sub Community")
                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1)
                         .withName("Collection 1")
                         .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                             .withTitle("Example Title")
                             .withIssueDate("2019-11-21")
                             .withSubject("ExtraEntry")
                             .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> replaceGrant = new ArrayList<Operation>();
        replaceGrant.add(new ReplaceOperation("/sections/license/granted", true));

        String patchBody = getPatchContent(replaceGrant);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isOk());

        List<Operation> replaceLicenseUrl = new ArrayList<Operation>();
        replaceLicenseUrl.add(new ReplaceOperation("/sections/license/url", "not.existing"));

        patchBody = getPatchContent(replaceLicenseUrl);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void patchAcceptLicenseTryToChangeDateAccepteLicenseTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                         .withName("Parent Community")
                         .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                          .withName("Sub Community")
                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1)
                         .withName("Collection 1")
                         .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                             .withTitle("Example Title")
                             .withIssueDate("2019-11-21")
                             .withSubject("ExtraEntry")
                             .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> replaceGrant = new ArrayList<Operation>();
        replaceGrant.add(new ReplaceOperation("/sections/license/granted", true));

        String patchBody = getPatchContent(replaceGrant);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isOk());

        List<Operation> replaceLicenseUrl = new ArrayList<Operation>();
        replaceLicenseUrl.add(new ReplaceOperation("/sections/license/acceptanceDate", "2020-02-14"));

        patchBody = getPatchContent(replaceLicenseUrl);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void patchUploadMetadatoNotExistTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                 .withTitle("Test WorkspaceItem")
                 .withIssueDate("2019-10-25")
                 .withFulltext("simple-article.pdf", "/local/path/simple-article.pdf", pdf)
                 .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> addOpts = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "some text");
        addOpts.add(new AddOperation("/sections/upload/files/0/metadata/dc.not.existing", value));

        String patchBody = getPatchContent(addOpts);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                            .content(patchBody)
                            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void patchUploadNotConfiguredMetadataTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem")
                .withFulltext("simple-article.pdf", "/local/path/simple-article.pdf", pdf)
                .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> addOpts = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "2020-01-25");
        addOpts.add(new AddOperation("/sections/upload/files/0/metadata/dc.date.issued", value));

        String patchBody = getPatchContent(addOpts);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                            .content(patchBody)
                            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isUnprocessableEntity());

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                 .andExpect(status().isOk())
                 .andExpect(jsonPath("$.sections.bitstream-metadata['dc.date.issued']").doesNotExist())
                 .andExpect(jsonPath("$.sections.traditionalpageone['dc.date.issued']").doesNotExist());
    }

    @Test
    public void patchUploadMissingFieldTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem")
                .withIssueDate("2017-10-17")
                .withFulltext("simple-article.pdf", "/local/path/simple-article.pdf", pdf)
                .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> addOpts = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "test text");

        addOpts.add(new AddOperation("/sections/upload/files/0/metadata", value));

        String patchBody = getPatchContent(addOpts);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void patchUploadNotExistingPropertyTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem")
                .withIssueDate("2017-10-17")
                .withFulltext("simple-article.pdf", "/local/path/simple-article.pdf", pdf)
                .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> addOpts = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "test text");

        addOpts.add(new AddOperation("/sections/upload/files/0/not-existing-property/dc.title", value));

        String patchBody = getPatchContent(addOpts);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void patchUploadWithWrongPathTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                .withTitle("Test WorkspaceItem")
                .withIssueDate("2017-10-17")
                .withFulltext("simple-article.pdf", "/local/path/simple-article.pdf", pdf)
                .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> addOpts = new ArrayList<Operation>();
        Map<String, String> value = new HashMap<String, String>();
        value.put("value", "test text");

        addOpts.add(new AddOperation("/sections/upload/files/0", value));

        String patchBody = getPatchContent(addOpts);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isUnprocessableEntity());

        addOpts.add(new AddOperation("/sections/upload/files", value));
        patchBody = getPatchContent(addOpts);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void patchDeleteSectionTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                                           .withName("Collection 1")
                                           .build();
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                             .withTitle("Test WorkspaceItem")
                             .withIssueDate("2020-01-21")
                             .withSubject("Subject 1")
                             .withSubject("Subject 2")
                             .withAbstract("Test description abstract")
                             .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                 .andExpect(status().isOk())
                 .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject']").isNotEmpty())
                 .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.description.abstract']").isNotEmpty());

        List<Operation> operations = new ArrayList<Operation>();
        operations.add(new RemoveOperation("/sections/traditionalpagetwo"));
        String patchBody = getPatchContent(operations);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isOk())
                 .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject']").doesNotExist())
                 .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.description.abstract']").doesNotExist());

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                 .andExpect(status().isOk())
                 .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.subject']").doesNotExist())
                 .andExpect(jsonPath("$.sections.traditionalpagetwo['dc.description.abstract']").doesNotExist());
    }

    @Test
    public void patchDeleteMetadataThatNotExistTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                         .withName("Parent Community")
                         .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                          .withName("Sub Community")
                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1)
                         .withName("Collection 1")
                         .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                             .withIssueDate("2020-04-21")
                             .withSubject("ExtraEntry")
                             .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> operations = new ArrayList<Operation>();
        operations.add(new RemoveOperation("/sections/traditionalpageone/dc.not.existing/0"));

        String patchBody = getPatchContent(operations);
        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void patchDeleteMetadataWrongSectionTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
                         .withName("Parent Community")
                         .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                          .withName("Sub Community")
                          .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                         .withName("Collection 1")
                         .build();
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                             .withTitle("Test title")
                             .withIssueDate("2019-04-25")
                             .withSubject("ExtraEntry")
                             .build();
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);
        List<Operation> operations = new ArrayList<Operation>();
        operations.add(new RemoveOperation("/sections/traditionalpagetwo/dc.title/0"));
        String patchBody = getPatchContent(operations);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isUnprocessableEntity());

        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                 .andExpect(status().isOk())
                 .andExpect(jsonPath("$",
                         Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                                 "Test title", "2019-04-25", "ExtraEntry"))));
    }

    @Test
    public void findOneFullProjectionTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and two collections.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        //2. a workspace item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Workspace Item 1")
                                                  .withIssueDate("2017-10-17")
                                                  .withAuthor("Smith, Donald").withAuthor("Doe, John")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        context.restoreAuthSystemState();

        String adminToken = getAuthToken(admin.getEmail(), password);
        String epersonToken = getAuthToken(eperson.getEmail(), password);

        getClient(adminToken).perform(get("/api/submission/workspaceitems/" + witem.getID())
                                .param("projection", "full"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$._embedded.collection._embedded.adminGroup", nullValue()));


        getClient(epersonToken).perform(get("/api/submission/workspaceitems/" + witem.getID())
                                          .param("projection", "full"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$._embedded.collection._embedded.adminGroup").doesNotExist());

    }

    @Test
    public void testWorkspaceItemPoliciesWithSharedWorkspace() throws Exception {

        context.turnOffAuthorisationSystem();

        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter1@test.com")
                                           .withPassword(password)
                                           .build();

        EPerson submitter2 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter2@test.com")
                                           .withPassword(password)
                                           .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity,
                                                             "123456789/collection-test-patch")
                                           .withName("Collection")
                                           .withEntityType("Publication")
                                           .withSubmitterGroup(submitter1, submitter2)
                                           .withSharedWorkspace()
                                           .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef = new AtomicReference<>();
        try {

            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection",
                                    col1.getID().toString())
                             .param("embed", "collection")
                             .contentType(
                                 org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$._embedded.collection.id",
                                    is(col1.getID().toString())))
                .andDo(result -> idRef.set(
                    read(result.getResponse().getContentAsString(),
                         "$.id")));

            WorkspaceItem workspaceItem = workspaceItemService.find(context, idRef.get());
            assertThat(workspaceItem, notNullValue());

            List<ResourcePolicy> policies = authorizeService.getPolicies(context, workspaceItem.getItem());
            assertThat(policies, hasSize(10));

            assertThat(policies, hasItem(matches(Constants.READ, submitter1, TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.WRITE, submitter1, TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.DELETE, submitter1, TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.REMOVE, submitter1, TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.ADD, submitter1, TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.READ, col1.getSubmitters(), TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.WRITE, col1.getSubmitters(), TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.DELETE, col1.getSubmitters(), TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.REMOVE, col1.getSubmitters(), TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.ADD, col1.getSubmitters(), TYPE_SUBMISSION)));

            Operation addOperation = new AddOperation("/sections/traditionalpageone/dc.contributor.author",
                                                      List.of(Map.of("value", "White, Walter")));

            String patchBody = getPatchContent(List.of(addOperation));
            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(patch("/api/submission/workspaceitems/" + workspaceItem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.contributor.author'][0].value",
                                    is("White, Walter")));

            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(delete("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isNoContent());

            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(get("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isNotFound());

        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
        }
    }

    @Test
    public void testWorkspaceItemPoliciesWithoutSharedWorkspace() throws Exception {

        context.turnOffAuthorisationSystem();

        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter1@test.com")
                                           .withPassword(password)
                                           .build();

        EPerson submitter2 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter2@test.com")
                                           .withPassword(password)
                                           .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection")
                                           .withEntityType("Publication")
                                           .withSubmitterGroup(submitter1, submitter2)
                                           .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef = new AtomicReference<>();
        try {


            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection",
                                    col1.getID().toString())
                             .param("embed", "collection")
                             .contentType(
                                 org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$._embedded.collection.id",
                                    is(col1.getID().toString())))
                .andDo(result -> idRef.set(
                    read(result.getResponse().getContentAsString(),
                         "$.id")));

            WorkspaceItem workspaceItem = workspaceItemService.find(context, idRef.get());
            assertThat(workspaceItem, notNullValue());

            List<ResourcePolicy> policies = authorizeService.getPolicies(context, workspaceItem.getItem());
            // Without shared workspace: only submitter1 has policies (5 policies)
            assertThat(policies, hasSize(5));

            assertThat(policies, hasItem(matches(Constants.READ, submitter1, TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.WRITE, submitter1, TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.DELETE, submitter1, TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.REMOVE, submitter1, TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.ADD, submitter1, TYPE_SUBMISSION)));

            Operation addOperation = new AddOperation("/sections/traditionalpageone/dc.contributor.author",
                                                      List.of(Map.of("value", "White, Walter")));

            String patchBody = getPatchContent(List.of(addOperation));
            // Without shared workspace: submitter2 cannot modify submitter1's item
            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(patch("/api/submission/workspaceitems/" + workspaceItem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isForbidden());

            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(delete("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isForbidden());

        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
        }
    }

    @Test
    public void testNonSubmitterCannotAccessWorkspaceItem() throws Exception {
        // DSC-2728 - Case 3: User without role cannot modify any workspace item
        context.turnOffAuthorisationSystem();

        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter1@test.com")
                                           .withPassword(password)
                                           .build();

        EPerson nonSubmitter = EPersonBuilder.createEPerson(context)
                                             .withEmail("nonsubmitter@test.com")
                                             .withPassword(password)
                                             .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection")
                                           .withEntityType("Publication")
                                           .withSubmitterGroup(submitter1)
                                           .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef = new AtomicReference<>();
        try {
            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", col1.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            WorkspaceItem workspaceItem = workspaceItemService.find(context, idRef.get());
            assertThat(workspaceItem, notNullValue());

            Operation addOperation = new AddOperation("/sections/traditionalpageone/dc.contributor.author",
                                                      List.of(Map.of("value", "White, Walter")));

            String patchBody = getPatchContent(List.of(addOperation));
            // nonSubmitter should not be able to modify the workspace item
            getClient(getAuthToken(nonSubmitter.getEmail(), password))
                .perform(patch("/api/submission/workspaceitems/" + workspaceItem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isForbidden());

            // nonSubmitter should not be able to delete the workspace item
            getClient(getAuthToken(nonSubmitter.getEmail(), password))
                .perform(delete("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isForbidden());

            // nonSubmitter should not be able to see the workspace item
            getClient(getAuthToken(nonSubmitter.getEmail(), password))
                .perform(get("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isForbidden());

        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
        }
    }

    @Test
    public void testAuthorCanAccessSharedWorkspaceItem() throws Exception {

        configurationService.setProperty("plugin.named.org.dspace.content.authority.ChoiceAuthority",
                                         new String[] {
                                             "org.dspace.content.authority.ItemAuthority = AuthorAuthority"
                                         });
        configurationService.setProperty("cris.ItemAuthority.AuthorAuthority.entityType", "Person");
        configurationService.setProperty("choices.plugin.dc.contributor.author", "AuthorAuthority");
        configurationService.setProperty("choices.presentation.dc.contributor.author", "suggest");
        configurationService.setProperty("authority.controlled.dc.contributor.author", "true");

        pluginService.clearNamedPluginClasses();
        choiceAuthorityService.clearCache();
        metadataAuthorityService.clearCache();

        context.turnOffAuthorisationSystem();

        EPerson submitter = EPersonBuilder.createEPerson(context)
                                          .withEmail("submitter@test.com")
                                          .withPassword(password)
                                          .build();

        EPerson author = EPersonBuilder.createEPerson(context)
                                       .withEmail("author@test.com")
                                       .withPassword(password)
                                       .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection personCollection = CollectionBuilder.createCollection(context, parentCommunity)
                                                       .withName("Person Collection")
                                                       .withEntityType("Person")
                                                       .build();

        Collection pubCollection = CollectionBuilder.createCollection(context, parentCommunity)
                                                    .withName("Publication Collection")
                                                    .withEntityType("Publication")
                                                    .withSubmitterGroup(submitter)
                                                    .withSharedWorkspace()
                                                    .build();

        // Create author profile (Person entity) with owner metadata
        Item authorProfile = ItemBuilder.createItem(context, personCollection)
                                        .withTitle("Author Name")
                                        .withIssueDate("2020-01-01")
                                        .withDspaceObjectOwner(author)
                                        .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef = new AtomicReference<>();
        try {
            // Submitter creates a workspace item
            getClient(getAuthToken(submitter.getEmail(), password))
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", pubCollection.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            WorkspaceItem workspaceItem = workspaceItemService.find(context, idRef.get());
            assertThat(workspaceItem, notNullValue());

            // Fetch item and force initialization while session is still active
            Item item = workspaceItem.getItem();
            item.getID(); // Force Hibernate to initialize the proxy
            // Pre-compute URI while session is active
            String itemUri = uri(item);

            // Before adding author metadata, author should NOT be able to modify
            Operation addOperation = new AddOperation("/sections/traditionalpageone/dc.contributor.author",
                                                      List.of(Map.of("value", "Test Author")));
            String patchBody = getPatchContent(List.of(addOperation));

            getClient(getAuthToken(author.getEmail(), password))
                .perform(patch("/api/submission/workspaceitems/" + workspaceItem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isForbidden());

            // Use PATCH to add author metadata with authority pointing to author profile
            // Following the real API format with all required fields
            String submitterToken = getAuthToken(submitter.getEmail(), password);
            Map<String, Object> authorValue = new HashMap<>();
            authorValue.put("value", "Author Name");
            authorValue.put("authority", authorProfile.getID().toString());
            authorValue.put("display", "Author Name");
            authorValue.put("confidence", Choices.CF_ACCEPTED);


            Operation addAuthorWithAuthority = new AddOperation("/sections/traditionalpageone/dc.contributor.author",
                                                                List.of(authorValue));
            String addAuthorPatchBody = getPatchContent(List.of(addAuthorWithAuthority));

            getClient(submitterToken)
                .perform(patch("/api/submission/workspaceitems/" + workspaceItem.getID())
                             .content(addAuthorPatchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.contributor.author'][0].authority",
                                    is(authorProfile.getID().toString())));

            // Author should now be able to access (Solr permissions are indexed based on metadata with authorities)
            getClient(getAuthToken(author.getEmail(), password))
                .perform(get("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isOk());

            // Verify author can also PATCH (modify) the workspace item
            List<Operation> ops = List.of(
                new AddOperation("/sections/traditionalpageone/dc.title", List.of(Map.of("value", "Title by author"))),
                new AddOperation("/sections/traditionalpageone/dc.date.issued", List.of(Map.of("value", "2026")))
            );
            String authorPatchBody = getPatchContent(ops);
            getClient(getAuthToken(author.getEmail(), password))
                .perform(patch("/api/submission/workspaceitems/" + workspaceItem.getID())
                             .content(authorPatchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.title'][0].value",
                                    is("Title by author")));

            // only submitter can update license
            List<Operation> addGrant = new ArrayList<Operation>();
            addGrant.add(new AddOperation("/sections/license/granted", true));
            String submitterPatchBody = getPatchContent(addGrant);
            getClient(submitterToken)
                .perform(patch("/api/submission/workspaceitems/" + workspaceItem.getID())
                             .content(submitterPatchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            // only submitter can upload a file
            InputStream pdf = InputStream.nullInputStream();
            final MockMultipartFile pdfFile = new MockMultipartFile("file", "/local/path/simple-article.pdf",
                                                                    "application/pdf", pdf);
            getClient(submitterToken)
                .perform(multipart("/api/submission/workspaceitems/" + workspaceItem.getID()).file(pdfFile))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sections.upload.files", hasSize(1)));

            getClient(getAuthToken(author.getEmail(), password))
                .perform(multipart("/api/submission/workspaceitems/" + workspaceItem.getID()).file(pdfFile))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.errors", hasSize(1)));

            getClient(getAuthToken(author.getEmail(), password))
                .perform(get("/api/discover/search/objects")
                             .param("configuration", "otherWorkspace"))
                .andExpect(status().isOk());


            getClient(getAuthToken(author.getEmail(), password))
                .perform(get("/api/authz/authorizations/search/object")
                             .param("uri", itemUri)
                             .param("feature", "canEditItem")
                             .param("embed", "feature"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded").exists())
                .andExpect(jsonPath("$.page.totalElements", greaterThanOrEqualTo(1)));

            context.commit();

            // author cannot deposit
            getClient(getAuthToken(author.getEmail(), password))
                .perform(post("/api/workflow/workflowitems")
                             .content("/api/submission/workspaceitems/" + workspaceItem.getID())
                             .contentType(textUriContentType))
                .andExpect(status().isForbidden());

        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
        }
    }

    @Test
    public void testOtherSubmitterCannotAccessNonSharedWorkspaceItem() throws Exception {
        // DSC-2728 - Verify that without shared workspace, other submitters cannot access workspace items
        context.turnOffAuthorisationSystem();

        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter1@test.com")
                                           .withPassword(password)
                                           .build();

        EPerson submitter2 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter2@test.com")
                                           .withPassword(password)
                                           .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        // Collection WITHOUT shared workspace - both users are submitters
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection")
                                           .withEntityType("Publication")
                                           .withSubmitterGroup(submitter1, submitter2)
                                           .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef = new AtomicReference<>();
        try {
            // Submitter1 creates a workspace item
            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", col1.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            WorkspaceItem workspaceItem = workspaceItemService.find(context, idRef.get());
            assertThat(workspaceItem, notNullValue());

            // Verify only 5 policies (only for submitter1, not for submitters group)
            context.turnOffAuthorisationSystem();
            List<ResourcePolicy> policies = authorizeService.getPolicies(context, workspaceItem.getItem());
            assertThat(policies, hasSize(5));
            context.restoreAuthSystemState();

            // Submitter2 (another submitter) should NOT be able to see the item
            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(get("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isForbidden());

            // Submitter2 should NOT be able to modify the item
            Operation addOperation = new AddOperation("/sections/traditionalpageone/dc.contributor.author",
                                                      List.of(Map.of("value", "Test Author")));
            String patchBody = getPatchContent(List.of(addOperation));

            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(patch("/api/submission/workspaceitems/" + workspaceItem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isForbidden());

            // Submitter2 should NOT be able to delete the item
            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(delete("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isForbidden());

            // Verify submitter1 (the owner) CAN still access and modify
            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(get("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isOk());

        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
        }
    }

    @Test
    public void testOtherSubmitterCanDiscoverSharedWorkspaceItem() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter1_discovery@test.com")
                                           .withPassword(password)
                                           .build();

        EPerson submitter2 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter2_discovery@test.com")
                                           .withPassword(password)
                                           .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community Discovery")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection Discovery")
                                           .withEntityType("Publication")
                                           .withSubmitterGroup(submitter1, submitter2)
                                           .withSharedWorkspace()
                                           .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef = new AtomicReference<>();
        try {
            // Submitter1 creates a workspace item
            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", col1.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            WorkspaceItem workspaceItem = workspaceItemService.find(context, idRef.get());
            assertThat(workspaceItem, notNullValue());
            // Store the workspace item ID now while the session is still open
            Integer workspaceItemId = workspaceItem.getID();

            // Submitter2 (another submitter) should be able to discover the item
            String tokenSubmitter2 = getAuthToken(submitter2.getEmail(), password);
            getClient(tokenSubmitter2)
                .perform(get("/api/discover/search/objects")
                             .param("configuration", "otherWorkspace")
                             .param("projection", "preventMetadataSecurity")
                             .param("embed", "metrics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.searchResult.page.totalElements", is(1)))
                .andExpect(jsonPath("$._embedded.searchResult._embedded.objects[0]._embedded.indexableObject.id",
                                    is(workspaceItemId)));

        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
        }
    }

    @Test
    public void testOtherSubmitterCannotDiscoverNonSharedWorkspaceItem() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter1_nodiscovery@test.com")
                                           .withPassword(password)
                                           .build();

        EPerson submitter2 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter2_nodiscovery@test.com")
                                           .withPassword(password)
                                           .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community No Discovery")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection No Discovery")
                                           .withEntityType("Publication")
                                           .withSubmitterGroup(submitter1, submitter2)
                                           .build(); // No withSharedWorkspace()

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef = new AtomicReference<>();
        try {
            // Submitter1 creates a workspace item
            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", col1.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            WorkspaceItem workspaceItem = workspaceItemService.find(context, idRef.get());
            assertThat(workspaceItem, notNullValue());

            // Submitter2 (another submitter) should NOT be able to discover the item
            String tokenSubmitter2 = getAuthToken(submitter2.getEmail(), password);
            getClient(tokenSubmitter2)
                .perform(get("/api/discover/search/objects")
                             .param("configuration", "otherWorkspace")
                             .param("query", workspaceItem.getID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.searchResult.page.totalElements", is(0)));

        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
        }
    }

    @Test
    public void testOtherSubmitterCanAccessSharedWorkspaceItem() throws Exception {
        // DSC-2728 - Verify that with shared workspace, other submitters can access workspace items
        context.turnOffAuthorisationSystem();

        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter1@test.com")
                                           .withPassword(password)
                                           .build();

        EPerson submitter2 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter2@test.com")
                                           .withPassword(password)
                                           .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        // Collection WITH shared workspace - both users are submitters
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection")
                                           .withEntityType("Publication")
                                           .withSubmitterGroup(submitter1, submitter2)
                                           .withSharedWorkspace()
                                           .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef = new AtomicReference<>();
        try {
            // Submitter1 creates a workspace item
            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", col1.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            WorkspaceItem workspaceItem = workspaceItemService.find(context, idRef.get());
            assertThat(workspaceItem, notNullValue());

            // Verify 10 policies (5 for submitter1 + 5 for submitters group)
            context.turnOffAuthorisationSystem();
            List<ResourcePolicy> policies = authorizeService.getPolicies(context, workspaceItem.getItem());
            assertThat(policies, hasSize(10));
            assertThat(policies, hasItem(matches(Constants.READ, submitter1, TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.WRITE, submitter1, TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.READ, col1.getSubmitters(), TYPE_SUBMISSION)));
            assertThat(policies, hasItem(matches(Constants.WRITE, col1.getSubmitters(), TYPE_SUBMISSION)));
            context.restoreAuthSystemState();

            // Submitter2 (another submitter) CAN see the item
            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(get("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isOk());

            // Submitter2 CAN modify the item
            Operation addOperation = new AddOperation("/sections/traditionalpageone/dc.contributor.author",
                                                      List.of(Map.of("value", "Modified by submitter2")));
            String patchBody = getPatchContent(List.of(addOperation));

            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(patch("/api/submission/workspaceitems/" + workspaceItem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.traditionalpageone['dc.contributor.author'][0].value",
                                    is("Modified by submitter2")));

            // Submitter2 CAN delete the item
            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(delete("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isNoContent());

            // Verify the item was deleted
            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(get("/api/submission/workspaceitems/" + workspaceItem.getID()))
                .andExpect(status().isNotFound());

        } finally {
            if (idRef.get() != null) {
                WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
            }
        }
    }

    @Test
    public void testCollectionAdminCanAccessAllWorkspaceItemsInSharedSubmissions() throws Exception {
        // Verify that collection admins can see ALL workspace items (not just shared ones) in shared submissions view
        // This is expected behavior - admins have broader permissions via authorizeActionBoolean with checkAdmin=true
        context.turnOffAuthorisationSystem();

        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter1@test.com")
                                           .withPassword(password)
                                           .build();

        EPerson submitter2 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter2@test.com")
                                           .withPassword(password)
                                           .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                       .withName("Parent Community")
                                       .build();

        // Collection WITHOUT shared workspace - submitter1 is admin
        Collection nonSharedCol = CollectionBuilder.createCollection(context, parentCommunity)
                                       .withName("Non-Shared Collection")
                                       .withEntityType("Publication")
                                       .withSubmitterGroup(submitter1, submitter2)
                                       .withAdminGroup(submitter1)
                                       .build();

        // Collection WITH shared workspace
        Collection sharedCol = CollectionBuilder.createCollection(context, parentCommunity)
                                       .withName("Shared Collection")
                                       .withEntityType("Publication")
                                       .withSubmitterGroup(submitter1, submitter2)
                                       .withSharedWorkspace()
                                       .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRefNonShared = new AtomicReference<>();
        AtomicReference<Integer> idRefShared = new AtomicReference<>();
        try {
            // Submitter2 creates a workspace item in NON-SHARED collection
            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", nonSharedCol.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRefNonShared.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            // Submitter2 creates a workspace item in SHARED collection
            getClient(getAuthToken(submitter2.getEmail(), password))
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", sharedCol.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRefShared.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            // Submitter1 (collection admin of non-shared collection) can see BOTH workspace items
            // This is expected behavior - admins have broader permissions
            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(get("/api/submission/workspaceitems/" + idRefNonShared.get()))
                .andExpect(status().isOk());

            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(get("/api/submission/workspaceitems/" + idRefShared.get()))
                .andExpect(status().isOk());

            // Collection Admin can also EDIT both workspace items (expected behavior)
            Operation addOperation = new AddOperation("/sections/traditionalpageone/dc.contributor.author",
                                                  List.of(Map.of("value", "Modified by admin")));
            String patchBody = getPatchContent(List.of(addOperation));

            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(patch("/api/submission/workspaceitems/" + idRefNonShared.get())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            getClient(getAuthToken(submitter1.getEmail(), password))
                .perform(patch("/api/submission/workspaceitems/" + idRefShared.get())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

        } finally {
            if (idRefNonShared.get() != null) {
                WorkspaceItemBuilder.deleteWorkspaceItem(idRefNonShared.get());
            }
            if (idRefShared.get() != null) {
                WorkspaceItemBuilder.deleteWorkspaceItem(idRefShared.get());
            }
        }
    }

    @Test
    public void uploadBitstreamWithoutAccessConditions() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection).build();
        context.restoreAuthSystemState();

        // prepare dummy bitstream
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        final MockMultipartFile pdfFile = new MockMultipartFile("file", "/local/path/simple-article.pdf",
            "application/pdf", pdf);

        // auth
        String authToken = getAuthToken(eperson.getEmail(), password);

        // upload file and verify response
        getClient(authToken)
            .perform(multipart("/api/submission/workspaceitems/" + wItem.getID()).file(pdfFile))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", empty()));

        // verify that access conditions have been persisted
        getClient(authToken)
            .perform(get("/api/submission/workspaceitems/" + wItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", empty()));
    }

    @Test
    public void patchBitstreamWithAccessConditionOpenAccess() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withFulltext("upload.pdf", "/local/path/simple-article.pdf", pdf)
            .build();
        context.restoreAuthSystemState();

        // auth
        String authToken = getAuthToken(eperson.getEmail(), password);

        // prepare patch body
        Map<String, String> value = new HashMap<>();
        value.put("name", "openaccess");
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", value));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(authToken)
            .perform(
                patch("/api/submission/workspaceitems/" + wItem.getID())
                    .content(patchBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
            )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("openaccess")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate", nullValue()))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", nullValue()));

        // verify that access conditions have been persisted
        getClient(authToken)
            .perform(get("/api/submission/workspaceitems/" + wItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("openaccess")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate", nullValue()))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", nullValue()));
    }

    @Test
    public void patchBitstreamReplaceAccessConditionOpenAccessWithEmbargo() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withFulltext("upload.pdf", "/local/path/simple-article.pdf", pdf)
            .build();
        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        List<Operation> addOps = new ArrayList<>();
        addOps.add(new AddOperation("/sections/upload/files/0/accessConditions/-", Map.of("name", "openaccess")));

        getClient(authToken)
            .perform(patch("/api/submission/workspaceitems/" + wItem.getID())
                .content(getPatchContent(addOps))
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", hasSize(1)));

        // replace the open access condition with an embargo
        String startDate = DateTimeFormatter.ISO_LOCAL_DATE.format(LocalDate.now().plusMonths(6));
        List<Operation> replaceOps = new ArrayList<>();
        replaceOps.add(new ReplaceOperation("/sections/upload/files/0/accessConditions/0",
            Map.of("name", "embargo", "startDate", startDate)));

        getClient(authToken)
            .perform(patch("/api/submission/workspaceitems/" + wItem.getID())
                .content(getPatchContent(replaceOps))
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isOk());

        // the open access policy must be gone: only the embargo is left
        getClient(authToken)
            .perform(get("/api/submission/workspaceitems/" + wItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", hasSize(1)))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("embargo")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate", is(startDate)));
    }

    @Test
    public void patchBitstreamWithAccessConditionLeaseAndValidEndDate() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withFulltext("upload.pdf", "/local/path/simple-article.pdf", pdf)
            .build();
        context.restoreAuthSystemState();

        // auth
        String authToken = getAuthToken(eperson.getEmail(), password);

        // date in YYYY-MM-DD format
        DateTimeFormatter dateFmt = DateTimeFormatter.ISO_LOCAL_DATE;
        String endDateStr = dateFmt.format(LocalDate.now());

        // prepare patch body
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "lease");
        accessCondition.put("endDate", endDateStr);
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(authToken)
            .perform(
                patch("/api/submission/workspaceitems/" + wItem.getID())
                    .content(patchBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
            )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("lease")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate", nullValue()))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", is(endDateStr)));

        // verify that access conditions have been persisted
        getClient(authToken)
            .perform(get("/api/submission/workspaceitems/" + wItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("lease")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate", nullValue()))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", is(endDateStr)));
    }

    @Test
    public void patchBitstreamWithAccessConditionLeaseAndInvalidEndDate() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withFulltext("upload.pdf", "/local/path/simple-article.pdf", pdf)
            .build();
        context.restoreAuthSystemState();

        // auth
        String authToken = getAuthToken(eperson.getEmail(), password);

        // date in YYYY-MM-DD format
        DateTimeFormatter dateFmt = DateTimeFormatter.ISO_LOCAL_DATE;
        // lease ends 1 day too late
        LocalDate endDate = LocalDate.now().plusMonths(6).plusDays(1);
        String endDateStr = dateFmt.format(endDate);

        // prepare patch body
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "lease");
        accessCondition.put("endDate", endDateStr);
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(authToken)
            .perform(
                patch("/api/submission/workspaceitems/" + wItem.getID())
                    .content(patchBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
            )
            .andExpect(status().isInternalServerError());

        // verify that access conditions array is still empty
        getClient(authToken)
            .perform(get("/api/submission/workspaceitems/" + wItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", empty()));
    }

    @Test
    public void patchBitstreamWithAccessConditionEmbargoAndValidStartDate() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withFulltext("upload.pdf", "/local/path/simple-article.pdf", pdf)
            .build();
        context.restoreAuthSystemState();

        // auth
        String authToken = getAuthToken(eperson.getEmail(), password);

        // date in YYYY-MM-DD format
        DateTimeFormatter dateFmt = DateTimeFormatter.ISO_LOCAL_DATE;
        String startDateStr = dateFmt.format(LocalDate.now());

        // prepare patch body
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "embargo");
        accessCondition.put("startDate", startDateStr);
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(authToken)
            .perform(
                patch("/api/submission/workspaceitems/" + wItem.getID())
                    .content(patchBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
            )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("embargo")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate", is(startDateStr)))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", nullValue()));

        // verify that access conditions have been persisted
        getClient(authToken)
            .perform(get("/api/submission/workspaceitems/" + wItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("embargo")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate", is(startDateStr)))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", nullValue()));
    }

    @Test
    public void patchBitstreamWithAccessConditionEmbargoAndInvalidStartDate() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withFulltext("upload.pdf", "/local/path/simple-article.pdf", pdf)
            .build();
        context.restoreAuthSystemState();

        // auth
        String authToken = getAuthToken(eperson.getEmail(), password);

        // date in YYYY-MM-DD format
        DateTimeFormatter dateFmt = DateTimeFormatter.ISO_LOCAL_DATE;
        // embargo ends 1 day too late
        LocalDate startDate = LocalDate.now().plusMonths(36).plusDays(1);
        String startDateStr = dateFmt.format(startDate);

        // prepare patch body
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "embargo");
        accessCondition.put("startDate", startDateStr);
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(authToken)
            .perform(
                patch("/api/submission/workspaceitems/" + wItem.getID())
                    .content(patchBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
            )
            .andExpect(status().isInternalServerError());

        // verify that access conditions have been persisted
        getClient(authToken)
            .perform(get("/api/submission/workspaceitems/" + wItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", empty()));
    }

    @Test
    public void patchBitstreamWithAccessConditionOpenAccessAndStartDate() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withFulltext("upload.pdf", "/local/path/simple-article.pdf", pdf)
            .build();
        context.restoreAuthSystemState();

        // auth
        String authToken = getAuthToken(eperson.getEmail(), password);

        // date in YYYY-MM-DD format
        DateTimeFormatter dateFmt = DateTimeFormatter.ISO_LOCAL_DATE;
        String startDateStr = dateFmt.format(LocalDate.now());

        // prepare patch body
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "openaccess");
        accessCondition.put("startDate", startDateStr);
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(authToken)
            .perform(
                patch("/api/submission/workspaceitems/" + wItem.getID())
                    .content(patchBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
            )
            .andExpect(status().isInternalServerError());

        // verify that access conditions array is still empty
        getClient(authToken)
            .perform(get("/api/submission/workspaceitems/" + wItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", empty()));
    }

    @Test
    public void patchBitstreamWithAccessConditionLeaseMissingDate() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withFulltext("upload.pdf", "/local/path/simple-article.pdf", pdf)
            .build();
        context.restoreAuthSystemState();

        // auth
        String authToken = getAuthToken(eperson.getEmail(), password);

        // prepare patch body
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "lease");
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(authToken)
            .perform(
                patch("/api/submission/workspaceitems/" + wItem.getID())
                    .content(patchBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
            )
            .andExpect(status().isInternalServerError());

        // verify that access conditions array is still empty
        getClient(authToken)
            .perform(get("/api/submission/workspaceitems/" + wItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", empty()));
    }

    @Test
    public void deleteWorkspaceItemWithMinRelationshipsTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community with one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection 1")
                                           .withEntityType("Person").build();

        Item author1 = ItemBuilder.createItem(context, col1)
                                  .withTitle("Author1")
                                  .withIssueDate("2017-10-17")
                                  .withAuthor("Smith, Donald")
                                  .withPersonIdentifierLastName("Smith")
                                  .withPersonIdentifierFirstName("Donald")
                                  .build();

        Item author2 = ItemBuilder.createItem(context, col1)
                                  .withTitle("Author2")
                                  .withIssueDate("2016-02-13")
                                  .withAuthor("Smith, Maria")
                                  .build();

        //2. One workspace item.
        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                          .withEntityType("Publication")
                                                          .build();

        EntityType publication = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        EntityType person = EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();


        RelationshipType isAuthorOfPublication = RelationshipTypeBuilder
            .createRelationshipTypeBuilder(context, publication, person, "isAuthorOfPublication",
                                           "isPublicationOfAuthor", 2, null, 0,
                                           null).withCopyToLeft(false).withCopyToRight(true).build();

        Relationship relationship1 = RelationshipBuilder
            .createRelationshipBuilder(context, workspaceItem.getItem(), author1, isAuthorOfPublication).build();
        Relationship relationship2 = RelationshipBuilder
            .createRelationshipBuilder(context, workspaceItem.getItem(), author2, isAuthorOfPublication).build();

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);

        getClient(token).perform(get("/api/core/relationships/" + relationship1.getID()))
                .andExpect(status().is(200));
        getClient(token).perform(delete("/api/core/relationships/" + relationship1.getID()))
                        .andExpect(status().is(400));
        //Both relationships still exist
        getClient(token).perform(get("/api/core/relationships/" + relationship1.getID()))
                .andExpect(status().is(200));
        getClient(token).perform(get("/api/core/relationships/" + relationship2.getID()))
                .andExpect(status().is(200));

        //Delete the workspaceitem
        getClient(token).perform(delete("/api/submission/workspaceitems/" + workspaceItem.getID()))
                        .andExpect(status().is(204));
        //The workspaceitem has been deleted
        getClient(token).perform(get("/api/submission/workspaceitems/" + workspaceItem.getID()))
                        .andExpect(status().is(404));
        //The relationships have been deleted
        getClient(token).perform(get("/api/core/relationships/" + relationship1.getID()))
                .andExpect(status().is(404));
        getClient(token).perform(get("/api/core/relationships/" + relationship2.getID()))
                .andExpect(status().is(404));

    }

    @Test
    public void patchUploadAddMultiAccessConditionTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                              .withTitle("Test WorkspaceItem")
                                              .withIssueDate("2019-10-01")
                                              .withFulltext("simple-article.pdf", "/local/path/simple-article.pdf", pdf)
                                              .build();

        context.restoreAuthSystemState();

        // create a list of values to use in add operation
        List<Operation> addAccessCondition = new ArrayList<>();
        List<Map<String, String>> values = new ArrayList<Map<String,String>>();
        Map<String, String> value = new HashMap<>();
        value.put("name", "openaccess");

        Map<String, String> value2 = new HashMap<>();
        value2.put("name", "administrator");

        values.add(value);
        values.add(value2);

        addAccessCondition.add(new AddOperation("/sections/upload/files/0/accessConditions", values));
        String authToken = getAuthToken(eperson.getEmail(), password);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                            .content(getPatchContent(addAccessCondition))
                            .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isOk())
                 .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("openaccess")))
                 .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[1].name", is("administrator")));

        // verify that the patch changes have been persisted
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                 .andExpect(status().isOk())
                 .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("openaccess")))
                 .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[1].name", is("administrator")));

    }

    @Test
    public void invalidCollectionConfigurationPreventItemCreationTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .withSubmitterGroup(eperson)
                                           .withTemplateItem()
                                           .withEntityType("Person")
                                           .build();

        Item templateItem = col.getTemplateItem();
        itemService.addMetadata(context, templateItem, "dspace", "entity", "type", null, "Publication");

        String authToken = getAuthToken(eperson.getEmail(), password);

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        MockMultipartFile pdfFile = new MockMultipartFile("file", "/local/path/myfile.pdf", "application/pdf", pdf);

        context.restoreAuthSystemState();

        try {
            getClient(authToken).perform(multipart("/api/submission/workspaceitems")
                                .file(pdfFile))
                                .andExpect(status().is(400));
        } finally {
            pdf.close();
        }
    }

    @Test
    public void patchUploadAddAdminRPInstallAndVerifyOnlyAdminCanView() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col")
                                                 .withSubmitterGroup(eperson).build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
                                                  .withSubmitter(eperson)
                                                  .withTitle(
                                                      "Test Item patchUploadAddAdminRPInstallAndVerifyOnlyAdminCanView")
                                                  .withIssueDate("2019-03-06")
                                                  .withFulltext("upload2.pdf", "/local/path/simple-article.pdf", pdf)
                                                  .grantLicense()
                                                  .build();
        context.restoreAuthSystemState();

        // auth
        String epersonToken = getAuthToken(eperson.getEmail(), password);
        String adminToken = getAuthToken(admin.getEmail(), password);

        // prepare patch body
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "administrator");
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(epersonToken)
            .perform(
                patch("/api/submission/workspaceitems/" + wItem.getID())
                    .content(patchBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
                    )
            .andExpect(status().isOk());

        Bitstream bitstream = wItem.getItem().getBundles().get(0).getBitstreams().get(0);
        Group adminGroup = groupService.findByName(context, Group.ADMIN);

        // verify that bitstream of workspace item has this admin RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
            .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(adminGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "administrator")
                                                                                                  )));

        // submit the workspaceitem to complete the deposit (as there is no workflow configured)
        getClient(epersonToken)
            .perform(post(BASE_REST_SERVER_URL + "/api/workflow/workflowitems")
                .content("/api/submission/workspaceitems/" + wItem.getID())
                .contentType(textUriContentType))
            .andExpect(status().isCreated());

        Group anonGroup = groupService.findByName(context, Group.ANONYMOUS);

        // verify that bitstream of workspace item still has this admin RP and no Anon READ inherited policy
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
            .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(adminGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "administrator")
                                                                                                  )))
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.not(Matchers.hasItems(
                                 ResourcePolicyMatcher
                                     .matchResourcePolicyProperties(anonGroup, null, bitstream, null, Constants.READ,
                                         null)
                                                                                                               ))));

        // Bitstream should NOT be accessible to anon or eperson user, only to admin
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                   .andExpect(status().isUnauthorized());
        getClient(epersonToken).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                               .andExpect(status().isForbidden());
        getClient(adminToken).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                             .andExpect(status().isOk());
    }

    @Test
    public void patchUploadAddOpenAccessRPInstallAndVerifyAnonCanView() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col")
                                                 .withSubmitterGroup(eperson).build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem =
            WorkspaceItemBuilder.createWorkspaceItem(context, collection).withSubmitter(eperson)
                                .withTitle("Test Item patchUploadAddOpenAccessRPInstallAndVerifyOnlyAdminCanView")
                                .withIssueDate("2019-03-06")
                                .withFulltext("upload2.pdf", "/local/path/simple-article.pdf", pdf)
                                .grantLicense()
                                .build();
        context.restoreAuthSystemState();

        // auth
        String epersonToken = getAuthToken(eperson.getEmail(), password);
        String adminToken = getAuthToken(admin.getEmail(), password);

        // prepare patch body
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "openaccess");
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(epersonToken)
            .perform(
                patch("/api/submission/workspaceitems/" + wItem.getID())
                    .content(patchBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
                    )
            .andExpect(status().isOk());

        Bitstream bitstream = wItem.getItem().getBundles().get(0).getBitstreams().get(0);

        // verify that bitstream of workspace item has this open access RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
            .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(anonymousGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "openaccess")
                                                                                                  )));

        // submit the workspaceitem to complete the deposit (as there is no workflow configured)
        getClient(epersonToken)
            .perform(post(BASE_REST_SERVER_URL + "/api/workflow/workflowitems")
                .content("/api/submission/workspaceitems/" + wItem.getID())
                .contentType(textUriContentType))
            .andExpect(status().isCreated());

        // verify that bitstream of workspace item still has this open access RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
            .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(anonymousGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "openaccess")
                                                                                                  )));

        // Bitstream should be accessible to anon
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                   .andExpect(status().isOk());
    }

    @Test
    public void patchUploadAddAdminThenOpenAccessRPInstallAndVerifyAnonCanView() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col")
                                                 .withSubmitterGroup(eperson).build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem =
            WorkspaceItemBuilder.createWorkspaceItem(context, collection).withSubmitter(eperson)
                                .withTitle("Test Item patchUploadAddOpenAccessRPInstallAndVerifyOnlyAdminCanView")
                                .withIssueDate("2019-03-06")
                                .withFulltext("upload2.pdf", "/local/path/simple-article.pdf", pdf)
                                .grantLicense()
                                .build();
        context.restoreAuthSystemState();

        // auth
        String epersonToken = getAuthToken(eperson.getEmail(), password);
        String adminToken = getAuthToken(admin.getEmail(), password);

        // prepare patch body
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "administrator");
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(epersonToken)
            .perform(
                patch("/api/submission/workspaceitems/" + wItem.getID())
                    .content(patchBody)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
                    )
            .andExpect(status().isOk());

        Bitstream bitstream = wItem.getItem().getBundles().get(0).getBitstreams().get(0);
        Group adminGroup = groupService.findByName(context, Group.ADMIN);

        // verify that bitstream of workspace item has this admin RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
            .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(adminGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "administrator")
                                                                                                  )));

        // prepare patch body
        Map<String, String> accessCondition2 = new HashMap<>();
        accessCondition2.put("name", "openaccess");
        List<Operation> ops2 = new ArrayList<>();
        ops2.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition2));
        String patchBody2 = getPatchContent(ops2);

        // submit patch and verify response
        getClient(epersonToken)
            .perform(
                patch("/api/submission/workspaceitems/" + wItem.getID())
                    .content(patchBody2)
                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON)
                    )
            .andExpect(status().isOk());

        // verify that bitstream of workspace item has this open access RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
            .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(anonymousGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "openaccess")
                                                                                                  )));

        // submit the workspaceitem to complete the deposit (as there is no workflow configured)
        getClient(epersonToken)
            .perform(post(BASE_REST_SERVER_URL + "/api/workflow/workflowitems")
                .content("/api/submission/workspaceitems/" + wItem.getID())
                .contentType(textUriContentType))
            .andExpect(status().isCreated());

        // Bitstream should be accessible to anon
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                   .andExpect(status().isOk());
    }

    /**
     * this is the same test than
     * {@link WorkspaceItemRestRepositoryIT#patchUploadAddAdminRPInstallAndVerifyOnlyAdminCanView()}
     * except than it runs with append-mode enabled
     */
    @Test
    public void patchUploadAddAdminRPInstallAndVerifyOnlyAdminCanViewInAppendModeTest() throws Exception {
        configurationService.setProperty("core.authorization.installitem.inheritance-read.append-mode", true);
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Community")
                                              .build();
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Col")
                                                 .withSubmitterGroup(eperson)
                                                 .build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
                                                  .withSubmitter(eperson)
                                                  .withTitle("Test wsItem")
                                                  .withIssueDate("2019-03-06")
                                                  .withFulltext("upload2.pdf", "/local/path/simple-article.pdf", pdf)
                                                  .grantLicense()
                                                  .build();
        context.restoreAuthSystemState();

        String epersonToken = getAuthToken(eperson.getEmail(), password);
        String adminToken = getAuthToken(admin.getEmail(), password);

        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "administrator");
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        getClient(epersonToken).perform(patch("/api/submission/workspaceitems/" + wItem.getID())
                               .content(patchBody)
                               .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                               .andExpect(status().isOk());

        Bitstream bitstream = wItem.getItem().getBundles().get(0).getBitstreams().get(0);
        Group adminGroup = groupService.findByName(context, Group.ADMIN);

        // verify that bitstream of workspace item has this admin RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(adminGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "administrator"))));

        // submit the workspaceitem to complete the deposit (as there is no workflow configured)
        getClient(epersonToken).perform(post(BASE_REST_SERVER_URL + "/api/workflow/workflowitems")
                               .content("/api/submission/workspaceitems/" + wItem.getID())
                               .contentType(textUriContentType))
                               .andExpect(status().isCreated());

        Group anonGroup = groupService.findByName(context, Group.ANONYMOUS);

        // verify that bitstream of workspace item still has this admin RP and no Anon READ inherited policy
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(adminGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "administrator"))))
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.not(Matchers.hasItems(
                                 ResourcePolicyMatcher
                                     .matchResourcePolicyProperties(anonGroup, null, bitstream, null, Constants.READ,
                                         null)))));

        // Bitstream should NOT be accessible to anon or eperson user, only to admin
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                   .andExpect(status().isUnauthorized());
        getClient(epersonToken).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                               .andExpect(status().isForbidden());
        getClient(adminToken).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                             .andExpect(status().isOk());
    }

    /**
     * this is the same test than
     * {@link WorkspaceItemRestRepositoryIT#patchUploadAddOpenAccessRPInstallAndVerifyAnonCanView()}
     * except than it runs with append-mode enabled
     */
    @Test
    public void patchUploadAddOpenAccessRPInstallAndVerifyAnonCanViewInAppendModeTest() throws Exception {
        configurationService.setProperty("core.authorization.installitem.inheritance-read.append-mode", true);
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col")
                                                 .withSubmitterGroup(eperson).build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection).withSubmitter(eperson)
                                                  .withTitle("Test wsItem")
                                                  .withIssueDate("2019-03-06")
                                                  .withFulltext("upload2.pdf", "/local/path/simple-article.pdf", pdf)
                                                  .grantLicense()
                                                  .build();
        context.restoreAuthSystemState();

        String epersonToken = getAuthToken(eperson.getEmail(), password);
        String adminToken = getAuthToken(admin.getEmail(), password);

        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "openaccess");
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(epersonToken).perform(patch("/api/submission/workspaceitems/" + wItem.getID())
                               .content(patchBody)
                               .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                               .andExpect(status().isOk());

        Bitstream bitstream = wItem.getItem().getBundles().get(0).getBitstreams().get(0);

        // verify that bitstream of workspace item has this open access RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(anonymousGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "openaccess"))));

        // submit the workspaceitem to complete the deposit (as there is no workflow configured)
        getClient(epersonToken).perform(post(BASE_REST_SERVER_URL + "/api/workflow/workflowitems")
                               .content("/api/submission/workspaceitems/" + wItem.getID())
                               .contentType(textUriContentType))
                               .andExpect(status().isCreated());

        // verify that bitstream of workspace item still has this open access RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(anonymousGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "openaccess"))));

        // Bitstream should be accessible to anon
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                   .andExpect(status().isOk());
    }

    /**
     * this is the same test than
     * {@link WorkspaceItemRestRepositoryIT#patchUploadAddAdminThenOpenAccessRPInstallAndVerifyAnonCanView()}
     * except than it runs with append-mode enabled
     */
    @Test
    public void patchUploadAddAdminThenOpenAccessRPInstallAndVerifyAnonCanViewInAppendModeTest() throws Exception {
        configurationService.setProperty("core.authorization.installitem.inheritance-read.append-mode", true);
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col")
                                                 .withSubmitterGroup(eperson).build();
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection).withSubmitter(eperson)
                                                  .withTitle("Test wsItem")
                                                  .withIssueDate("2019-03-06")
                                                  .withFulltext("upload2.pdf", "/local/path/simple-article.pdf", pdf)
                                                  .grantLicense()
                                                  .build();
        context.restoreAuthSystemState();

        String epersonToken = getAuthToken(eperson.getEmail(), password);
        String adminToken = getAuthToken(admin.getEmail(), password);

        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "administrator");
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(epersonToken).perform(patch("/api/submission/workspaceitems/" + wItem.getID())
                               .content(patchBody)
                               .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                               .andExpect(status().isOk());

        Bitstream bitstream = wItem.getItem().getBundles().get(0).getBitstreams().get(0);
        Group adminGroup = groupService.findByName(context, Group.ADMIN);

        // verify that bitstream of workspace item has this admin RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(adminGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "administrator")
                                                                                                  )));

        // prepare patch body
        Map<String, String> accessCondition2 = new HashMap<>();
        accessCondition2.put("name", "openaccess");
        List<Operation> ops2 = new ArrayList<>();
        ops2.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition2));
        String patchBody2 = getPatchContent(ops2);

        // submit patch and verify response
        getClient(epersonToken).perform(patch("/api/submission/workspaceitems/" + wItem.getID())
                               .content(patchBody2)
                               .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                               .andExpect(status().isOk());

        // verify that bitstream of workspace item has this open access RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(anonymousGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "openaccess")
                                                                                                  )));

        // submit the workspaceitem to complete the deposit (as there is no workflow configured)
        getClient(epersonToken).perform(post(BASE_REST_SERVER_URL + "/api/workflow/workflowitems")
                               .content("/api/submission/workspaceitems/" + wItem.getID())
                               .contentType(textUriContentType))
                               .andExpect(status().isCreated());

        // Bitstream should be accessible to anon
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                   .andExpect(status().isOk());
    }

    @Test
    public void patchUploadAddAdminmistratorRPAndVerifyCustomGroupCanViewInAppendModeTest() throws Exception {
        configurationService.setProperty("core.authorization.installitem.inheritance-read.append-mode", true);
        context.turnOffAuthorisationSystem();
        EPerson user = EPersonBuilder.createEPerson(context)
                .withEmail("testMyUesr@userstest.net")
                .withPassword(password)
                .build();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col")
                                                 .withSubmitterGroup(eperson).build();

        Group customGroup = cs.createDefaultReadGroup(context, collection,"BITSTREAM",Constants.DEFAULT_BITSTREAM_READ);
        groupService.addMember(context, customGroup, user);

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection).withSubmitter(eperson)
                                                  .withTitle("Test wsItem")
                                                  .withIssueDate("2019-03-06")
                                                  .withFulltext("upload2.pdf", "/local/path/simple-article.pdf", pdf)
                                                  .grantLicense()
                                                  .build();
        context.restoreAuthSystemState();

        String userToken = getAuthToken(user.getEmail(), password);
        String epersonToken = getAuthToken(eperson.getEmail(), password);
        String adminToken = getAuthToken(admin.getEmail(), password);

        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "administrator");
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(epersonToken).perform(patch("/api/submission/workspaceitems/" + wItem.getID())
                               .content(patchBody)
                               .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                               .andExpect(status().isOk());

        Bitstream bitstream = wItem.getItem().getBundles().get(0).getBitstreams().get(0);
        Group adminGroup = groupService.findByName(context, Group.ADMIN);

        // verify that bitstream of workspace item has this admin RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(adminGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "administrator")
                                                                                                  )));

        // submit the workspaceitem to complete the deposit (as there is no workflow configured)
        getClient(epersonToken).perform(post(BASE_REST_SERVER_URL + "/api/workflow/workflowitems")
                               .content("/api/submission/workspaceitems/" + wItem.getID())
                               .contentType(textUriContentType))
                               .andExpect(status().isCreated());

        // Bitstream should be accessible to user
        getClient(userToken).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                   .andExpect(status().isOk());

        // Bitstream should be not accessible to anon
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                   .andExpect(status().isUnauthorized());
    }

    @Test
    public void patchUploadAddAdminmistratorRPAndVerifyCustomGroupCannotViewTest() throws Exception {
        context.turnOffAuthorisationSystem();
        EPerson user = EPersonBuilder.createEPerson(context)
                .withEmail("testMyUesr@userstest.net")
                .withPassword(password)
                .build();
        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col")
                                                 .withSubmitterGroup(eperson).build();

        Group customGroup = cs.createDefaultReadGroup(context, collection,"BITSTREAM",Constants.DEFAULT_BITSTREAM_READ);
        groupService.addMember(context, customGroup, user);

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection).withSubmitter(eperson)
                                                  .withTitle("Test wsItem")
                                                  .withIssueDate("2019-03-06")
                                                  .withFulltext("upload2.pdf", "/local/path/simple-article.pdf", pdf)
                                                  .grantLicense()
                                                  .build();
        context.restoreAuthSystemState();

        String userToken = getAuthToken(user.getEmail(), password);
        String epersonToken = getAuthToken(eperson.getEmail(), password);
        String adminToken = getAuthToken(admin.getEmail(), password);

        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "administrator");
        List<Operation> ops = new ArrayList<>();
        ops.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));
        String patchBody = getPatchContent(ops);

        // submit patch and verify response
        getClient(epersonToken).perform(patch("/api/submission/workspaceitems/" + wItem.getID())
                               .content(patchBody)
                               .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                               .andExpect(status().isOk());

        Bitstream bitstream = wItem.getItem().getBundles().get(0).getBitstreams().get(0);
        Group adminGroup = groupService.findByName(context, Group.ADMIN);

        // verify that bitstream of workspace item has this admin RP
        getClient(adminToken).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.hasItems(
                                 ResourcePolicyMatcher.matchResourcePolicyProperties(adminGroup, null, bitstream,
                                     ResourcePolicy.TYPE_CUSTOM, Constants.READ, "administrator")
                                                                                                  )));

        // submit the workspaceitem to complete the deposit (as there is no workflow configured)
        getClient(epersonToken).perform(post(BASE_REST_SERVER_URL + "/api/workflow/workflowitems")
                               .content("/api/submission/workspaceitems/" + wItem.getID())
                               .contentType(textUriContentType))
                               .andExpect(status().isCreated());

        // Bitstream should be accessible to user
        getClient(userToken).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                   .andExpect(status().isForbidden());

        // Bitstream should be not accessible to anon
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                   .andExpect(status().isUnauthorized());
    }

    @Test
    public void requiredQualdropTest() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).build();
        Collection collection = CollectionBuilder.createCollection(context, community, "123456789/qualdrop-test")
            .withName("Test name")
            .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);

        MetadataFieldName issnFieldName = new MetadataFieldName("dc", "identifier", "issn");
        MetadataFieldName isbnFieldName = new MetadataFieldName("dc", "identifier", "isbn");
        MetadataFieldName citationFieldName = new MetadataFieldName("dc", "identifier", "citation");

        WorkspaceItem workspaceItem1 = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withTitle("test workspace item 1")
            .build();
        itemService.setMetadataSingleValue(context, workspaceItem1.getItem(), issnFieldName, null, "12");

        WorkspaceItem workspaceItem2 = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withTitle("test workspace item 2")
            .build();
        itemService.setMetadataSingleValue(context, workspaceItem2.getItem(), issnFieldName, null, "13");
        itemService.setMetadataSingleValue(context, workspaceItem2.getItem(), isbnFieldName, null, "14");

        WorkspaceItem workspaceItem3 = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withTitle("test workspace item 3")
            .build();
        itemService.setMetadataSingleValue(context, workspaceItem3.getItem(),citationFieldName, null, "citation");

        context.restoreAuthSystemState();

        String authToken = getAuthToken(admin.getEmail(), password);


        String workspaceItemsUri = "/api/submission/workspaceitems/";
        String errorPath = "$.errors";
        getClient(authToken).perform(get(workspaceItemsUri + workspaceItem1.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath(errorPath).doesNotExist());

        getClient(authToken).perform(get(workspaceItemsUri + workspaceItem2.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath(errorPath).doesNotExist());

        getClient(authToken).perform(get(workspaceItemsUri + workspaceItem3.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.errors[?(@.message=='error.validation.required')]",
                contains(
                    hasJsonPath("$.paths", contains(
                        hasJsonPath("$", Matchers.is("/sections/qualdroptest/dc.identifier"))
                    )))));
    }
    @Test
    public void patchAccesConditionDiscoverableTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();
        witem.getItem().setDiscoverable(false);

        ResourcePolicyBuilder.createResourcePolicy(context, null, adminGroup).withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("administrator")
                             .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(false)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());

        List<Operation> replaceVisibility = new ArrayList<Operation>();
        replaceVisibility.add(new ReplaceOperation("/sections/defaultAC/discoverable", true));

        String patchBody = getPatchContent(replaceVisibility);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());
    }

    @Test
    public void patchAccesConditionDiscoverableWrongValueTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name").doesNotExist());

        List<Operation> replaceVisibility = new ArrayList<Operation>();
        replaceVisibility.add(new ReplaceOperation("/sections/defaultAC/discoverable", "wrongValue"));

        String patchBody = getPatchContent(replaceVisibility);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void patcDiscoverableWithAccesConditionConfigurationDiscoverableDisabledTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity,
                                                             "123456789/accessCondition-not-discoverable")
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.notDiscoverable.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.notDiscoverable.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.notDiscoverable.accessConditions[1].name").doesNotExist());

        List<Operation> replaceVisibility = new ArrayList<Operation>();
        replaceVisibility.add(new ReplaceOperation("/sections/notDiscoverable/discoverable", false));

        String patchBody = getPatchContent(replaceVisibility);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isUnprocessableEntity());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.notDiscoverable.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.notDiscoverable.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.notDiscoverable.accessConditions[1].name").doesNotExist());
    }

    @Test
    public void patchAddAccesConditionTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name").doesNotExist());

        List<Operation> addAccessCondition = new ArrayList<Operation>();
        Map<String, String> accessCondition = new HashMap<String, String>();
        accessCondition.put("name", "administrator");
        addAccessCondition.add(new AddOperation("/sections/defaultAC/accessConditions/-", accessCondition));

        String patchBody = getPatchContent(addAccessCondition);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                              is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());
    }

    @Test
    public void patchAddNotSupportedAccesConditionTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name").doesNotExist());

        List<Operation> addAccessCondition = new ArrayList<Operation>();
        Map<String, String> accessCondition = new HashMap<String, String>();
        accessCondition.put("name", "notSupported");
        addAccessCondition.add(new AddOperation("/sections/defaultAC/accessConditions/-", accessCondition));

        String patchBody = getPatchContent(addAccessCondition);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isUnprocessableEntity());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name").doesNotExist());
    }

    @Test
    public void patchAddAccesConditionReplaceCompletelyTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name").doesNotExist());

        List<Operation> addAccessCondition = new ArrayList<Operation>();
        List<Map<String, String>> accessConditions = new ArrayList<Map<String,String>>();

        Map<String, String> accessCondition1 = new HashMap<String, String>();
        accessCondition1.put("name", "administrator");
        accessConditions.add(accessCondition1);

        Map<String, String> accessCondition2 = new HashMap<String, String>();
        accessCondition2.put("name", "openaccess");
        accessConditions.add(accessCondition2);

        addAccessCondition.add(new AddOperation("/sections/defaultAC/accessConditions",
                               accessConditions));

        String patchBody = getPatchContent(addAccessCondition);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());
    }

    @Test
    public void patchRemoveAllAccesConditionsTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, adminGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("administrator")
                             .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                              is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());

        List<Operation> removeAccessConditions = new ArrayList<Operation>();
        removeAccessConditions.add(new RemoveOperation("/sections/defaultAC/accessConditions"));

        String patchBody = getPatchContent(removeAccessConditions);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name").doesNotExist());
    }

    @Test
    public void patchRemoveSpecificAccesConditionsTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

ResourcePolicyBuilder.createResourcePolicy(context, null, adminGroup)
                     .withDspaceObject(witem.getItem())
                     .withPolicyType(TYPE_CUSTOM)
                     .withName("administrator")
                     .build();

        LocalDate date = LocalDate.of(2020, 2, 1);

        ResourcePolicyBuilder.createResourcePolicy(context, null, embargoedGroup1)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("embargoed")
                             .withStartDate(date)
                             .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                              is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name",
                                              is("embargoed")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[3].name").doesNotExist());

        List<Operation> removeAccessConditions = new ArrayList<Operation>();
        // we want to remove the second resource policy
        removeAccessConditions.add(new RemoveOperation("/sections/defaultAC/accessConditions/1"));

        String patchBody = getPatchContent(removeAccessConditions);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                     is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                     is("embargoed")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());
    }

    @Test
    public void patchRemoveFirstAccesConditionsTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

ResourcePolicyBuilder.createResourcePolicy(context, null, adminGroup)
                     .withDspaceObject(witem.getItem())
                     .withPolicyType(TYPE_CUSTOM)
                     .withName("administrator")
                     .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                              is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());

        List<Operation> removeAccessConditions = new ArrayList<Operation>();
        // we want to remove the second resource policy
        removeAccessConditions.add(new RemoveOperation("/sections/defaultAC/accessConditions/0"));

        String patchBody = getPatchContent(removeAccessConditions);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                     is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name").doesNotExist());
    }

    @Test
    public void patchRemoveAccesConditionsIdxNotSupportedTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

ResourcePolicyBuilder.createResourcePolicy(context, null, adminGroup)
                     .withDspaceObject(witem.getItem())
                     .withPolicyType(TYPE_CUSTOM)
                     .withName("administrator")
                     .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                              is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());

        List<Operation> removeAccessConditions = new ArrayList<Operation>();
        // we want to remove the second resource policy
        removeAccessConditions.add(new RemoveOperation("/sections/defaultAC/accessConditions/2"));

        String patchBody = getPatchContent(removeAccessConditions);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isUnprocessableEntity());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                     is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                     is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());
    }

    @Test
    public void patchRemoveAccesConditionsUnprocessableEntityTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

ResourcePolicyBuilder.createResourcePolicy(context, null, adminGroup)
                     .withDspaceObject(witem.getItem())
                     .withPolicyType(TYPE_CUSTOM)
                     .withName("administrator")
                     .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                              is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());

        List<Operation> removeAccessConditions = new ArrayList<Operation>();
        // we want to remove the second resource policy
        removeAccessConditions.add(new RemoveOperation("/sections/defaultAC/accessConditions/-"));

        String patchBody = getPatchContent(removeAccessConditions);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isUnprocessableEntity());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                     is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                     is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());
    }

    @Test
    public void patchReplaceAccesConditionTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

ResourcePolicyBuilder.createResourcePolicy(context, null, adminGroup)
                     .withDspaceObject(witem.getItem())
                     .withPolicyType(TYPE_CUSTOM)
                     .withName("administrator")
                     .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                              is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());

        List<Operation> replaceAccessCondition = new ArrayList<Operation>();
        Map<String, String> accessCondition = new HashMap<String, String>();
        accessCondition.put("name", "embargo");
        accessCondition.put("startDate", "2021-10-23");
        replaceAccessCondition.add(new ReplaceOperation("/sections/defaultAC/accessConditions/1",
                               accessCondition));

        String patchBody = getPatchContent(replaceAccessCondition);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                     is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                     is("embargo")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].startDate",
                                     is("2021-10-23")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());
    }

    @Test
    public void patchReplaceAccesConditionsUpdateEmbargoStartDateTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

        LocalDate date = LocalDate.of(2020, 2, 1);

        ResourcePolicyBuilder.createResourcePolicy(context, null, embargoedGroup1)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("embargo")
                             .withStartDate(date)
                             .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                              is("embargo")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].startDate",
                                              is("2020-02-01")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());

        List<Operation> replaceAccessCondition = new ArrayList<Operation>();
        Map<String, String> accessCondition = new HashMap<String, String>();
        accessCondition.put("value", "2021-12-31");
        replaceAccessCondition.add(new ReplaceOperation("/sections/defaultAC/accessConditions/1/startDate",
                               accessCondition));

        String patchBody = getPatchContent(replaceAccessCondition);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                     is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                     is("embargo")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].startDate",
                                     is("2021-12-31")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist());
    }

    @Test
    public void patchReplaceAccesConditionsFromOpenaccessToAdministratorTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(witem.getItem())
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("openaccess")
                             .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                              is("openaccess")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name").doesNotExist());

        List<Operation> replaceAccessCondition = new ArrayList<Operation>();
        Map<String, String> accessCondition = new HashMap<String, String>();
        accessCondition.put("value", "administrator");
        replaceAccessCondition.add(new ReplaceOperation("/sections/defaultAC/accessConditions/0/name",
                               accessCondition));

        String patchBody = getPatchContent(replaceAccessCondition);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                     is("administrator")))
                             .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name").doesNotExist());
    }

    @Test
    public void affterAddingAccessConditionBitstreamMustBeDownloadableTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson submitter = EPersonBuilder.createEPerson(context)
                                          .withEmail("submitter@example.com")
                                          .withPassword(password)
                                          .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection collection1 = CollectionBuilder.createCollection(context, parentCommunity)
                                                  .withName("Collection 1")
                                                  .build();

        Bitstream bitstream = null;
        WorkspaceItem witem = null;

        String bitstreamContent = "0123456789";

        try (InputStream is = IOUtils.toInputStream(bitstreamContent, Charset.defaultCharset())) {

            context.setCurrentUser(submitter);
            witem = WorkspaceItemBuilder.createWorkspaceItem(context, collection1)
                                        .withTitle("Test WorkspaceItem")
                                        .withIssueDate("2019-10-01")
                                        .build();

            bitstream = BitstreamBuilder.createBitstream(context, witem.getItem(), is)
                                        .withName("Test bitstream")
                                        .withDescription("This is a bitstream to test range requests")
                                        .withMimeType("text/plain")
                                        .build();

            context.restoreAuthSystemState();

            String tokenEPerson = getAuthToken(eperson.getEmail(), password);
            String tokenSubmitter = getAuthToken(submitter.getEmail(), password);

            // submitter can download the bitstream
            getClient(tokenSubmitter).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                                     .andExpect(status().isOk())
                                     .andExpect(header().string("Accept-Ranges", "bytes"))
                                     .andExpect(header().string("ETag", "\"" + bitstream.getChecksum() + "\""))
                                     .andExpect(content().contentType("text/plain;charset=UTF-8"))
                                     .andExpect(content().bytes(bitstreamContent.getBytes()));

            // others can't download the bitstream
            getClient(tokenEPerson).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                                   .andExpect(status().isForbidden());

            // create a list of values to use in add operation
            List<Operation> addAccessCondition = new ArrayList<>();
            List<Map<String, String>> accessConditions = new ArrayList<Map<String,String>>();

            Map<String, String> value = new HashMap<>();
            value.put("name", "administrator");
            accessConditions.add(value);

            addAccessCondition.add(new AddOperation("/sections/upload/files/0/accessConditions", accessConditions));

            String patchBody = getPatchContent(addAccessCondition);
            getClient(tokenSubmitter).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                     .content(patchBody)
                                     .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                                     .andExpect(status().isOk())
                         .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name",is("administrator")))
                         .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate",nullValue()))
                         .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", nullValue()));

            // verify that the patch changes have been persisted
            getClient(tokenSubmitter).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                                     .andExpect(status().isOk())
                         .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name",is("administrator")))
                         .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate",nullValue()))
                         .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", nullValue()));

            // submitter can download the bitstream jet
            getClient(tokenSubmitter).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                                     .andExpect(status().isOk())
                                     .andExpect(header().string("Accept-Ranges", "bytes"))
                                     .andExpect(header().string("ETag", "\"" + bitstream.getChecksum() + "\""))
                                     .andExpect(content().contentType("text/plain;charset=UTF-8"))
                                     .andExpect(content().bytes(bitstreamContent.getBytes()));

            // others can't download the bitstream
            getClient(tokenEPerson).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
                                   .andExpect(status().isForbidden());
        }
    }

    @Test
    public void affterAddingAccessConditionItemMustBeAccessibleTest() throws Exception {
        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.turnOffAuthorisationSystem();

        EPerson submitter = EPersonBuilder.createEPerson(context)
                                          .withEmail("submitter@example.com")
                                          .withPassword(password)
                                          .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        context.setCurrentUser(submitter);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Example Title")
                                                  .withIssueDate("2019-11-21")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        context.restoreAuthSystemState();

        String tokenSubmitter = getAuthToken(submitter.getEmail(), password);
        String tokenEPerson = getAuthToken(eperson.getEmail(), password);

        // submitter can see the item
        getClient(tokenSubmitter).perform(get("/api/core/items/" + witem.getItem().getID()))
                                 .andExpect(status().isOk())
                                 .andExpect(jsonPath("$",  ItemMatcher.matchItemWithTitleAndDateIssued(witem.getItem(),
                                         "Example Title", "2019-11-21")));

        // others can't see the item
        getClient(tokenEPerson).perform(get("/api/core/items/" + witem.getItem().getID()))
                               .andExpect(status().isForbidden());

        getClient(tokenSubmitter).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                               .andExpect(status().isOk())
                               .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                               .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name")
                               .doesNotExist());

        List<Operation> addAccessCondition = new ArrayList<Operation>();
        List<Map<String, String>> accessConditions = new ArrayList<Map<String,String>>();

        Map<String, String> accessCondition2 = new HashMap<String, String>();
        accessCondition2.put("name", "administrator");
        accessConditions.add(accessCondition2);

        addAccessCondition.add(new AddOperation("/sections/defaultAC/accessConditions",
                               accessConditions));

        String patchBody = getPatchContent(addAccessCondition);
        getClient(tokenSubmitter).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                 .content(patchBody)
                                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                                 .andExpect(status().isOk());

        getClient(tokenSubmitter).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                              .andExpect(status().isOk())
                              .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                              .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name", is("administrator")))
                              .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name").doesNotExist());

        getClient(tokenSubmitter).perform(get("/api/core/items/" + witem.getItem().getID()))
                                 .andExpect(status().isOk())
                                 .andExpect(jsonPath("$",  ItemMatcher.matchItemWithTitleAndDateIssued(witem.getItem(),
                                         "Example Title", "2019-11-21")));

        getClient(tokenEPerson).perform(get("/api/core/items/" + witem.getItem().getID()))
                               .andExpect(status().isForbidden());
    }

    @Test
    public void verifyCorrectInheritanceOfAccessConditionTest() throws Exception {
        context.turnOffAuthorisationSystem();

        Group anonymousGroup = EPersonServiceFactory.getInstance().getGroupService()
                                                    .findByName(context, Group.ANONYMOUS);
        Group adminGroup = EPersonServiceFactory.getInstance().getGroupService()
                                                .findByName(context, Group.ADMIN);

        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Com")
                                              .build();
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Col")
                                                 .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        InputStream xml = getClass().getResourceAsStream("pubmed-test.xml");

        final MockMultipartFile xmlFile = new MockMultipartFile("file", "/local/path/pubmed-test.xml",
                                                                "application/xml", xml);

        WorkspaceItem wItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
                             .withTitle("My Article")
                             .withIssueDate("2019-03-16")
                             .withFulltext("upload.pdf", "/local/path/simple-article.pdf", pdf)
                             .grantLicense()
                             .build();

        Bundle bundle = wItem.getItem().getBundles().get(0);
        Bitstream bitstream = bundle.getBitstreams().get(0);

        context.restoreAuthSystemState();

        String tokenEPerson = getAuthToken(eperson.getEmail(), password);
        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        List<Operation> addAccessCondition = new ArrayList<Operation>();
        List<Map<String, String>> accessConditions = new ArrayList<Map<String,String>>();

        Map<String, String> accessCondition1 = new HashMap<String, String>();
        accessCondition1.put("name", "administrator");
        accessConditions.add(accessCondition1);

        Map<String, String> accessCondition2 = new HashMap<String, String>();
        accessCondition2.put("name", "embargo");
        accessCondition2.put("startDate", "2022-01-31T01:00:00Z");
        accessConditions.add(accessCondition2);

        addAccessCondition.add(new AddOperation("/sections/defaultAC/accessConditions",
                               accessConditions));

        String patchBody = getPatchContent(addAccessCondition);
        // add access conditions
        getClient(tokenEPerson).perform(patch("/api/submission/workspaceitems/" + wItem.getID())
                               .content(patchBody)
                               .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                               .andExpect(status().isOk());

        getClient(tokenEPerson).perform(get("/api/submission/workspaceitems/" + wItem.getID()))
                               .andExpect(status().isOk())
                               .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                               .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                                is("administrator")))
                               .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                                is("embargo")))
                               .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist())
                               .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", empty()))
                               .andExpect(jsonPath("$.sections.upload.files[1]").doesNotExist());

        // upload second file
        getClient(tokenEPerson).perform(multipart("/api/submission/workspaceitems/" + wItem.getID())
                               .file(xmlFile))
                               .andExpect(status().isCreated());

        // prepare patch body with accessCondition for second file
        List<Operation> ops = new ArrayList<>();
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "embargo");
        accessCondition.put("startDate", "2022-03-22T01:00:00Z");
        ops.add(new AddOperation("/sections/upload/files/1/accessConditions/-", accessCondition));
        patchBody = getPatchContent(ops);

        // submit patch
        getClient(tokenEPerson).perform(patch("/api/submission/workspaceitems/" + wItem.getID())
                               .content(patchBody)
                               .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                               .andExpect(status().isOk());

        // verify if the access conditions have been applied correctly
        getClient(tokenEPerson).perform(get("/api/submission/workspaceitems/" + wItem.getID()))
                               .andExpect(status().isOk())
                               .andExpect(jsonPath("$.sections.defaultAC.discoverable", is(true)))
                               .andExpect(jsonPath("$.sections.defaultAC.accessConditions[0].name",
                                                is("administrator")))
                               .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].name",
                                                is("embargo")))
                               .andExpect(jsonPath("$.sections.defaultAC.accessConditions[1].startDate",
                                                is("2022-01-31")))
                               .andExpect(jsonPath("$.sections.defaultAC.accessConditions[2].name").doesNotExist())
                               .andExpect(jsonPath("$.sections.upload.files[0].accessConditions", empty()))
                               .andExpect(jsonPath("$.sections.upload.files[1].accessConditions[0].name",
                                                is("embargo")))
                               .andExpect(jsonPath("$.sections.upload.files[1].accessConditions[0].startDate",
                                                is("2022-03-22")));

        // submit the workspaceitem to complete the deposit
        getClient(tokenAdmin).perform(post("/api/workflow/workflowitems")
                             .content("/api/submission/workspaceitems/" + wItem.getID())
                             .contentType(textUriContentType))
                             .andExpect(status().isCreated());

        // verify bundle policies
        getClient(tokenAdmin).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", bundle.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.containsInAnyOrder(
                                     ResourcePolicyMatcher.matchResourcePolicyProperties(adminGroup, null,
                                             bundle, ResourcePolicy.TYPE_CUSTOM, Constants.READ, "administrator"),
                                     ResourcePolicyMatcher.matchResourcePolicyProperties(anonymousGroup, null,
                                             bundle, ResourcePolicy.TYPE_CUSTOM, Constants.READ, "embargo")
                              )))
                             .andExpect(jsonPath("$.page.totalElements", is(2)));

        // verify bitstream policies
        getClient(tokenAdmin).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", bitstream.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.containsInAnyOrder(
                                     ResourcePolicyMatcher.matchResourcePolicyProperties(adminGroup, null,
                                             bitstream, ResourcePolicy.TYPE_CUSTOM, Constants.READ, "administrator"),
                                     ResourcePolicyMatcher.matchResourcePolicyProperties(anonymousGroup, null,
                                             bitstream, ResourcePolicy.TYPE_CUSTOM, Constants.READ, "embargo")
                              )))
                             .andExpect(jsonPath("$.page.totalElements", is(2)));

        // verify item policies
        getClient(tokenAdmin).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", wItem.getItem().getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", Matchers.containsInAnyOrder(
                                     ResourcePolicyMatcher.matchResourcePolicyProperties(adminGroup, null,
                                          wItem.getItem(), ResourcePolicy.TYPE_CUSTOM, Constants.READ, "administrator"),
                                     ResourcePolicyMatcher.matchResourcePolicyProperties(anonymousGroup, null,
                                          wItem.getItem(), ResourcePolicy.TYPE_CUSTOM, Constants.READ, "embargo")
                              )))
                             .andExpect(jsonPath("$.page.totalElements", is(2)));

        bundle = context.reloadEntity(bundle);
        Bitstream bitstream2 =  bundle.getBitstreams().get(1);

        // verify bitstream2 policies
        getClient(tokenAdmin).perform(get("/api/authz/resourcepolicies/search/resource")
                             .param("uuid", bitstream2.getID().toString()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$._embedded.resourcepolicies", contains(
                                     ResourcePolicyMatcher.matchResourcePolicyProperties(anonymousGroup, null,
                                             bitstream2, ResourcePolicy.TYPE_CUSTOM, Constants.READ, "embargo")
                              )))
                             .andExpect(jsonPath("$.page.totalElements", is(1)));
    }

    @Test
    public void createItemWithoutEntityTypeIfCollectionHasBlankEntityType() throws Exception {
        context.turnOffAuthorisationSystem();

        Community community = CommunityBuilder.createCommunity(context)
            .withName("community")
            .build();

        Collection collection1 = CollectionBuilder.createCollection(context, community)
            .withName("Collection 1")
            // NOTE: has non-empty entity type
            .withEntityType("Person")
            .build();

        Collection collection2 = CollectionBuilder.createCollection(context, community)
            .withName("Collection 2")
            // NOTE: has empty entity type, this is by default the case when a collection is created in the GUI
            .withEntityType("")
            .build();

        // expect that this item has dspace.entity.type = Person
        Item item1 = ItemBuilder.createItem(context, collection1)
            .withTitle("item 1")
            .build();

        // expect that this item does not have dspace.entity.type at all
        Item item2 = ItemBuilder.createItem(context, collection2)
            .withTitle("item 2")
            .build();

        context.restoreAuthSystemState();

        // test item 1
        getClient().perform(get("/api/core/items/" + item1.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.metadata", allOf(
                matchMetadata("dc.title", "item 1"),
                matchMetadata("dspace.entity.type", "Person")
            )));

        // test item 2
        getClient().perform(get("/api/core/items/" + item2.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.metadata", allOf(
                matchMetadata("dc.title", "item 2"),
                matchMetadataDoesNotExist("dspace.entity.type")
            )));
    }

    @Test
    public void verifyBitstreamPolicyNotDuplicatedTest() throws Exception {
        context.turnOffAuthorisationSystem();

        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();

        // Create item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
                .withTitle("Workspace Item")
                .withIssueDate("2019-01-01")
                .grantLicense()
                .build();

        // Add a bitstream to the item
        String bitstreamContent = "ThisIsSomeDummyText";
        Bitstream bitstream = null;
        try (InputStream is = IOUtils.toInputStream(bitstreamContent, StandardCharsets.UTF_8)) {
            bitstream = BitstreamBuilder.createBitstream(context, witem.getItem(), is)
                    .withName("Bitstream")
                    .withMimeType("text/plain").build();
        }

        context.restoreAuthSystemState();

        String adminToken = getAuthToken(admin.getEmail(), password);
        Group anonymousGroup = groupService.findByName(context, Group.ANONYMOUS);

        // Create access condition
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "openaccess");

        // Add access condition
        List<Operation> addAccessCondition = new ArrayList<>();
        addAccessCondition.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));

        String patchBody = getPatchContent(addAccessCondition);
        getClient(adminToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

        // Deposit the item
        getClient(adminToken).perform(post("/api/workflow/workflowitems")
                .content("/api/submission/workspaceitems/" + witem.getID())
                .contentType(textUriContentType))
                .andExpect(status().isCreated());

        // Bitstream access policies are as expected and there are no duplicates
        getClient(adminToken)
                .perform(get("/api/authz/resourcepolicies/search/resource")
                .param("uuid", bitstream.getID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.resourcepolicies",
                        Matchers.hasItems(ResourcePolicyMatcher.matchResourcePolicyProperties(anonymousGroup, null,
                                bitstream, ResourcePolicy.TYPE_CUSTOM, Constants.READ, "openaccess"))))
                .andExpect(jsonPath("$.page.totalElements", is(1)));
    }

    @Test
    public void verifyUnexistingBitstreamPolicyIsDeniedTest() throws Exception {
        context.turnOffAuthorisationSystem();

        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();

        // Create item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
                .withTitle("Workspace Item")
                .withIssueDate("2019-01-01")
                .grantLicense()
                .build();

        // Add a bitstream to the item
        String bitstreamContent = "ThisIsSomeDummyText";
        Bitstream bitstream = null;
        try (InputStream is = IOUtils.toInputStream(bitstreamContent, StandardCharsets.UTF_8)) {
            bitstream = BitstreamBuilder.createBitstream(context, witem.getItem(), is)
                    .withName("Bitstream")
                    .withMimeType("text/plain").build();
        }

        context.restoreAuthSystemState();

        String adminToken = getAuthToken(admin.getEmail(), password);
        Group anonymousGroup = groupService.findByName(context, Group.ANONYMOUS);

        // Create unexisting access condition
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "t3st");

        // Add access condition
        List<Operation> addAccessCondition = new ArrayList<>();
        addAccessCondition.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));

        // Entity is unprocessable
        String patchBody = getPatchContent(addAccessCondition);
        getClient(adminToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void verifyUnconfiguredBitstreamPolicyIsDeniedTest() throws Exception {
        context.turnOffAuthorisationSystem();

        Community community = CommunityBuilder.createCommunity(context).withName("Com").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Col").build();

        // Create item
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
                .withTitle("Workspace Item")
                .withIssueDate("2019-01-01")
                .grantLicense()
                .build();

        // Add a bitstream to the item
        String bitstreamContent = "ThisIsSomeDummyText";
        Bitstream bitstream = null;
        try (InputStream is = IOUtils.toInputStream(bitstreamContent, StandardCharsets.UTF_8)) {
            bitstream = BitstreamBuilder.createBitstream(context, witem.getItem(), is)
                    .withName("Bitstream")
                    .withMimeType("text/plain").build();
        }

        context.restoreAuthSystemState();

        String adminToken = getAuthToken(admin.getEmail(), password);
        Group anonymousGroup = groupService.findByName(context, Group.ANONYMOUS);

        // Access condition exists but it is not configured in access-conditions.xml
        Map<String, String> accessCondition = new HashMap<>();
        accessCondition.put("name", "networkAdministration");

        // Add access condition
        List<Operation> addAccessCondition = new ArrayList<>();
        addAccessCondition.add(new AddOperation("/sections/upload/files/0/accessConditions/-", accessCondition));

        // Entity is unprocessable
        String patchBody = getPatchContent(addAccessCondition);
        getClient(adminToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void opfPolicySectionCacheTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Workspace Item 1")
                                                  .withIssueDate("2021-11-21")
                                                  .withAuthor("Smith, Donald")
                                                  .withIssn("2731-0582")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        context.restoreAuthSystemState();

        AtomicReference<String> retrievalTime = new AtomicReference<String>();
        AtomicReference<String> retrievalTime2 = new AtomicReference<String>();

        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.error", is(false)))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals[0].titles[0]",
                                         is("Nature Synthesis")))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals[0].issns[0]",
                                         is("2731-0582")))))
                        .andDo(result -> retrievalTime.set(read(
                               result.getResponse().getContentAsString(), "$.sections.opfPolicies.retrievalTime")));

        Instant date = Instant.parse(retrievalTime.get());

        // reload page, to verify that the retrievalTime is not changed
        getClient(token).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.error", is(false)))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals[0].titles[0]",
                                         is("Nature Synthesis")))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals[0].issns[0]",
                                         is("2731-0582")))))
                        .andDo(result -> retrievalTime2.set(read(
                               result.getResponse().getContentAsString(), "$.sections.opfPolicies.retrievalTime")));

        Instant date2 = Instant.parse(retrievalTime2.get());

        assertEquals(date, date2);

        // create a list of values to use in add operation
        List<Operation> operations = new ArrayList<>();
        operations.add(new RemoveOperation("/sections/opfPolicies/retrievalTime"));

        // empty the cache and verify the retrivatTime
        String patchBody = getPatchContent(operations);
        getClient(token).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.error", is(false)))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals[0].titles[0]",
                                         is("Nature Synthesis")))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals[0].issns[0]",
                                         is("2731-0582")))))
                        .andDo(result -> retrievalTime.set(read(
                               result.getResponse().getContentAsString(), "$.sections.opfPolicies.retrievalTime")));

        date = Instant.parse(retrievalTime.get());

        assertTrue(date.isAfter(date2));

        // reload page, to verify that the retrievalTime is not changed
        getClient(token).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.error", is(false)))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals[0].titles[0]",
                                         is("Nature Synthesis")))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals[0].issns[0]",
                                         is("2731-0582")))))
                        .andDo(result -> retrievalTime2.set(read(
                               result.getResponse().getContentAsString(), "$.sections.opfPolicies.retrievalTime")));

        date2 = Instant.parse(retrievalTime2.get());
        assertEquals(date, date2);
    }

    @Test
    public void opfPolicySectionWithWrongIssnCacheTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Workspace Item 1")
                                                  .withIssueDate("2021-11-21")
                                                  .withAuthor("Smith, Donald")
                                                  .withIssn("0000-0000")
                                                  .withSubject("ExtraEntry")
                                                  .build();

        context.restoreAuthSystemState();

        AtomicReference<String> retrievalTime = new AtomicReference<String>();
        AtomicReference<String> retrievalTime2 = new AtomicReference<String>();

        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.error", is(true)))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                              hasJsonPath("$.sections.opfPolicies.opfResponse.message", is("No results found")))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals", nullValue()))))
                        .andDo(result -> retrievalTime.set(read(
                               result.getResponse().getContentAsString(), "$.sections.opfPolicies.retrievalTime")));

        Instant date = Instant.parse(retrievalTime.get());

        // reload page, to verify that the retrievalTime is not changed
        getClient(token).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.error", is(true)))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                              hasJsonPath("$.sections.opfPolicies.opfResponse.message", is("No results found")))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals", nullValue()))))
                        .andDo(result -> retrievalTime2.set(read(
                               result.getResponse().getContentAsString(), "$.sections.opfPolicies.retrievalTime")));

        Instant date2 = Instant.parse(retrievalTime2.get());

        assertEquals(date, date2);

        // create a list of values to use in add operation
        List<Operation> operations = new ArrayList<>();
        operations.add(new RemoveOperation("/sections/opfPolicies/retrievalTime"));

        // empty the cache and verify the retrivatTime
        String patchBody = getPatchContent(operations);
        getClient(token).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                        .content(patchBody)
                        .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.error", is(true)))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                              hasJsonPath("$.sections.opfPolicies.opfResponse.message", is("No results found")))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals", nullValue()))))
                        .andDo(result -> retrievalTime.set(read(
                               result.getResponse().getContentAsString(), "$.sections.opfPolicies.retrievalTime")));

        date = Instant.parse(retrievalTime.get());

        assertTrue(date.isAfter(date2));

        // reload page, to verify that the retrievalTime is not changed
        getClient(token).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.error", is(true)))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                              hasJsonPath("$.sections.opfPolicies.opfResponse.message", is("No results found")))))
                        .andExpect(jsonPath("$", Matchers.allOf(
                                hasJsonPath("$.sections.opfPolicies.opfResponse.journals", nullValue()))))
                        .andDo(result -> retrievalTime2.set(read(
                               result.getResponse().getContentAsString(), "$.sections.opfPolicies.retrievalTime")));

        date2 = Instant.parse(retrievalTime2.get());
        assertEquals(date, date2);
    }

    @Test
    public void supervisionOrdersLinksTest() throws Exception {

        context.turnOffAuthorisationSystem();

        parentCommunity =
            CommunityBuilder.createCommunity(context)
                            .withName("Parent Community")
                            .build();

        Collection col1 =
            CollectionBuilder.createCollection(context, parentCommunity)
                             .withName("Collection 1")
                             .build();

        WorkspaceItem witem =
            WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                .withTitle("Workspace Item 1")
                                .withIssueDate("2022-12-12")
                                .withAuthor("Eskander, Mohamed")
                                .withSubject("ExtraEntry")
                                .grantLicense()
                                .build();

        Group group =
            GroupBuilder.createGroup(context)
                        .withName("group A")
                        .addMember(admin)
                        .build();

        SupervisionOrder supervisionOrderOne = SupervisionOrderBuilder
            .createSupervisionOrder(context, witem.getItem(), group)
            .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.restoreAuthSystemState();

        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken)
            .perform(get("/api/submission/workspaceitems/" + witem.getID())).andExpect(status().isOk())
            .andExpect(jsonPath("$",
                Matchers.is(WorkspaceItemMatcher.matchItemWithTitleAndDateIssuedAndSubject(witem,
                    "Workspace Item 1", "2022-12-12", "ExtraEntry"))))
            .andExpect(jsonPath("$._links.supervisionOrders.href", containsString(
                "/api/submission/workspaceitems/" + witem.getID() + "/supervisionOrders")
            ));
    }

    @Test
    public void supervisionOrdersEndpointTest() throws Exception {

        context.turnOffAuthorisationSystem();

        parentCommunity =
            CommunityBuilder.createCommunity(context)
                            .withName("Parent Community")
                            .build();

        Collection col1 =
            CollectionBuilder.createCollection(context, parentCommunity)
                             .withName("Collection 1")
                             .build();

        WorkspaceItem witemOne =
            WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                .withTitle("Test item -- supervision orders")
                                .withIssueDate("2022-12-12")
                                .withAuthor("Eskander, Mohamed")
                                .grantLicense()
                                .build();

        WorkspaceItem witemTwo =
            WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                .withTitle("Test item -- no supervision orders")
                                .withIssueDate("2022-12-12")
                                .withAuthor("Eskander")
                                .grantLicense()
                                .build();

        Group groupA =
            GroupBuilder.createGroup(context)
                        .withName("group A")
                        .addMember(admin)
                        .build();

        Group groupB =
            GroupBuilder.createGroup(context)
                        .withName("group B")
                        .addMember(eperson)
                        .build();

        SupervisionOrder supervisionOrderOne = SupervisionOrderBuilder
            .createSupervisionOrder(context, witemOne.getItem(), groupA)
            .build();

        SupervisionOrder supervisionOrderTwo = SupervisionOrderBuilder
            .createSupervisionOrder(context, witemOne.getItem(), groupB)
            .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.restoreAuthSystemState();

        String adminToken = getAuthToken(admin.getEmail(), password);
        String authToken = getAuthToken(eperson.getEmail(), password);

        // Item's supervision orders endpoint of itemOne by not admin
        getClient(authToken)
            .perform(get("/api/submission/workspaceitems/" + witemOne.getID() + "/supervisionOrders"))
            .andExpect(status().isForbidden());

        // Item's supervision orders endpoint of itemOne by admin
        getClient(adminToken)
            .perform(get("/api/submission/workspaceitems/" + witemOne.getID() + "/supervisionOrders"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page.totalElements", is(2)))
            .andExpect(jsonPath("$._embedded.supervisionOrders", containsInAnyOrder(
                matchSuperVisionOrder(supervisionOrderOne),
                matchSuperVisionOrder(supervisionOrderTwo)
            )))
            .andExpect(jsonPath("$._links.self.href", containsString(
                "/api/submission/workspaceitems/" + witemOne.getID() + "/supervisionOrders")
            ));

        // Item's supervision orders endpoint of itemTwo by admin
        getClient(adminToken)
            .perform(get("/api/submission/workspaceitems/" + witemTwo.getID() + "/supervisionOrders"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page.totalElements", is(0)))
            .andExpect(jsonPath("$._embedded.supervisionOrders", empty()))
            .andExpect(jsonPath("$._links.self.href", containsString(
                "/api/submission/workspaceitems/" + witemTwo.getID() + "/supervisionOrders")
            ));
    }

    @Test
    public void patchBySupervisorTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson userA =
            EPersonBuilder.createEPerson(context)
                          .withCanLogin(true)
                          .withEmail("userA@test.com")
                          .withPassword(password)
                          .build();

        EPerson userB =
            EPersonBuilder.createEPerson(context)
                          .withCanLogin(true)
                          .withEmail("userB@test.com")
                          .withPassword(password)
                          .build();

        EPerson userC =
            EPersonBuilder.createEPerson(context)
                          .withCanLogin(true)
                          .withEmail("userC@test.com")
                          .withPassword(password)
                          .build();

        parentCommunity =
            CommunityBuilder.createCommunity(context)
                            .withName("Parent Community")
                            .build();

        Collection publications =
            CollectionBuilder.createCollection(context, parentCommunity)
                             .withName("Publications")
                             .withEntityType("Publication")
                             .build();

        Group groupA =
            GroupBuilder.createGroup(context)
                        .withName("group A")
                        .addMember(userA)
                        .build();

        Group groupB =
            GroupBuilder.createGroup(context)
                        .withName("group B")
                        .addMember(userB)
                        .build();

        WorkspaceItem witem =
            WorkspaceItemBuilder.createWorkspaceItem(context, publications)
                                .withTitle("Workspace Item 1")
                                .withIssueDate("2017-10-17")
                                .withSubject("ExtraEntry")
                                .grantLicense()
                                .build();

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        context.restoreAuthSystemState();

        getClient(getAuthToken(admin.getEmail(), password))
            .perform(post("/api/core/supervisionorders/")
                .param("uuid", witem.getItem().getID().toString())
                .param("group", groupA.getID().toString())
                .param("type", "EDITOR")
                .contentType(contentType))
            .andExpect(status().isCreated());

        getClient(getAuthToken(admin.getEmail(), password))
            .perform(post("/api/core/supervisionorders/")
                .param("uuid", witem.getItem().getID().toString())
                .param("group", groupB.getID().toString())
                .param("type", "OBSERVER")
                .contentType(contentType))
            .andExpect(status().isCreated());

        String authTokenA = getAuthToken(userA.getEmail(), password);
        String authTokenB = getAuthToken(userB.getEmail(), password);
        String authTokenC = getAuthToken(userC.getEmail(), password);

        getClient(authTokenC).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isForbidden());

        // a simple patch to update an existent metadata
        List<Operation> updateTitle = new ArrayList<>();
        Map<String, String> value = new HashMap<>();
        value.put("value", "New Title");
        updateTitle.add(new ReplaceOperation("/sections/traditionalpageone/dc.title/0", value));
        String patchBody = getPatchContent(updateTitle);

        getClient(authTokenB).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                .content(patchBody)
                                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isForbidden());

        getClient(authTokenA).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                .content(patchBody)
                                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.errors").doesNotExist())
                            .andExpect(jsonPath("$",
                                // check the new title and untouched values
                                Matchers.is(WorkspaceItemMatcher
                                    .matchItemWithTitleAndDateIssuedAndSubject(
                                        witem,
                                        "New Title", "2017-10-17",
                                        "ExtraEntry"))));

        getClient(authTokenA).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.errors").doesNotExist())
                             .andExpect(jsonPath("$",
                                 Matchers.is(
                                     WorkspaceItemMatcher
                                         .matchItemWithTitleAndDateIssuedAndSubject(
                                             witem,
                                             "New Title", "2017-10-17",
                                             "ExtraEntry")
                                 )));

        getClient(authTokenB).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.errors").doesNotExist())
                             .andExpect(jsonPath("$",
                                 Matchers.is(
                                     WorkspaceItemMatcher
                                         .matchItemWithTitleAndDateIssuedAndSubject(
                                             witem,
                                             "New Title", "2017-10-17",
                                             "ExtraEntry")
                                 )));
    }

    @Test
    public void testSubmissionWithHiddenSections() throws Exception {

        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection collection = CollectionBuilder.createCollection(context, parentCommunity, "123456789/test-hidden")
                                                 .withName("Collection 1")
                                                 .build();

        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
                                                          .withTitle("Workspace Item")
                                                          .withIssueDate("2023-01-01")
                                                          .withType("book")
                                                          .build();

        context.restoreAuthSystemState();
        String adminToken = getAuthToken(admin.getEmail(), password);

        getClient(adminToken)
            .perform(get("/api/submission/workspaceitems/" + workspaceItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.test-outside-workflow-hidden").doesNotExist())
            .andExpect(jsonPath("$.sections.test-outside-submission-hidden").exists())
            .andExpect(jsonPath("$.sections.test-never-hidden").exists())
            .andExpect(jsonPath("$.sections.test-always-hidden").doesNotExist());

        // Deposit the item
        getClient(adminToken).perform(post("/api/workflow/workflowitems")
                .content("/api/submission/workspaceitems/" + workspaceItem.getID())
                .contentType(textUriContentType))
                .andExpect(status().isCreated());
    }


    @Test
    public void testSubmissionWithCOARNotifyServicesSection() throws Exception {

        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
                                                 .withName("Collection 1")
                                                 .build();

        // create three notify services
        NotifyServiceEntity notifyServiceOne =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name one")
                                .withLdnUrl("https://service.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceTwo =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name two")
                                .withLdnUrl("https://service2.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceThree =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name three")
                                .withLdnUrl("https://service3.ldn.org/inbox")
                                .build();

        // append the three services to the workspace item with different patterns
        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
                  .withTitle("Workspace Item")
                  .withIssueDate("2024-10-10")
                  .withCOARNotifyService(notifyServiceOne, "request-review")
                  .withCOARNotifyService(notifyServiceTwo, "request-endorsement")
                  .withCOARNotifyService(notifyServiceThree, "request-endorsement")
                  .build();

        context.restoreAuthSystemState();
        String adminToken = getAuthToken(admin.getEmail(), password);

        // check coarnotify section data
        getClient(adminToken)
            .perform(get("/api/submission/workspaceitems/" + workspaceItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.coarnotify.request-endorsement", contains(
                notifyServiceTwo.getID(), notifyServiceThree.getID())))
            .andExpect(jsonPath("$.sections.coarnotify.request-review", contains(
                notifyServiceOne.getID())));
    }

    @Test
    public void patchCOARNotifyServiceAddTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();


        NotifyServiceEntity notifyServiceOne =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name one")
                                .withLdnUrl("https://service.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceTwo =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name two")
                                .withLdnUrl("https://service2.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceThree =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name three")
                                .withLdnUrl("https://service3.ldn.org/inbox")
                                .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Test WorkspaceItem")
                                                  .withIssueDate("2017-10-17")
                                                  .withCOARNotifyService(notifyServiceOne, "request-review")
                                                  .build();

        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, notifyServiceOne)
                                          .withPattern("request-review")
                                          .withConstraint("itemFilterA")
                                          .isAutomatic(false)
                                          .build();

        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, notifyServiceTwo)
                                          .withPattern("request-review")
                                          .withConstraint("itemFilterA")
                                          .isAutomatic(false)
                                          .build();

        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, notifyServiceThree)
                                          .withPattern("request-review")
                                          .withConstraint("itemFilterA")
                                          .isAutomatic(false)
                                          .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        // try to add new service of review pattern to witem
        List<Operation> addOpts = new ArrayList<Operation>();
        addOpts.add(new AddOperation("/sections/coarnotify/request-review/-",
            List.of(notifyServiceTwo.getID(), notifyServiceThree.getID())));

        String patchBody = getPatchContent(addOpts);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                .content(patchBody)
                                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", hasSize(3)))
                            .andExpect(jsonPath("$.sections.coarnotify.request-review",contains(
                                notifyServiceOne.getID(),
                                notifyServiceTwo.getID(),
                                notifyServiceThree.getID()
                            )));

    }

    @Test
    public void patchCOARNotifyServiceAddWithInCompatibleServicesTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();


        NotifyServiceEntity notifyServiceOne =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name one")
                                .withLdnUrl("https://service.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceTwo =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name two")
                                .withLdnUrl("https://service2.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceThree =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name three")
                                .withLdnUrl("https://service3.ldn.org/inbox")
                                .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Test WorkspaceItem")
                                                  .withIssueDate("2017-10-17")
                                                  .withCOARNotifyService(notifyServiceOne, "request-review")
                                                  .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        // check the coar notify services of witem
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", hasSize(1)))
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", contains(
                                notifyServiceOne.getID()
                            )));

        // try to add new service of review pattern to witem
        List<Operation> addOpts = new ArrayList<Operation>();
        addOpts.add(new AddOperation("/sections/coarnotify/request-review/-",
            List.of(notifyServiceTwo.getID(), notifyServiceThree.getID())));

        String patchBody = getPatchContent(addOpts);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                .content(patchBody)
                                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isUnprocessableEntity());

    }

    @Test
    public void patchCOARNotifyServiceAddWithInvalidPatternTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();


        NotifyServiceEntity notifyServiceOne =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name one")
                                .withLdnUrl("https://service.ldn.org/inbox")
                                .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Test WorkspaceItem")
                                                  .withIssueDate("2017-10-17")
                                                  .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        // try to add new service of unknown pattern to witem
        List<Operation> addOpts = new ArrayList<Operation>();
        addOpts.add(new AddOperation("/sections/coarnotify/unknown/-", List.of(notifyServiceOne.getID())));

        String patchBody = getPatchContent(addOpts);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                .content(patchBody)
                                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isUnprocessableEntity());

    }

    @Test
    public void patchCOARNotifyServiceAddWithInvalidServiceIdTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();


        NotifyServiceEntity notifyServiceOne =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name one")
                                .withLdnUrl("https://service.ldn.org/inbox")
                                .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Test WorkspaceItem")
                                                  .withIssueDate("2017-10-17")
                                                  .withCOARNotifyService(notifyServiceOne, "request-review")
                                                  .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        // check the coar notify services of witem
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", contains(
                                notifyServiceOne.getID()
                            )));

        // try to add new service of review pattern to witem but service not exist
        List<Operation> addOpts = new ArrayList<Operation>();
        addOpts.add(new AddOperation("/sections/coarnotify/request-review/-", List.of("123456789")));

        String patchBody = getPatchContent(addOpts);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                .content(patchBody)
                                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isUnprocessableEntity());

    }

    @Test
    public void patchCOARNotifyServiceReplaceTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();


        NotifyServiceEntity notifyServiceOne =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name one")
                                .withLdnUrl("https://service.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceTwo =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name two")
                                .withLdnUrl("https://service2.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceThree =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name three")
                                .withLdnUrl("https://service3.ldn.org/inbox")
                                .build();

        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, notifyServiceOne)
                                          .withPattern("request-review")
                                          .withConstraint("itemFilterA")
                                          .isAutomatic(false)
                                          .build();

        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, notifyServiceTwo)
                                          .withPattern("request-review")
                                          .withConstraint("demo_filter")
                                          .isAutomatic(false)
                                          .build();

        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, notifyServiceThree)
                                          .withPattern("request-review")
                                          .withConstraint("demo_filter")
                                          .isAutomatic(false)
                                          .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Test WorkspaceItem")
                                                  .withIssueDate("2017-10-17")
                                                  .withCOARNotifyService(notifyServiceOne, "request-review")
                                                  .withCOARNotifyService(notifyServiceTwo, "request-review")
                                                  .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        // check the coar notify services of witem
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", hasSize(2)))
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", contains(
                                notifyServiceOne.getID(),
                                notifyServiceTwo.getID())));

        // try to replace the notifyServiceOne of witem with notifyServiceThree of review pattern
        List<Operation> replaceOpts = new ArrayList<Operation>();
        replaceOpts.add(new ReplaceOperation("/sections/coarnotify/request-review/0", notifyServiceThree.getID()));

        String patchBody = getPatchContent(replaceOpts);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                .content(patchBody)
                                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", hasSize(2)))
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", contains(
                                notifyServiceThree.getID(), notifyServiceTwo.getID()
                            )));

    }

    @Test
    public void patchCOARNotifyServiceReplaceWithInCompatibleServicesTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();


        NotifyServiceEntity notifyServiceOne =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name one")
                                .withLdnUrl("https://service.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceTwo =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name two")
                                .withLdnUrl("https://service2.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceThree =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name three")
                                .withLdnUrl("https://service3.ldn.org/inbox")
                                .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Test WorkspaceItem")
                                                  .withIssueDate("2017-10-17")
                                                  .withCOARNotifyService(notifyServiceOne, "request-review")
                                                  .withCOARNotifyService(notifyServiceTwo, "request-review")
                                                  .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        // check the coar notify services of witem
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", hasSize(2)))
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", contains(
                                notifyServiceOne.getID(),
                                notifyServiceTwo.getID())));

        // try to replace the notifyServiceOne of witem with notifyServiceThree of review pattern
        List<Operation> replaceOpts = new ArrayList<Operation>();
        replaceOpts.add(new ReplaceOperation("/sections/coarnotify/request-review/0", notifyServiceThree.getID()));

        String patchBody = getPatchContent(replaceOpts);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                .content(patchBody)
                                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isUnprocessableEntity());

    }

    @Test
    public void patchCOARNotifyServiceRemoveTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();


        NotifyServiceEntity notifyServiceOne =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name one")
                                .withLdnUrl("https://service.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceTwo =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name two")
                                .withLdnUrl("https://service2.ldn.org/inbox")
                                .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Test WorkspaceItem")
                                                  .withIssueDate("2017-10-17")
                                                  .withCOARNotifyService(notifyServiceOne, "request-review")
                                                  .withCOARNotifyService(notifyServiceTwo, "request-review")
                                                  .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        // check the coar notify services of witem
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", hasSize(2)))
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", contains(
                                notifyServiceOne.getID(), notifyServiceTwo.getID()
                            )));

        // try to remove the notifyServiceOne of witem
        List<Operation> removeOpts = new ArrayList<Operation>();
        removeOpts.add(new RemoveOperation("/sections/coarnotify/request-review/0"));

        String patchBody = getPatchContent(removeOpts);

        getClient(authToken).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                .content(patchBody)
                                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", hasSize(1)))
                            .andExpect(jsonPath("$.sections.coarnotify.request-review",contains(
                                notifyServiceTwo.getID())));

    }

    @Test
    public void submissionCOARNotifyServicesSectionWithValidationErrorsTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();


        NotifyServiceEntity notifyServiceOne =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name one")
                                .withLdnUrl("https://service.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceTwo =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name two")
                                .withLdnUrl("https://service2.ldn.org/inbox")
                                .build();

        NotifyServiceEntity notifyServiceThree =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name three")
                                .withLdnUrl("https://service3.ldn.org/inbox")
                                .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Test WorkspaceItem")
                                                  .withIssueDate("2017-10-17")
                                                  .withType("Journal Article")
                                                  .withCOARNotifyService(notifyServiceOne, "request-endorsement")
                                                  .withCOARNotifyService(notifyServiceTwo, "request-review")
                                                  .withCOARNotifyService(notifyServiceThree, "request-review")
                                                  .build();

        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, notifyServiceOne)
                                          .withPattern("request-endorsement")
                                          .withConstraint("fakeFilterA")
                                          .isAutomatic(false)
                                          .build();

        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, notifyServiceTwo)
                                          .withPattern("request-review")
                                          .withConstraint("type_filter")
                                          .isAutomatic(false)
                                          .build();

        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, notifyServiceThree)
                                          .withPattern("request-review")
                                          .withConstraint("fakeFilterA")
                                          .isAutomatic(false)
                                          .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        // check the coar notify services of witem also check the errors
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", hasSize(2)))
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", contains(
                                notifyServiceTwo.getID(),
                                notifyServiceThree.getID())))
                            .andExpect(jsonPath("$.sections.coarnotify.request-endorsement", hasSize(1)))
                            .andExpect(jsonPath("$.sections.coarnotify.request-endorsement", contains(
                                notifyServiceOne.getID())))
                            .andExpect(jsonPath("$.errors[?(@.message=='error.validation.coarnotify.invalidfilter')]",
                                Matchers.contains(
                                    hasJsonPath("$.paths", Matchers.containsInAnyOrder(
                                        "/sections/coarnotify/request-review/1",
                                        "/sections/coarnotify/request-endorsement/0")))));

    }

    @Test
    public void submissionCOARNotifyServicesSectionWithoutValidationErrorsTest() throws Exception {
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();


        NotifyServiceEntity notifyServiceOne =
            NotifyServiceBuilder.createNotifyServiceBuilder(context, "service name one")
                                .withLdnUrl("https://service.ldn.org/inbox")
                                .build();

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("Test WorkspaceItem")
                                                  .withIssueDate("2017-10-17")
                                                  .withType("Journal Article")
                                                  .withCOARNotifyService(notifyServiceOne, "request-review")
                                                  .withCOARNotifyService(notifyServiceOne, "request-endorsement")
                                                  .build();

        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, notifyServiceOne)
                                          .withPattern("request-endorsement")
                                          .withConstraint("type_filter")
                                          .isAutomatic(false)
                                          .build();

        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, notifyServiceOne)
                                          .withPattern("request-review")
                                          .withConstraint("type_filter")
                                          .isAutomatic(false)
                                          .build();

        context.restoreAuthSystemState();

        String authToken = getAuthToken(eperson.getEmail(), password);

        // check the coar notify services of witem also check the errors
        getClient(authToken).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.sections.coarnotify.request-review", hasSize(1)))
                            .andExpect(jsonPath("$.sections.coarnotify.request-review",
                                contains(notifyServiceOne.getID())))
                            .andExpect(jsonPath(
                                "$.errors[?(@.message=='error.validation.coarnotify.invalidfilter')]")
                                    .doesNotExist());
    }

    @Test
    public void patchAddPrimaryTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("TITLE test")
                                                  .withIssueDate("2023-10-18")
                                                  .withFulltext("simple-article.pdf",
                                                                "/local/path/simple-article.pdf", pdf)
                                                  .withSubject("testEntry")
                                                  .build();

        context.restoreAuthSystemState();

        AtomicReference<String> idRef = new AtomicReference<String>();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()))
                             .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                                    "$.sections.upload.files[0].uuid")));

        List<Operation> addPrimaryOps = new ArrayList<Operation>();
        addPrimaryOps.add(new AddOperation("/sections/upload/primary", idRef.get()));

        String patchBody = getPatchContent(addPrimaryOps);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", is(idRef.get())));
    }

    @Test
    public void patchAddPrimaryBitstreamWithOwnerTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        context.setCurrentUser(eperson);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("TITLE test")
                                                  .withIssueDate("2023-10-18")
                                                  .withFulltext("simple-article.pdf",
                                                                "/local/path/simple-article.pdf", pdf)
                                                  .withSubject("testEntry")
                                                  .build();

        context.restoreAuthSystemState();

        AtomicReference<String> idRef = new AtomicReference<String>();

        String tokenSubmitter = getAuthToken(eperson.getEmail(), password);
        getClient(tokenSubmitter).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                                 .andExpect(status().isOk())
                                 .andExpect(jsonPath("$.sections.upload.primary", nullValue()))
                                 .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                                        "$.sections.upload.files[0].uuid")));

        List<Operation> addPrimaryOps = new ArrayList<Operation>();
        addPrimaryOps.add(new AddOperation("/sections/upload/primary", idRef.get()));

        String patchBody = getPatchContent(addPrimaryOps);
        getClient(tokenSubmitter).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                 .content(patchBody)
                                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                                 .andExpect(status().isOk());

        getClient(tokenSubmitter).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                                 .andExpect(status().isOk())
                                 .andExpect(jsonPath("$.sections.upload.primary", is(idRef.get())));
    }

    @Test
    public void patchAddPrimaryBitstreamWithNotOwnerTest() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson submitter = EPersonBuilder.createEPerson(context)
                                          .withEmail("test-email@mail.com")
                                          .withPassword(password)
                                          .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        context.setCurrentUser(submitter);
        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("TITLE test")
                                                  .withIssueDate("2023-10-18")
                                                  .withFulltext("simple-article.pdf",
                                                                "/local/path/simple-article.pdf", pdf)
                                                  .withSubject("testEntry")
                                                  .build();

        context.restoreAuthSystemState();

        AtomicReference<String> idRef = new AtomicReference<String>();

        String tokenSubmitter = getAuthToken(submitter.getEmail(), password);
        getClient(tokenSubmitter).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                                 .andExpect(status().isOk())
                                 .andExpect(jsonPath("$.sections.upload.primary", nullValue()))
                                 .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                                        "$.sections.upload.files[0].uuid")));

        List<Operation> addPrimaryOps = new ArrayList<Operation>();
        addPrimaryOps.add(new AddOperation("/sections/upload/primary", idRef.get()));

        String tokenNotSubmitter = getAuthToken(eperson.getEmail(), password);

        // non submitter cannot add primary bitstream
        getClient(tokenNotSubmitter).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                                    .content(getPatchContent(addPrimaryOps))
                                    .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                                    .andExpect(status().isForbidden());

        // even anonymous users cannot add primary bitstream
        getClient().perform(patch("/api/submission/workspaceitems/" + witem.getID())
                   .content(getPatchContent(addPrimaryOps))
                   .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                   .andExpect(status().isUnauthorized());

        getClient(tokenSubmitter).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                                 .andExpect(status().isOk())
                                 .andExpect(jsonPath("$.sections.upload.primary", nullValue()));
    }

    @Test
    public void patchAddPrimaryBitstreamUpdateAlredySettedOneTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        InputStream pdf2 = getClass().getResourceAsStream("bibtex-test.bib");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("TITLE test")
                                                  .withIssueDate("2023-10-18")
                                                  .withFulltext("simple-article.pdf",
                                                                "/local/path/simple-article.pdf", pdf)
                                                  .withFulltext("bibtex-test.bib",
                                                                "/local/path/bibtex-test.bib", pdf2)
                                                  .withSubject("testEntry")
                                                  .build();

        context.restoreAuthSystemState();

        AtomicReference<String> idFirstPdf = new AtomicReference<String>();
        AtomicReference<String> idSecondPdf = new AtomicReference<String>();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()))
                             .andDo(result -> idFirstPdf.set(read(result.getResponse().getContentAsString(),
                                    "$.sections.upload.files[0].uuid")))
                             .andDo(result -> idSecondPdf.set(read(result.getResponse().getContentAsString(),
                                     "$.sections.upload.files[1].uuid")));

        List<Operation> addPrimaryOps = new ArrayList<Operation>();
        addPrimaryOps.add(new AddOperation("/sections/upload/primary", idFirstPdf.get()));

        String patchBody = getPatchContent(addPrimaryOps);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", is(idFirstPdf.get())));

        List<Operation> addPrimaryOps2 = new ArrayList<Operation>();
        addPrimaryOps2.add(new AddOperation("/sections/upload/primary", idSecondPdf.get()));

        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(getPatchContent(addPrimaryOps2))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", is(idSecondPdf.get())));
    }

    @Test
    public void patchAddPrimaryUUIDofNotExistingBitstreamTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("TITLE test")
                                                  .withIssueDate("2023-10-18")
                                                  .withFulltext("simple-article.pdf",
                                                                "/local/path/simple-article.pdf", pdf)
                                                  .withSubject("testEntry")
                                                  .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()));

        List<Operation> addOperations = new ArrayList<Operation>();
        addOperations.add(new AddOperation("/sections/upload/primary", UUID.randomUUID()));

        String patchBody = getPatchContent(addOperations);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isUnprocessableEntity());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()));
    }

    @Test
    public void patchAddPrimaryWrongUUIDTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("TITLE test")
                                                  .withIssueDate("2023-10-18")
                                                  .withFulltext("simple-article.pdf",
                                                                "/local/path/simple-article.pdf", pdf)
                                                  .withSubject("testEntry")
                                                  .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()));

        List<Operation> addOperations = new ArrayList<Operation>();
        addOperations.add(new AddOperation("/sections/upload/primary", "wrong-uuid"));

        String patchBody = getPatchContent(addOperations);
        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(patchBody)
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isUnprocessableEntity());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()));
    }

    @Test
    public void patchRemovePrimaryTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("TITLE test")
                                                  .withIssueDate("2023-10-18")
                                                  .withFulltext("simple-article.pdf",
                                                                "/local/path/simple-article.pdf", pdf)
                                                  .withSubject("testEntry")
                                                  .build();

        context.restoreAuthSystemState();

        AtomicReference<String> idRef = new AtomicReference<String>();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()))
                             .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(),
                                    "$.sections.upload.files[0].uuid")));

        List<Operation> addOperations = new ArrayList<Operation>();
        addOperations.add(new AddOperation("/sections/upload/primary", idRef.get()));

        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(getPatchContent(addOperations))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", is(idRef.get())));

        List<Operation> removeOps = new ArrayList<Operation>();
        removeOps.add(new RemoveOperation("/sections/upload/primary"));

        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(getPatchContent(removeOps))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()));
    }

    @Test
    public void patchReplacePrimaryTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        InputStream pdf2 = getClass().getResourceAsStream("bibtex-test.bib");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("TITLE test")
                                                  .withIssueDate("2023-10-18")
                                                  .withFulltext("simple-article.pdf",
                                                                "/local/path/simple-article.pdf", pdf)
                                                  .withFulltext("bibtex-test.bib",
                                                                "/local/path/bibtex-test.bib", pdf2)
                                                  .withSubject("testEntry")
                                                  .build();

        context.restoreAuthSystemState();

        AtomicReference<String> idFirstPdf = new AtomicReference<String>();
        AtomicReference<String> idSecondPdf = new AtomicReference<String>();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()))
                             .andDo(result -> idFirstPdf.set(read(result.getResponse().getContentAsString(),
                                    "$.sections.upload.files[0].uuid")))
                             .andDo(result -> idSecondPdf.set(read(result.getResponse().getContentAsString(),
                                     "$.sections.upload.files[1].uuid")));

        List<Operation> addOperations = new ArrayList<Operation>();
        addOperations.add(new AddOperation("/sections/upload/primary", idFirstPdf.get()));

        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(getPatchContent(addOperations))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", is(idFirstPdf.get())));

        List<Operation> replaceOperations = new ArrayList<Operation>();
        replaceOperations.add(new ReplaceOperation("/sections/upload/primary", idSecondPdf.get()));

        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(getPatchContent(replaceOperations))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", is(idSecondPdf.get())));
    }

    @Test
    public void patchReplacePrimaryWhenPrimariIsUnsetTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        InputStream pdf2 = getClass().getResourceAsStream("bibtex-test.bib");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("TITLE test")
                                                  .withIssueDate("2023-10-18")
                                                  .withFulltext("simple-article.pdf",
                                                                "/local/path/simple-article.pdf", pdf)
                                                  .withSubject("testEntry")
                                                  .build();

        context.restoreAuthSystemState();

        AtomicReference<String> idPdf = new AtomicReference<String>();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()))
                             .andDo(result -> idPdf.set(read(result.getResponse().getContentAsString(),
                                    "$.sections.upload.files[0].uuid")));

        List<Operation> replaceOperations = new ArrayList<Operation>();
        replaceOperations.add(new ReplaceOperation("/sections/upload/primary", idPdf.get()));

        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(getPatchContent(replaceOperations))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isUnprocessableEntity());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()));
    }

    @Test
    public void patchReplaceProvidingWrongPrimaryTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");

        WorkspaceItem witem = WorkspaceItemBuilder.createWorkspaceItem(context, col1)
                                                  .withTitle("TITLE test")
                                                  .withIssueDate("2023-10-18")
                                                  .withFulltext("simple-article.pdf",
                                                                "/local/path/simple-article.pdf", pdf)
                                                  .build();

        context.restoreAuthSystemState();

        AtomicReference<String> idFirstPdf = new AtomicReference<String>();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", nullValue()))
                             .andDo(result -> idFirstPdf.set(read(result.getResponse().getContentAsString(),
                                    "$.sections.upload.files[0].uuid")));

        List<Operation> addOperations = new ArrayList<Operation>();
        addOperations.add(new AddOperation("/sections/upload/primary", idFirstPdf.get()));

        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(getPatchContent(addOperations))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isOk());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", is(idFirstPdf.get())));

        List<Operation> replaceOperations = new ArrayList<Operation>();
        replaceOperations.add(new ReplaceOperation("/sections/upload/primary", UUID.randomUUID()));

        getClient(tokenAdmin).perform(patch("/api/submission/workspaceitems/" + witem.getID())
                             .content(getPatchContent(replaceOperations))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                             .andExpect(status().isUnprocessableEntity());

        getClient(tokenAdmin).perform(get("/api/submission/workspaceitems/" + witem.getID()))
                             .andExpect(status().isOk())
                             .andExpect(jsonPath("$.sections.upload.primary", is(idFirstPdf.get())));
    }

    @Test
    public void createWorkspaceWithoutCclicense_CclicenseRequired() throws Exception {
        context.turnOffAuthorisationSystem();

        //1. A community-collection structure with one parent community with sub-community and one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("Parent Community")
                .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                .withName("Sub Community")
                .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1)
                .withName("Collection 1")
                .withSubmitterGroup(eperson)
                .build();

        String authToken = getAuthToken(eperson.getEmail(), password);

        //disable file upload mandatory
        configurationService.setProperty("webui.submit.upload.required", false);
        configurationService.setProperty("cc.license.required", true);

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef = new AtomicReference<>();
        try {
            // create an empty workspaceitem explicitly in the col1, check validation on creation
            getClient(authToken).perform(post("/api/submission/workspaceitems")
                            .param("owningCollection", col1.getID().toString())
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                    .andExpect(status().isCreated())
                    // cclicense is required
                                .andExpect(jsonPath(CCLICENSE_ERROR_MESSAGE_PATH,
                                                    contains(hasJsonPath("$.paths", contains(
                                                        hasJsonPath("$", is("/sections/cclicense")))))))
                    .andExpect(jsonPath("$.errors[?(@.message=='error.validation.cclicense.required')]",
                            contains(
                                    hasJsonPath("$.paths", contains(
                                            hasJsonPath("$", Matchers.is("/sections/cclicense"))
                                    )))))
                    .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(), "$.id")));
        } finally {
            WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
        }
    }

    @Test
    public void enforceRequiredRelationTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        EntityType publication = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        EntityType person = EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();


        RelationshipType isAuthorOfPublication = RelationshipTypeBuilder
            .createRelationshipTypeBuilder(context, publication, person, "isAuthorOfPublication",
                "isPublicationOfAuthor", 1, null, 0,
                null).withCopyToLeft(false).withCopyToRight(true).build();

        isAuthorOfPublication.setTilted(RelationshipType.Tilted.NONE);

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection 1")
            .withEntityType("Person").build();
        Collection col2 = CollectionBuilder.createCollection(context, parentCommunity, "123456789/enforced-relation")
            .withName("Collection 2")
            .withEntityType("Publication").build();

        Item author = ItemBuilder.createItem(context, col1)
            .withTitle("Author1")
            .withIssueDate("2017-10-17")
            .withAuthor("Smith, Donald")
            .withPersonIdentifierLastName("Smith")
            .withPersonIdentifierFirstName("Donald")
            .build();

        // two workspace items. Only one of them has the required relationship.
        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
            .withEntityType("Publication")
            .build();
        WorkspaceItem workspaceItem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
            .withEntityType("Publication")
            .build();

        RelationshipService relationshipService = ContentServiceFactory.getInstance().getRelationshipService();

        Relationship relationship1 = relationshipService.create(
            context,
            workspaceItem.getItem(),
            author,
            isAuthorOfPublication,
            0, 0,
            "isAuthorOfPublication",
            "isPublicationOfAuthor"
        );

        context.restoreAuthSystemState();

        String adminToken = getAuthToken(admin.getEmail(), password);
        // try to deposit the items. One should fail
        getClient(adminToken).perform(post("/api/workflow/workflowitems")
                .content("/api/submission/workspaceitems/" + workspaceItem.getID())
                .contentType(textUriContentType))
            .andExpect(status().isCreated());
        getClient(adminToken).perform(post("/api/workflow/workflowitems")
                .content("/api/submission/workspaceitems/" + workspaceItem2.getID())
                .contentType(textUriContentType))
            .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void enforceRequiredRelationTiltedRightTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        EntityType publication = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        EntityType person = EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();


        RelationshipType isAuthorOfPublication = RelationshipTypeBuilder
            .createRelationshipTypeBuilder(context, publication, person, "isAuthorOfPublication",
                "isPublicationOfAuthor", 1, null, 0,
                null).withCopyToLeft(false).withCopyToRight(true).build();

        isAuthorOfPublication.setTilted(RelationshipType.Tilted.RIGHT);

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection 1")
            .withEntityType("Person").build();
        Collection col2 = CollectionBuilder.createCollection(context, parentCommunity, "123456789/enforced-relation")
            .withName("Collection 2")
            .withEntityType("Publication").build();

        Item author = ItemBuilder.createItem(context, col1)
            .withTitle("Author1")
            .withIssueDate("2017-10-17")
            .withAuthor("Smith, Donald")
            .withPersonIdentifierLastName("Smith")
            .withPersonIdentifierFirstName("Donald")
            .build();

        // two workspace items. Only one of them has the required relationship.
        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
            .withEntityType("Publication")
            .build();
        WorkspaceItem workspaceItem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
            .withEntityType("Publication")
            .build();

        RelationshipService relationshipService = ContentServiceFactory.getInstance().getRelationshipService();

        Relationship relationship1 = relationshipService.create(
            context,
            workspaceItem.getItem(),
            author,
            isAuthorOfPublication,
            0, 0,
            "isAuthorOfPublication",
            "isPublicationOfAuthor"
        );

        context.restoreAuthSystemState();

        String adminToken = getAuthToken(admin.getEmail(), password);
        // try to deposit the items. One should fail
        getClient(adminToken).perform(post("/api/workflow/workflowitems")
                .content("/api/submission/workspaceitems/" + workspaceItem.getID())
                .contentType(textUriContentType))
            .andExpect(status().isCreated());
        getClient(adminToken).perform(post("/api/workflow/workflowitems")
                .content("/api/submission/workspaceitems/" + workspaceItem2.getID())
                .contentType(textUriContentType))
            .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void enforceRequiredRelationTiltedLeftTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        EntityType publication = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        EntityType person = EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();


        RelationshipType isAuthorOfPublication = RelationshipTypeBuilder
            .createRelationshipTypeBuilder(context, publication, person, "isAuthorOfPublication",
                "isPublicationOfAuthor", 1, null, 0,
                null).withCopyToLeft(false).withCopyToRight(true).build();

        isAuthorOfPublication.setTilted(RelationshipType.Tilted.LEFT);

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection 1")
            .withEntityType("Person").build();
        Collection col2 = CollectionBuilder.createCollection(context, parentCommunity, "123456789/enforced-relation")
            .withName("Collection 2")
            .withEntityType("Publication").build();

        Item author = ItemBuilder.createItem(context, col1)
            .withTitle("Author1")
            .withIssueDate("2017-10-17")
            .withAuthor("Smith, Donald")
            .withPersonIdentifierLastName("Smith")
            .withPersonIdentifierFirstName("Donald")
            .build();

        // two workspace items. Only one of them has the required relationship.
        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
            .withEntityType("Publication")
            .build();
        WorkspaceItem workspaceItem2 = WorkspaceItemBuilder.createWorkspaceItem(context, col2)
            .withEntityType("Publication")
            .build();

        RelationshipService relationshipService = ContentServiceFactory.getInstance().getRelationshipService();

        Relationship relationship1 = relationshipService.create(
            context,
            workspaceItem.getItem(),
            author,
            isAuthorOfPublication,
            0, 0,
            "isAuthorOfPublication",
            "isPublicationOfAuthor"
        );

        context.restoreAuthSystemState();

        String adminToken = getAuthToken(admin.getEmail(), password);
        // try to deposit the items. One should fail
        getClient(adminToken).perform(post("/api/workflow/workflowitems")
                .content("/api/submission/workspaceitems/" + workspaceItem.getID())
                .contentType(textUriContentType))
            .andExpect(status().isCreated());
        getClient(adminToken).perform(post("/api/workflow/workflowitems")
                .content("/api/submission/workspaceitems/" + workspaceItem2.getID())
                .contentType(textUriContentType))
            .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void uploadAndReplaceTest() throws Exception {
        context.turnOffAuthorisationSystem();
        configurationService.setProperty("replace-bitstream.enabled", true);

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Test Collection")
            .build();
        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withTitle("Test WorkspaceItem")
            .withIssueDate("2017-10-17")
            .build();
        // Create file that will be replaced
        Bitstream originalBitstream;
        try (InputStream is = IOUtils.toInputStream("Test", CharEncoding.UTF_8)) {
            originalBitstream = BitstreamBuilder.createBitstream(context, workspaceItem.getItem(), is)
                .withName("Bitstream.txt")
                .withDescription("description")
                .withMimeType("text/plain")
                .build();
        }
        // Set access conditions on the old file; they should be copied to the new one
        LocalDate startDate = LocalDate.now();
        DateTimeFormatter dateFmt = DateTimeFormatter.ISO_LOCAL_DATE;
        String startDateStr = dateFmt.format(LocalDate.now());

        ResourcePolicyBuilder.createResourcePolicy(context, null, anonymousGroup)
                             .withDspaceObject(originalBitstream)
                             .withAction(Constants.READ)
                             .withPolicyType(TYPE_CUSTOM)
                             .withName("embargo")
                             .withStartDate(startDate);
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        final MockMultipartFile newFile =
            new MockMultipartFile("file", "/local/path/simple-article.pdf", "application/pdf", pdf);

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);


        // Upload new file, to replace old one
        getClient(token).perform(multipart("/api/submission/workspaceitems/" + workspaceItem.getID())
                .file(newFile)
                .param("replaceFile", originalBitstream.getID().toString())
                .param("replaceName", "true"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                is("simple-article.pdf")))
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dspace.bitstream.isReplacementOf'][0].value",
                    is(originalBitstream.getName())))
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dspace.bitstream.isReplacementOf'][0].authority",
                    is(originalBitstream.getID().toString())))
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.source'][0].value",
                is("/local/path/simple-article.pdf")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("embargo")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate", is(startDateStr)))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", nullValue()));
        // Check new file metadata and access conditions
        getClient(token).perform(get("/api/submission/workspaceitems/" + workspaceItem.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.title'][0].value",
                is("simple-article.pdf")))
            .andExpect(jsonPath("$.sections.upload.files[0].metadata['dc.source'][0].value",
                is("/local/path/simple-article.pdf")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].name", is("embargo")))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].startDate", is(startDateStr)))
            .andExpect(jsonPath("$.sections.upload.files[0].accessConditions[0].endDate", nullValue()));
        originalBitstream = bitstreamService.find(context, originalBitstream.getID());
        List<MetadataValue> originalMetadata = bitstreamService.getMetadata(originalBitstream, DSPACE,
                BITSTREAM, IS_REPLACED_BY, null);
        assertEquals(1, originalMetadata.size());
        assertNotNull(bitstreamService.find(context, originalBitstream.getID()));
        assertTrue(bitstreamService.find(context, originalBitstream.getID()).isDeleted());
    }

    @Test
    public void uploadAndReplaceBadParamTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Test Collection")
            .build();
        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withTitle("Test WorkspaceItem")
            .withIssueDate("2017-10-17")
            .build();
        // Create file that will be replaced
        Bitstream bitstream;
        try (InputStream is = IOUtils.toInputStream("Test", CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.createBitstream(context, workspaceItem.getItem(), is)
                .withName("Bitstream")
                .withDescription("description")
                .withMimeType("text/plain")
                .build();
        }
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        final MockMultipartFile newFile =
            new MockMultipartFile("file", "/local/path/simple-article.pdf", "application/pdf", pdf);

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);
        // Parameter cannot be empty
        getClient(token).perform(multipart("/api/submission/workspaceitems/" + workspaceItem.getID())
                .file(newFile)
                .param("replaceFile", ""))
            .andExpect(status().isBadRequest());
        // String names are not supported
        getClient(token).perform(multipart("/api/submission/workspaceitems/" + workspaceItem.getID())
                .file(newFile)
                .param("replaceFile", bitstream.getName()))
            .andExpect(status().isBadRequest());
        // Integer is not supported
        getClient(token).perform(multipart("/api/submission/workspaceitems/" + workspaceItem.getID())
                .file(newFile)
                .param("replaceFile", "0"))
            .andExpect(status().isBadRequest());
    }

    @Test
    public void uploadAndReplaceUnauthorizedTest() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Test Collection")
            .build();
        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withTitle("Test WorkspaceItem")
            .withIssueDate("2017-10-17")
            .build();
        // Create file that will be replaced
        try (InputStream is = IOUtils.toInputStream("Test", CharEncoding.UTF_8)) {
            BitstreamBuilder.createBitstream(context, workspaceItem.getItem(), is)
                .withName("Bitstream")
                .withDescription("description")
                .withMimeType("text/plain")
                .build();
        }
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        final MockMultipartFile newFile =
            new MockMultipartFile("file", "/local/path/simple-article.pdf", "application/pdf", pdf);

        context.restoreAuthSystemState();

        int oldFileIndex = 0;
        // Upload new file, to replace old one
        getClient().perform(multipart("/api/submission/workspaceitems/" + workspaceItem.getID())
                .file(newFile)
                .param("replaceFile", Integer.toString(oldFileIndex)))
            .andExpect(status().isUnauthorized());
    }

    @Test
    public void uploadAndReplaceForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();

        context.setCurrentUser(admin);
        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Test Collection")
            .build();
        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withTitle("Test WorkspaceItem")
            .withIssueDate("2017-10-17")
            .build();
        // Create file that will be replaced
        Bitstream originalFile;
        try (InputStream is = IOUtils.toInputStream("Test", CharEncoding.UTF_8)) {
            originalFile = BitstreamBuilder.createBitstream(context, workspaceItem.getItem(), is)
                .withName("Bitstream")
                .withDescription("description")
                .withMimeType("text/plain")
                .build();
        }
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        final MockMultipartFile newFile =
            new MockMultipartFile("file", "/local/path/simple-article.pdf", "application/pdf", pdf);

        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);
        // Upload new file, to replace old one
        getClient(token).perform(multipart("/api/submission/workspaceitems/" + workspaceItem.getID())
                .file(newFile)
                .param("replaceFile", originalFile.getID().toString()))
            .andExpect(status().isForbidden());
    }

    @Test
    public void uploadAndReplaceNoWriteRightsTest() throws Exception {
        context.turnOffAuthorisationSystem();
        configurationService.setProperty("replace-bitstream.enabled", true);

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Test Collection")
            .build();
        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
            .withTitle("Test WorkspaceItem")
            .withIssueDate("2017-10-17")
            .build();
        // Create file that will be replaced
        Bitstream originalFile;
        try (InputStream is = IOUtils.toInputStream("Test", CharEncoding.UTF_8)) {
            originalFile = BitstreamBuilder.createBitstream(context, workspaceItem.getItem(), is)
                .withName("Bitstream")
                .withDescription("description")
                .withMimeType("text/plain")
                .build();
            resourcePolicyService.removeAllPolicies(context, originalFile);
        }
        InputStream pdf = getClass().getResourceAsStream("simple-article.pdf");
        final MockMultipartFile newFile =
            new MockMultipartFile("file", "/local/path/simple-article.pdf", "application/pdf", pdf);

        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);
        // Upload new file, to replace old one
        getClient(token).perform(multipart("/api/submission/workspaceitems/" + workspaceItem.getID())
                .file(newFile)
                .param("replaceFile", originalFile.getID().toString()))
            .andExpect(status().isForbidden());
    }


    /**
     * Scenario 1: Any submitter of a shared-workspace collection can View, Edit, Delete, and Deposit
     * workspace items created by other submitters.
     */
    @Test
    public void testSubmitterCanViewEditDeleteDepositInSharedWorkspace() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson submitter1 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter1@test.com")
                                           .withPassword(password)
                                           .build();

        EPerson submitter2 = EPersonBuilder.createEPerson(context)
                                           .withEmail("submitter2@test.com")
                                           .withPassword(password)
                                           .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection pubCollection = CollectionBuilder.createCollection(context, parentCommunity)
                                                    .withName("Publication Collection")
                                                    .withEntityType("Publication")
                                                    .withSubmitterGroup(submitter1, submitter2)
                                                    .withSharedWorkspace()
                                                    .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef1 = new AtomicReference<>();
        AtomicReference<Integer> idRef2 = new AtomicReference<>();
        try {
            String submitter1Token = getAuthToken(submitter1.getEmail(), password);
            String submitter2Token = getAuthToken(submitter2.getEmail(), password);

            // Submitter1 creates workspace item for view/edit/deposit test
            getClient(submitter1Token)
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", pubCollection.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef1.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            // Submitter1 creates another workspace item for delete test
            getClient(submitter1Token)
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", pubCollection.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef2.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            // Submitter2 CAN view
            getClient(submitter2Token)
                .perform(get("/api/submission/workspaceitems/" + idRef1.get()))
                .andExpect(status().isOk());

            // Submitter2 CAN edit (add title and date for deposit validation)
            List<Operation> editOps = List.of(
                new AddOperation("/sections/traditionalpageone/dc.title",
                                  List.of(Map.of("value", "Title by submitter2"))),
                new AddOperation("/sections/traditionalpageone/dc.date.issued",
                                  List.of(Map.of("value", "2026")))
            );
            getClient(submitter2Token)
                .perform(patch("/api/submission/workspaceitems/" + idRef1.get())
                             .content(getPatchContent(editOps))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            // Grant license (needed for deposit validation)
            List<Operation> licenseOps = List.of(
                new AddOperation("/sections/license/granted", true));
            getClient(submitter1Token)
                .perform(patch("/api/submission/workspaceitems/" + idRef1.get())
                             .content(getPatchContent(licenseOps))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            // Upload a file (needed for deposit validation)
            InputStream pdf = InputStream.nullInputStream();
            MockMultipartFile pdfFile = new MockMultipartFile("file", "/local/path/simple-article.pdf",
                                                              "application/pdf", pdf);
            getClient(submitter1Token)
                .perform(multipart("/api/submission/workspaceitems/" + idRef1.get()).file(pdfFile))
                .andExpect(status().isCreated());

            // Submitter2 CAN deposit
            getClient(submitter2Token)
                .perform(post("/api/workflow/workflowitems")
                             .content("/api/submission/workspaceitems/" + idRef1.get())
                             .contentType(textUriContentType))
                .andExpect(status().is2xxSuccessful());

            // Submitter2 CAN delete (using second workspace item)
            getClient(submitter2Token)
                .perform(delete("/api/submission/workspaceitems/" + idRef2.get()))
                .andExpect(status().isNoContent());

        } finally {
            if (idRef1.get() != null) {
                WorkspaceItemBuilder.deleteWorkspaceItem(idRef1.get());
            }
            if (idRef2.get() != null) {
                WorkspaceItemBuilder.deleteWorkspaceItem(idRef2.get());
            }
        }
    }

    /**
     * Scenario 2: Authors/Co-authors who are also in the Submitter group of the same collection
     * can View, Edit, Delete, and Deposit.
     */
    @Test
    public void testAuthorSubmitterSameCollectionCanViewEditDeleteDeposit() throws Exception {
        // Configure authority control for dc.contributor.author
        configurationService.setProperty("choices.plugin.dc.contributor.author", "AuthorAuthority");
        configurationService.setProperty("choices.presentation.dc.contributor.author", "suggest");
        configurationService.setProperty("authority.controlled.dc.contributor.author", "true");

        // Clear authority caches BEFORE entity creation (required for authority-controlled fields)
        pluginService.clearNamedPluginClasses();
        choiceAuthorityService.clearCache();
        metadataAuthorityService.clearCache();

        context.turnOffAuthorisationSystem();

        EPerson submitter = EPersonBuilder.createEPerson(context)
                                          .withEmail("submitter@test.com")
                                          .withPassword(password)
                                          .build();

        EPerson authorSubmitter = EPersonBuilder.createEPerson(context)
                                                .withEmail("authorsubmitter@test.com")
                                                .withPassword(password)
                                                .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        // Person collection for researcher profiles
        Collection personCollection = CollectionBuilder.createCollection(context, parentCommunity)
                                                       .withName("Person Collection")
                                                       .withEntityType("Person")
                                                       .build();

        // Publication collection with BOTH submitter AND authorSubmitter in submitter group
        Collection pubCollection = CollectionBuilder.createCollection(context, parentCommunity)
                                                    .withName("Publication Collection")
                                                    .withEntityType("Publication")
                                                    .withSubmitterGroup(submitter, authorSubmitter)
                                                    .withSharedWorkspace()
                                                    .build();

        // Create a researcher profile (Person entity) owned by authorSubmitter
        Item authorProfile = ItemBuilder.createItem(context, personCollection)
                                        .withTitle("Author Submitter")
                                        .withIssueDate("2020-01-01")
                                        .withDspaceObjectOwner(authorSubmitter)
                                        .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef1 = new AtomicReference<>();
        AtomicReference<Integer> idRef2 = new AtomicReference<>();
        try {
            String submitterToken = getAuthToken(submitter.getEmail(), password);
            String authorSubmitterToken = getAuthToken(authorSubmitter.getEmail(), password);

            // Submitter creates workspace item for view/edit/deposit test
            getClient(submitterToken)
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", pubCollection.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef1.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            // Submitter creates another workspace item for delete test
            getClient(submitterToken)
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", pubCollection.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef2.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            // Add author metadata pointing to authorSubmitter's profile
            Map<String, String> authorValue = new HashMap<>();
            authorValue.put("value", "Author Submitter");
            authorValue.put("authority", authorProfile.getID().toString());
            authorValue.put("display", "Author Submitter");
            authorValue.put("confidence", String.valueOf(Choices.CF_ACCEPTED));

            List<Operation> addAuthorOps = List.of(
                new AddOperation("/sections/traditionalpageone/dc.contributor.author",
                                  List.of(authorValue)));
            getClient(submitterToken)
                .perform(patch("/api/submission/workspaceitems/" + idRef1.get())
                             .content(getPatchContent(addAuthorOps))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            // Also add author to workspace item 2 for delete test
            getClient(submitterToken)
                .perform(patch("/api/submission/workspaceitems/" + idRef2.get())
                             .content(getPatchContent(addAuthorOps))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            // AuthorSubmitter CAN view
            getClient(authorSubmitterToken)
                .perform(get("/api/submission/workspaceitems/" + idRef1.get()))
                .andExpect(status().isOk());

            // AuthorSubmitter CAN edit (add title and date for deposit)
            List<Operation> editOps = List.of(
                new AddOperation("/sections/traditionalpageone/dc.title",
                                  List.of(Map.of("value", "Title by author-submitter"))),
                new AddOperation("/sections/traditionalpageone/dc.date.issued",
                                  List.of(Map.of("value", "2026")))
            );
            getClient(authorSubmitterToken)
                .perform(patch("/api/submission/workspaceitems/" + idRef1.get())
                             .content(getPatchContent(editOps))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            // Grant license
            List<Operation> licenseOps = List.of(
                new AddOperation("/sections/license/granted", true));
            getClient(submitterToken)
                .perform(patch("/api/submission/workspaceitems/" + idRef1.get())
                             .content(getPatchContent(licenseOps))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            // Upload a file (needed for deposit validation)
            InputStream pdf = InputStream.nullInputStream();
            MockMultipartFile pdfFile = new MockMultipartFile("file", "/local/path/simple-article.pdf",
                                                              "application/pdf", pdf);
            getClient(submitterToken)
                .perform(multipart("/api/submission/workspaceitems/" + idRef1.get()).file(pdfFile))
                .andExpect(status().isCreated());

            // AuthorSubmitter CAN deposit (is author BUT also submitter of same collection)
            getClient(authorSubmitterToken)
                .perform(post("/api/workflow/workflowitems")
                             .content("/api/submission/workspaceitems/" + idRef1.get())
                             .contentType(textUriContentType))
                .andExpect(status().is2xxSuccessful());

            // AuthorSubmitter CAN delete (using second workspace item)
            getClient(authorSubmitterToken)
                .perform(delete("/api/submission/workspaceitems/" + idRef2.get()))
                .andExpect(status().isNoContent());

        } finally {
            if (idRef1.get() != null) {
                WorkspaceItemBuilder.deleteWorkspaceItem(idRef1.get());
            }
            if (idRef2.get() != null) {
                WorkspaceItemBuilder.deleteWorkspaceItem(idRef2.get());
            }
        }
    }

    /**
     * Scenario 3: Authors/Co-authors in a different collection's submitter group
     * can View and Edit, but CANNOT Deposit.
     */
    @Test
    public void testAuthorSubmitterDifferentCollectionCannotDeposit() throws Exception {
        // Configure authority control for dc.contributor.author
        configurationService.setProperty("choices.plugin.dc.contributor.author", "AuthorAuthority");
        configurationService.setProperty("choices.presentation.dc.contributor.author", "suggest");
        configurationService.setProperty("authority.controlled.dc.contributor.author", "true");

        // Clear authority caches BEFORE entity creation (required for authority-controlled fields)
        pluginService.clearNamedPluginClasses();
        choiceAuthorityService.clearCache();
        metadataAuthorityService.clearCache();

        context.turnOffAuthorisationSystem();

        EPerson submitter = EPersonBuilder.createEPerson(context)
                                          .withEmail("submitter@test.com")
                                          .withPassword(password)
                                          .build();

        EPerson author = EPersonBuilder.createEPerson(context)
                                       .withEmail("author@test.com")
                                       .withPassword(password)
                                       .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        // Person collection for researcher profiles
        Collection personCollection = CollectionBuilder.createCollection(context, parentCommunity)
                                                       .withName("Person Collection")
                                                       .withEntityType("Person")
                                                       .build();

        // Publication collection 1: submitter only (author is NOT in this submitter group)
        Collection pubCollection1 = CollectionBuilder.createCollection(context, parentCommunity)
                                                     .withName("Publication Collection 1")
                                                     .withEntityType("Publication")
                                                     .withSubmitterGroup(submitter)
                                                     .withSharedWorkspace()
                                                     .build();

        // Publication collection 2: author is in THIS submitter group (different collection)
        Collection pubCollection2 = CollectionBuilder.createCollection(context, parentCommunity)
                                                     .withName("Publication Collection 2")
                                                     .withEntityType("Publication")
                                                     .withSubmitterGroup(author)
                                                     .withSharedWorkspace()
                                                     .build();

        // Create researcher profile for author
        Item authorProfile = ItemBuilder.createItem(context, personCollection)
                                        .withTitle("Author Person")
                                        .withIssueDate("2020-01-01")
                                        .withDspaceObjectOwner(author)
                                        .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef = new AtomicReference<>();
        try {
            String submitterToken = getAuthToken(submitter.getEmail(), password);
            String authorToken = getAuthToken(author.getEmail(), password);

            // Submitter creates workspace item in pubCollection1
            getClient(submitterToken)
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", pubCollection1.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            // Add author metadata pointing to author's profile
            Map<String, String> authorValue = new HashMap<>();
            authorValue.put("value", "Author Person");
            authorValue.put("authority", authorProfile.getID().toString());
            authorValue.put("display", "Author Person");
            authorValue.put("confidence", String.valueOf(Choices.CF_ACCEPTED));

            List<Operation> addAuthorOps = List.of(
                new AddOperation("/sections/traditionalpageone/dc.contributor.author",
                                  List.of(authorValue)));
            getClient(submitterToken)
                .perform(patch("/api/submission/workspaceitems/" + idRef.get())
                             .content(getPatchContent(addAuthorOps))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            // Author CAN view (is co-author, shared workspace grants access)
            getClient(authorToken)
                .perform(get("/api/submission/workspaceitems/" + idRef.get()))
                .andExpect(status().isOk());

            // Author CAN edit
            List<Operation> editOps = List.of(
                new AddOperation("/sections/traditionalpageone/dc.title",
                                  List.of(Map.of("value", "Title by author"))));
            getClient(authorToken)
                .perform(patch("/api/submission/workspaceitems/" + idRef.get())
                             .content(getPatchContent(editOps))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            // Author CANNOT deposit (submitter of DIFFERENT collection, not this one)
            getClient(authorToken)
                .perform(post("/api/workflow/workflowitems")
                             .content("/api/submission/workspaceitems/" + idRef.get())
                             .contentType(textUriContentType))
                .andExpect(status().isForbidden());

        } finally {
            if (idRef.get() != null) {
                WorkspaceItemBuilder.deleteWorkspaceItem(idRef.get());
            }
        }
    }

    /**
     * Scenario 5: The specific submitter who started the item submission
     * can View, Edit, Delete, and Deposit.
     */
    @Test
    public void testOriginalSubmitterCanViewEditDeleteDepositInSharedWorkspace() throws Exception {
        context.turnOffAuthorisationSystem();

        EPerson submitter = EPersonBuilder.createEPerson(context)
                                          .withEmail("submitter@test.com")
                                          .withPassword(password)
                                          .build();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection pubCollection = CollectionBuilder.createCollection(context, parentCommunity)
                                                    .withName("Publication Collection")
                                                    .withEntityType("Publication")
                                                    .withSubmitterGroup(submitter)
                                                    .withSharedWorkspace()
                                                    .build();

        context.restoreAuthSystemState();

        AtomicReference<Integer> idRef1 = new AtomicReference<>();
        AtomicReference<Integer> idRef2 = new AtomicReference<>();
        try {
            String submitterToken = getAuthToken(submitter.getEmail(), password);

            // Original submitter creates workspace item for view/edit/deposit test
            getClient(submitterToken)
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", pubCollection.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef1.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            // Original submitter creates another workspace item for delete test
            getClient(submitterToken)
                .perform(post("/api/submission/workspaceitems")
                             .param("owningCollection", pubCollection.getID().toString())
                             .contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andDo(result -> idRef2.set(
                    read(result.getResponse().getContentAsString(), "$.id")));

            // Original submitter CAN view
            getClient(submitterToken)
                .perform(get("/api/submission/workspaceitems/" + idRef1.get()))
                .andExpect(status().isOk());

            // Original submitter CAN edit (add title and date for deposit)
            List<Operation> editOps = List.of(
                new AddOperation("/sections/traditionalpageone/dc.title",
                                  List.of(Map.of("value", "Title by original submitter"))),
                new AddOperation("/sections/traditionalpageone/dc.date.issued",
                                  List.of(Map.of("value", "2026")))
            );
            getClient(submitterToken)
                .perform(patch("/api/submission/workspaceitems/" + idRef1.get())
                             .content(getPatchContent(editOps))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            // Grant license
            List<Operation> licenseOps = List.of(
                new AddOperation("/sections/license/granted", true));
            getClient(submitterToken)
                .perform(patch("/api/submission/workspaceitems/" + idRef1.get())
                             .content(getPatchContent(licenseOps))
                             .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                .andExpect(status().isOk());

            // Upload a file (needed for deposit validation)
            InputStream pdf = InputStream.nullInputStream();
            MockMultipartFile pdfFile = new MockMultipartFile("file", "/local/path/simple-article.pdf",
                                                              "application/pdf", pdf);
            getClient(submitterToken)
                .perform(multipart("/api/submission/workspaceitems/" + idRef1.get()).file(pdfFile))
                .andExpect(status().isCreated());

            // Original submitter CAN deposit
            getClient(submitterToken)
                .perform(post("/api/workflow/workflowitems")
                             .content("/api/submission/workspaceitems/" + idRef1.get())
                             .contentType(textUriContentType))
                .andExpect(status().is2xxSuccessful());

            // Original submitter CAN delete (using second workspace item)
            getClient(submitterToken)
                .perform(delete("/api/submission/workspaceitems/" + idRef2.get()))
                .andExpect(status().isNoContent());

        } finally {
            if (idRef1.get() != null) {
                WorkspaceItemBuilder.deleteWorkspaceItem(idRef1.get());
            }
            if (idRef2.get() != null) {
                WorkspaceItemBuilder.deleteWorkspaceItem(idRef2.get());
            }
        }
    }

    private String uri(Item item) {
        ItemRest itemRest = itemConverter.convert(item, Projection.DEFAULT);
        return utils.linkToSingleResource(itemRest, "self").getHref();
    }
}
