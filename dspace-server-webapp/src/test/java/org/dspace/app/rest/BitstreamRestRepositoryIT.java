/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static com.jayway.jsonpath.JsonPath.read;
import static jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND;
import static jakarta.servlet.http.HttpServletResponse.SC_OK;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.apache.commons.io.IOUtils.toInputStream;
import static org.dspace.app.rest.matcher.MetadataMatcher.matchMetadata;
import static org.dspace.app.rest.matcher.MetadataMatcher.matchMetadataDoesNotExist;
import static org.dspace.app.rest.repository.patch.operation.BitstreamRemoveOperation.OPERATION_PATH_BITSTREAM_REMOVE;
import static org.dspace.core.Constants.WRITE;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.FileInputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.core.MediaType;
import org.apache.commons.codec.CharEncoding;
import org.dspace.app.rest.matcher.BitstreamFormatMatcher;
import org.dspace.app.rest.matcher.BitstreamMatcher;
import org.dspace.app.rest.matcher.BundleMatcher;
import org.dspace.app.rest.matcher.HalMatcher;
import org.dspace.app.rest.matcher.MetadataMatcher;
import org.dspace.app.rest.model.patch.Operation;
import org.dspace.app.rest.model.patch.RemoveOperation;
import org.dspace.app.rest.model.patch.ReplaceOperation;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.app.rest.test.MetadataPatchSuite;
import org.dspace.authorize.ResourcePolicy;
import org.dspace.authorize.service.ResourcePolicyService;
import org.dspace.builder.BitstreamBuilder;
import org.dspace.builder.BundleBuilder;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.EPersonBuilder;
import org.dspace.builder.GroupBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.builder.ResourcePolicyBuilder;
import org.dspace.content.Bitstream;
import org.dspace.content.BitstreamFormat;
import org.dspace.content.Bundle;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.DCDate;
import org.dspace.content.Item;
import org.dspace.content.MetadataSchemaEnum;
import org.dspace.content.service.BitstreamFormatService;
import org.dspace.content.service.BitstreamService;
import org.dspace.content.service.BundleService;
import org.dspace.content.service.CollectionService;
import org.dspace.content.service.CommunityService;
import org.dspace.content.service.ItemService;
import org.dspace.core.Constants;
import org.dspace.eperson.EPerson;
import org.dspace.eperson.Group;
import org.dspace.eperson.service.GroupService;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.hamcrest.Matchers;
import org.junit.Assert;
import org.junit.Ignore;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

public class BitstreamRestRepositoryIT extends AbstractControllerIntegrationTest {

    @Autowired
    CollectionService collectionService;
    @Autowired
    CommunityService communityService;
    @Autowired
    BundleService bundleService;
    @Autowired
    private BitstreamService bitstreamService;
    @Autowired
    private ResourcePolicyService resourcePolicyService;
    @Autowired
    private BitstreamFormatService bitstreamFormatService;
    @Autowired
    private GroupService groupService;
    @Autowired
    private ItemService itemService;
    @Autowired
    private ConfigurationService configurationService;

    @Autowired
    private ObjectMapper mapper;

    @Test
    public void findAllTest() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";
        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("description")
                .withMimeType("text/plain")
                .build();
        }

        //Add a bitstream to an item
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream1")
                .withDescription("description123")
                .withMimeType("text/plain")
                .build();
        }

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);

        getClient(token).perform(get("/api/core/bitstreams/"))
            .andExpect(status().isMethodNotAllowed());
    }

    //TODO Re-enable test after https://jira.duraspace.org/browse/DS-3774 is fixed
    @Ignore
    @Test
    public void findAllWithDeletedTest() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .build();

        String bitstreamContent = "This is an archived bitstream";
        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withMimeType("text/plain")
                .build();
        }

        //Add a bitstream to an item
        bitstreamContent = "This is a deleted bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream1")
                .withMimeType("text/plain")
                .build();
        }

        //Delete the last bitstream
        bitstreamService.delete(context, bitstream1);
        context.commit();

        getClient().perform(get("/api/core/bitstreams/"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$._embedded.bitstreams", contains(
                BitstreamMatcher.matchBitstreamEntry(bitstream)
            )))

        ;
    }

    @Test
    public void findOneBitstreamTest() throws Exception {

        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";
        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withMimeType("text/plain")
                .build();
        }

        //Add a bitstream to an item
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream1")
                .withDescription("Description1")
                .withMimeType("text/plain")
                .build();
        }

        context.restoreAuthSystemState();

        // When full projection is requested, response should include expected properties, links, and embeds.
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID())
                .param("projection", "full"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$", BitstreamMatcher.matchFullEmbeds()))
            .andExpect(jsonPath("$", BitstreamMatcher.matchBitstreamEntry(bitstream)))
            .andExpect(jsonPath("$", not(BitstreamMatcher.matchBitstreamEntry(bitstream1))))
        ;

        // When no projection is requested, response should include expected properties, links, and no embeds.
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", HalMatcher.matchNoEmbeds()))
        ;

    }

    @Test
    public void findOneBitstreamTest_EmbargoedBitstream_Anon() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1")
            .build();

        // a public item with an embargoed bitstream
        String bitstreamContent = "Embargoed!";

        Item publicItem1;
        Bitstream bitstream;
        try (InputStream is = toInputStream(bitstreamContent, org.apache.commons.lang3.CharEncoding.UTF_8)) {

            publicItem1 = ItemBuilder.createItem(context, col1)
                .withTitle("Public item 1")
                .withIssueDate("2017-10-17")
                .withAuthor("Smith, Donald")
                .build();

            bitstream = BitstreamBuilder
                .createBitstream(context, publicItem1, is)
                .withName("Test Embargoed Bitstream")
                .withDescription("This bitstream is embargoed")
                .withMimeType("text/plain")
                .withEmbargoPeriod(Period.ofMonths(3))
                .build();
        }
        context.restoreAuthSystemState();

        // Bitstream metadata should still be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", BitstreamMatcher.matchProperties(bitstream)))
            .andExpect(jsonPath("$", HalMatcher.matchNoEmbeds()))
            .andExpect(jsonPath("$", BitstreamMatcher.matchLinks(bitstream.getID())))
        ;

        // Also accessible as embedded object by anonymous request
        getClient().perform(get("/api/core/items/" + publicItem1.getID() + "?embed=bundles/bitstreams"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.bundles._embedded.bundles[0]._embedded.bitstreams._embedded" +
                ".bitstreams[0]", BitstreamMatcher.matchProperties(bitstream)))
        ;
    }

    @Test
    public void findOneBitstreamFormatTest_EmbargoedBitstream_Anon() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1")
            .build();

        // a public item with an embargoed bitstream
        String bitstreamContent = "Embargoed!";

        BitstreamFormat bitstreamFormat = bitstreamFormatService.findByMIMEType(context, "text/plain");

        Item publicItem1;
        Bitstream bitstream;
        try (InputStream is = toInputStream(bitstreamContent, org.apache.commons.lang3.CharEncoding.UTF_8)) {

            publicItem1 = ItemBuilder.createItem(context, col1)
                .withTitle("Public item 1")
                .withIssueDate("2017-10-17")
                .withAuthor("Smith, Donald")
                .build();

            bitstream = BitstreamBuilder
                .createBitstream(context, publicItem1, is)
                .withName("Test Embargoed Bitstream")
                .withDescription("This bitstream is embargoed")
                .withMimeType(bitstreamFormat.getMIMEType())
                .withEmbargoPeriod(Period.ofMonths(3))
                .build();
        }
        context.restoreAuthSystemState();

        // Bitstream format should still be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/format"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", BitstreamFormatMatcher.matchBitstreamFormat(
                bitstreamFormat.getID(), bitstreamFormat.getMIMEType(), bitstreamFormat.getDescription())))
            .andExpect(jsonPath("$", HalMatcher.matchNoEmbeds()))
        ;
    }

    @Test
    public void findOneBitstreamTest_NoReadPolicyOnBitstream_Anon() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";

        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withMimeType("text/plain")
                .build();
        }

        // Remove all READ policies on bitstream
        resourcePolicyService.removePolicies(context, bitstream, Constants.READ);

        context.restoreAuthSystemState();

        // Bitstream metadata should still be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", BitstreamMatcher.matchProperties(bitstream)))
            .andExpect(jsonPath("$", HalMatcher.matchNoEmbeds()))
            .andExpect(jsonPath("$", BitstreamMatcher.matchLinks(bitstream.getID())))
        ;

        // Also accessible as embedded object by anonymous request
        getClient().perform(get("/api/core/items/" + publicItem1.getID() + "?embed=bundles/bitstreams"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$._embedded.bundles._embedded.bundles[0]._embedded.bitstreams._embedded" +
                ".bitstreams[0]", BitstreamMatcher.matchProperties(bitstream)))
        ;
    }

    @Test
    public void findOneBitstreamFormatTest_NoReadPolicyOnBitstream_Anon() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";

        BitstreamFormat bitstreamFormat = bitstreamFormatService.findByMIMEType(context, "text/plain");

        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withMimeType(bitstreamFormat.getMIMEType())
                .build();
        }

        // Remove all READ policies on bitstream
        resourcePolicyService.removePolicies(context, bitstream, Constants.READ);

        context.restoreAuthSystemState();

        // Bitstream format should still be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/format"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", BitstreamFormatMatcher.matchBitstreamFormat(
                bitstreamFormat.getID(), bitstreamFormat.getMIMEType(), bitstreamFormat.getDescription())))
            .andExpect(jsonPath("$", HalMatcher.matchNoEmbeds()))
        ;
    }

    @Test
    public void findOneBitstreamTest_EmbargoedBitstream_NoREADRightsOnBundle() throws Exception {
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(eperson);

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1")
            .build();

        // a public item with an embargoed bitstream
        String bitstreamContent = "Embargoed!";

        Item publicItem1;
        Bitstream bitstream;
        try (InputStream is = toInputStream(bitstreamContent, org.apache.commons.lang3.CharEncoding.UTF_8)) {

            publicItem1 = ItemBuilder.createItem(context, col1)
                .withTitle("Public item 1")
                .withIssueDate("2017-10-17")
                .withAuthor("Smith, Donald")
                .build();

            bitstream = BitstreamBuilder
                .createBitstream(context, publicItem1, is)
                .withName("Test Embargoed Bitstream")
                .withDescription("This bitstream is embargoed")
                .withMimeType("text/plain")
                .withEmbargoPeriod(Period.ofMonths(3))
                .build();
        }

        // Remove read policies on bundle of bitstream
        resourcePolicyService.removePolicies(context, bitstream.getBundles().get(0), Constants.READ);

        context.restoreAuthSystemState();

        // Bitstream metadata should not be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isUnauthorized())
        ;

        // Bitstream metadata should not be accessible by submitter
        String submitterToken = getAuthToken(context.getCurrentUser().getEmail(), password);
        getClient(submitterToken).perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isForbidden())
        ;

        // Bitstream metadata should be accessible by admin
        String adminToken = getAuthToken(admin.getEmail(), password);
        getClient(adminToken).perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk())
        ;
    }

    @Test
    public void findOneBitstreamFormatTest_EmbargoedBitstream_NoREADRightsOnBundle() throws Exception {
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(eperson);

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1")
            .build();

        // a public item with an embargoed bitstream
        String bitstreamContent = "Embargoed!";

        BitstreamFormat bitstreamFormat = bitstreamFormatService.findByMIMEType(context, "text/plain");

        Item publicItem1;
        Bitstream bitstream;
        try (InputStream is = toInputStream(bitstreamContent, org.apache.commons.lang3.CharEncoding.UTF_8)) {

            publicItem1 = ItemBuilder.createItem(context, col1)
                .withTitle("Public item 1")
                .withIssueDate("2017-10-17")
                .withAuthor("Smith, Donald")
                .build();

            bitstream = BitstreamBuilder
                .createBitstream(context, publicItem1, is)
                .withName("Test Embargoed Bitstream")
                .withDescription("This bitstream is embargoed")
                .withMimeType(bitstreamFormat.getMIMEType())
                .withEmbargoPeriod(Period.ofMonths(3))
                .build();
        }

        // Remove read policies on bundle of bitstream
        resourcePolicyService.removePolicies(context, bitstream.getBundles().get(0), Constants.READ);

        context.restoreAuthSystemState();

        // Bitstream format should not be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/format"))
            .andExpect(status().isUnauthorized())
        ;

        // Bitstream format should not be accessible by submitter
        String submitterToken = getAuthToken(context.getCurrentUser().getEmail(), password);
        getClient(submitterToken).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/format"))
            .andExpect(status().isForbidden())
        ;

        // Bitstream format should be accessible by admin
        String adminToken = getAuthToken(admin.getEmail(), password);
        getClient(adminToken).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/format"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", BitstreamFormatMatcher.matchBitstreamFormat(
                bitstreamFormat.getID(), bitstreamFormat.getMIMEType(), bitstreamFormat.getDescription())))
            .andExpect(jsonPath("$", HalMatcher.matchNoEmbeds()))
        ;
    }

    @Test
    public void findOneBitstreamTest_EmbargoedBitstream_ePersonREADRightsOnBundle() throws Exception {
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(eperson);

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1")
            .build();

        // a public item with an embargoed bitstream
        String bitstreamContent = "Embargoed!";

        Item publicItem1;
        Bitstream bitstream;
        try (InputStream is = toInputStream(bitstreamContent, org.apache.commons.lang3.CharEncoding.UTF_8)) {

            publicItem1 = ItemBuilder.createItem(context, col1)
                .withTitle("Public item 1")
                .withIssueDate("2017-10-17")
                .withAuthor("Smith, Donald")
                .build();

            bitstream = BitstreamBuilder
                .createBitstream(context, publicItem1, is)
                .withName("Test Embargoed Bitstream")
                .withDescription("This bitstream is embargoed")
                .withMimeType("text/plain")
                .withEmbargoPeriod(Period.ofMonths(3))
                .build();
        }

        // Replace anon read policy on bundle of bitstream with ePerson READ policy
        resourcePolicyService.removePolicies(context, bitstream.getBundles().get(0), Constants.READ);
        ResourcePolicyBuilder.createResourcePolicy(context, eperson, null)
                             .withAction(Constants.READ)
                             .withDspaceObject(bitstream.getBundles().get(0)).build();

        context.restoreAuthSystemState();

        // Bitstream metadata should not be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isUnauthorized())
        ;

        // Bitstream metadata should be accessible by eperson
        String submitterToken = getAuthToken(context.getCurrentUser().getEmail(), password);
        getClient(submitterToken).perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk())
        ;

        // Bitstream metadata should be accessible by admin
        String adminToken = getAuthToken(admin.getEmail(), password);
        getClient(adminToken).perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk())
        ;
    }

    @Test
    public void findOneBitstreamFormatTest_EmbargoedBitstream_ePersonREADRightsOnBundle() throws Exception {
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(eperson);

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1")
            .build();

        // a public item with an embargoed bitstream
        String bitstreamContent = "Embargoed!";

        BitstreamFormat bitstreamFormat = bitstreamFormatService.findByMIMEType(context, "text/plain");

        Item publicItem1;
        Bitstream bitstream;
        try (InputStream is = toInputStream(bitstreamContent, org.apache.commons.lang3.CharEncoding.UTF_8)) {

            publicItem1 = ItemBuilder.createItem(context, col1)
                .withTitle("Public item 1")
                .withIssueDate("2017-10-17")
                .withAuthor("Smith, Donald")
                .build();

            bitstream = BitstreamBuilder
                .createBitstream(context, publicItem1, is)
                .withName("Test Embargoed Bitstream")
                .withDescription("This bitstream is embargoed")
                .withMimeType(bitstreamFormat.getMIMEType())
                .withEmbargoPeriod(Period.ofMonths(3))
                .build();
        }

        // Replace anon read policy on bundle of bitstream with ePerson READ policy
        resourcePolicyService.removePolicies(context, bitstream.getBundles().get(0), Constants.READ);
        ResourcePolicyBuilder.createResourcePolicy(context, eperson, null)
                             .withAction(Constants.READ)
                             .withDspaceObject(bitstream.getBundles().get(0)).build();

        context.restoreAuthSystemState();

        // Bitstream format should not be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/format"))
            .andExpect(status().isUnauthorized())
        ;

        // Bitstream format should be accessible by eperson
        String submitterToken = getAuthToken(context.getCurrentUser().getEmail(), password);
        getClient(submitterToken).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/format"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", BitstreamFormatMatcher.matchBitstreamFormat(
                bitstreamFormat.getID(), bitstreamFormat.getMIMEType(), bitstreamFormat.getDescription())))
            .andExpect(jsonPath("$", HalMatcher.matchNoEmbeds()))
        ;

        // Bitstream format should be accessible by admin
        String adminToken = getAuthToken(admin.getEmail(), password);
        getClient(adminToken).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/format"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", BitstreamFormatMatcher.matchBitstreamFormat(
                bitstreamFormat.getID(), bitstreamFormat.getMIMEType(), bitstreamFormat.getDescription())))
            .andExpect(jsonPath("$", HalMatcher.matchNoEmbeds()))
        ;
    }

    @Test
    public void findOneBitstreamTest_EmbargoedBitstream_NoREADRightsOnItem() throws Exception {
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(eperson);

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1")
            .build();

        // a public item with an embargoed bitstream
        String bitstreamContent = "Embargoed!";

        Item publicItem1;
        Bitstream bitstream;
        try (InputStream is = toInputStream(bitstreamContent, org.apache.commons.lang3.CharEncoding.UTF_8)) {

            publicItem1 = ItemBuilder.createItem(context, col1)
                .withTitle("Public item 1")
                .withIssueDate("2017-10-17")
                .withAuthor("Smith, Donald")
                .build();

            bitstream = BitstreamBuilder
                .createBitstream(context, publicItem1, is)
                .withName("Test Embargoed Bitstream")
                .withDescription("This bitstream is embargoed")
                .withMimeType("text/plain")
                .withEmbargoPeriod(Period.ofMonths(3))
                .build();
        }

        // Remove read policies on item of bitstream
        resourcePolicyService.removePolicies(context, publicItem1, Constants.READ);

        context.restoreAuthSystemState();

        // Bitstream metadata should not be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isUnauthorized())
        ;

        // Bitstream metadata should not be accessible by submitter
        String submitterToken = getAuthToken(context.getCurrentUser().getEmail(), password);
        getClient(submitterToken).perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isForbidden())
        ;

        // Bitstream metadata should be accessible by admin
        String adminToken = getAuthToken(admin.getEmail(), password);
        getClient(adminToken).perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk())
        ;
    }

    @Test
    public void findOneBitstreamTest_EmbargoedBitstream_ePersonREADRightsOnItem() throws Exception {
        context.turnOffAuthorisationSystem();
        context.setCurrentUser(eperson);

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1")
            .build();

        // a public item with an embargoed bitstream
        String bitstreamContent = "Embargoed!";

        Item publicItem1;
        Bitstream bitstream;
        try (InputStream is = toInputStream(bitstreamContent, org.apache.commons.lang3.CharEncoding.UTF_8)) {

            publicItem1 = ItemBuilder.createItem(context, col1)
                .withTitle("Public item 1")
                .withIssueDate("2017-10-17")
                .withAuthor("Smith, Donald")
                .build();

            bitstream = BitstreamBuilder
                .createBitstream(context, publicItem1, is)
                .withName("Test Embargoed Bitstream")
                .withDescription("This bitstream is embargoed")
                .withMimeType("text/plain")
                .withEmbargoPeriod(Period.ofMonths(3))
                .build();
        }

        // Replace anon read policy on item of bitstream with ePerson READ policy
        resourcePolicyService.removePolicies(context, publicItem1, Constants.READ);
        ResourcePolicyBuilder.createResourcePolicy(context, eperson, null)
                             .withAction(Constants.READ)
                             .withDspaceObject(publicItem1).build();

        context.restoreAuthSystemState();

        // Bitstream metadata should not be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isUnauthorized())
        ;

        // Bitstream metadata should be accessible by eperson
        String submitterToken = getAuthToken(context.getCurrentUser().getEmail(), password);
        getClient(submitterToken).perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk())
        ;

        // Bitstream metadata should be accessible by admin
        String adminToken = getAuthToken(admin.getEmail(), password);
        getClient(adminToken).perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk())
        ;
    }

    @Test
    public void findOneBitstreamRelsTest() throws Exception {

        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";
        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withMimeType("text/plain")
                .build();
        }

        //Add a bitstream to an item
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream1")
                .withDescription("Description1234")
                .withMimeType("text/plain")
                .build();
        }

        context.restoreAuthSystemState();

        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/format"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$", BitstreamFormatMatcher.matchBitstreamFormatMimeType("text/plain")))
        ;

        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/content"))
            .andExpect(status().isOk())
            .andExpect(content().string("ThisIsSomeDummyText"))
        ;

    }

    @Test
    public void findOneLogoBitstreamTest() throws Exception {

        // We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();

        // ** GIVEN **
        // 1. A community with a logo
        parentCommunity = CommunityBuilder.createCommunity(context).withName("Community").withLogo("logo_community")
            .build();

        // 2. A collection with a logo
        Collection col = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection")
            .withLogo("logo_collection").build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/core/bitstreams/" + parentCommunity.getLogo().getID()))
            .andExpect(status().isOk());

        getClient().perform(get("/api/core/bitstreams/" + col.getLogo().getID())).andExpect(status().isOk());

    }

    @Test
    public void findOneLogoBitstreamRelsTest() throws Exception {

        // We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();

        // ** GIVEN **
        // 1. A community with a logo
        parentCommunity = CommunityBuilder.createCommunity(context).withName("Community").withLogo("logo_community")
            .build();

        // 2. A collection with a logo
        Collection col = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection")
            .withLogo("logo_collection").build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/core/bitstreams/" + parentCommunity.getLogo().getID() + "/content"))
            .andExpect(status().isOk()).andExpect(content().string("logo_community"));

        getClient().perform(get("/api/core/bitstreams/" + col.getLogo().getID() + "/content"))
            .andExpect(status().isOk()).andExpect(content().string("logo_collection"));
    }

    @Test
    public void findOneWrongUUID() throws Exception {

        //We turn off the authorization system in order to create the structure as defined below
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

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);

        getClient(token).perform(get("/api/core/bitstreams/" + UUID.randomUUID()))
            .andExpect(status().isNotFound())
        ;

    }

    @Test
    public void deleteOne() throws Exception {

        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";
        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withMimeType("text/plain")
                .build();
        }

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);

        // Delete
        getClient(token).perform(delete("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().is(204));

        // Verify 404 after delete
        getClient(token).perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isNotFound());
    }

    @Test
    public void deleteForbidden() throws Exception {

        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";
        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withMimeType("text/plain")
                .build();
        }

        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);

        // Delete using an unauthorized user
        getClient(token).perform(delete("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isForbidden());

        // Verify the bitstream is still here
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk());
    }

    @Test
    public void deleteUnauthorized() throws Exception {

        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";
        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withMimeType("text/plain")
                .build();
        }

        context.restoreAuthSystemState();

        // Delete as anonymous
        getClient().perform(delete("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isUnauthorized());

        // Verify the bitstream is still here
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk());
    }

    @Test
    public void deleteLogo() throws Exception {
        // We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();

        // ** GIVEN **
        // 1. A community with a logo
        parentCommunity = CommunityBuilder.createCommunity(context).withName("Community").withLogo("logo_community")
            .build();

        // 2. A collection with a logo
        Collection col = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection")
            .withLogo("logo_collection").build();

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);

        // trying to DELETE parentCommunity logo should work
        getClient(token).perform(delete("/api/core/bitstreams/" + parentCommunity.getLogo().getID()))
            .andExpect(status().is(204));

        // trying to DELETE collection logo should work
        getClient(token).perform(delete("/api/core/bitstreams/" + col.getLogo().getID()))
            .andExpect(status().is(204));
    }

    @Test
    public void deleteMissing() throws Exception {
        String token = getAuthToken(admin.getEmail(), password);

        // Delete
        getClient(token).perform(delete("/api/core/bitstreams/1c11f3f1-ba1f-4f36-908a-3f1ea9a557eb"))
            .andExpect(status().isNotFound());

        // Verify 404 after failed delete
        getClient(token).perform(delete("/api/core/bitstreams/1c11f3f1-ba1f-4f36-908a-3f1ea9a557eb"))
            .andExpect(status().isNotFound());
    }

    @Test
    public void deleteDeleted() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";
        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withMimeType("text/plain")
                .build();
        }

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);

        // Delete
        getClient(token).perform(delete("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().is(204));

        // Verify 404 when trying to delete a non-existing bitstream
        getClient(token).perform(delete("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isNotFound());
    }

    @Test
    public void patchBitstreamMetadataAuthorized() throws Exception {
        runPatchMetadataTests(admin, 200);
    }

    @Test
    public void patchBitstreamMetadataUnauthorized() throws Exception {
        runPatchMetadataTests(eperson, 403);
    }

    private void runPatchMetadataTests(EPerson asUser, int expectedStatus) throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).withName("Community").withLogo("logo_community")
            .build();
        context.restoreAuthSystemState();
        String token = getAuthToken(asUser.getEmail(), password);

        new MetadataPatchSuite(mapper).runWith(getClient(token), "/api/core/bitstreams/"
                + parentCommunity.getLogo().getID(), expectedStatus);
    }

    @Test
    public void patchReplaceMultipleDescriptionBitstream() throws Exception {
        context.turnOffAuthorisationSystem();

        List<String> bitstreamDescriptions = List.of(
            "FIRST",
            "SECOND",
            "THIRD"
        );

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 =
            CommunityBuilder.createSubCommunity(context, parentCommunity).withName("Sub Community").build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item publicItem1 = ItemBuilder.createItem(context, col1).withTitle("Test").build();

        String bitstreamContent = "ThisIsSomeDummyText";
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withMimeType("text/plain")
                .build();
        }

        this.bitstreamService
            .addMetadata(
                context, bitstream,
                MetadataSchemaEnum.DC.getName(), "description", null,
                Item.ANY, bitstreamDescriptions
            );

        context.restoreAuthSystemState();
        String token = getAuthToken(admin.getEmail(), password);

        getClient(token)
            .perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk())
            .andExpect(
                jsonPath("$.metadata",
                    allOf(
                        MetadataMatcher.matchMetadata("dc.description", bitstreamDescriptions.get(0), 0),
                        MetadataMatcher.matchMetadata("dc.description", bitstreamDescriptions.get(1), 1),
                        MetadataMatcher.matchMetadata("dc.description", bitstreamDescriptions.get(2), 2)
                    )
                )
            );

        List<Operation> ops = List.of(
            new ReplaceOperation("/metadata/dc.description/0", bitstreamDescriptions.get(2)),
            new ReplaceOperation("/metadata/dc.description/1", bitstreamDescriptions.get(0)),
            new ReplaceOperation("/metadata/dc.description/2", bitstreamDescriptions.get(1))
        );
        String requestBody = getPatchContent(ops);
        getClient(token)
            .perform(patch("/api/core/bitstreams/" + bitstream.getID())
            .content(requestBody)
            .contentType(jakarta.ws.rs.core.MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isOk())
            .andExpect(
                jsonPath("$.metadata",
                    allOf(
                        MetadataMatcher.matchMetadata("dc.description", bitstreamDescriptions.get(2), 0),
                        MetadataMatcher.matchMetadata("dc.description", bitstreamDescriptions.get(0), 1),
                        MetadataMatcher.matchMetadata("dc.description", bitstreamDescriptions.get(1), 2)
                    )
                )
            );
        getClient(token)
            .perform(get("/api/core/bitstreams/" + bitstream.getID()))
            .andExpect(status().isOk())
            .andExpect(
                jsonPath("$.metadata",
                    allOf(
                        MetadataMatcher.matchMetadata("dc.description", bitstreamDescriptions.get(2), 0),
                        MetadataMatcher.matchMetadata("dc.description", bitstreamDescriptions.get(0), 1),
                        MetadataMatcher.matchMetadata("dc.description", bitstreamDescriptions.get(1), 2)
                    )
                )
            );
    }


    @Test
    public void testHiddenMetadataForAnonymousUser() throws Exception {

        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";
        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withProvenance("Provenance Data")
                .withMimeType("text/plain")
                .build();
        }

        context.restoreAuthSystemState();

        // When full projection is requested, response should include expected properties, links, and embeds.
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID())
                .param("projection", "full"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$", BitstreamMatcher.matchFullEmbeds()))
            .andExpect(jsonPath("$", BitstreamMatcher.matchBitstreamEntry(bitstream)))
            .andExpect(jsonPath("$.metadata", matchMetadata("dc.title", "Bitstream")))
            .andExpect(jsonPath("$.metadata", matchMetadataDoesNotExist("dc.description.provenance")))
        ;

    }

    @Test
    public void testHiddenMetadataForAdminUser() throws Exception {

        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";
        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withProvenance("Provenance Data")
                .withMimeType("text/plain")
                .build();
        }

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);

        // When full projection is requested, response should include expected properties, links, and embeds.
        getClient(token).perform(get("/api/core/bitstreams/" + bitstream.getID())
                .param("projection", "full"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$", BitstreamMatcher.matchFullEmbeds()))
            .andExpect(jsonPath("$", BitstreamMatcher.matchBitstreamEntry(bitstream)))
            .andExpect(jsonPath("$.metadata", matchMetadata("dc.title", "Bitstream")))
            .andExpect(jsonPath("$.metadata", matchMetadata("dc.description.provenance", "Provenance Data")))
        ;

    }


    @Test
    public void testHiddenMetadataForUserWithWriteRights() throws Exception {

        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";
        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withProvenance("Provenance Data")
                .withMimeType("text/plain")
                .build();
        }

        ResourcePolicyBuilder.createResourcePolicy(context, eperson, null)
                             .withAction(WRITE)
                             .withDspaceObject(col1)
                             .build();

        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);


        // When full projection is requested, response should include expected properties, links, and embeds.
        getClient(token).perform(get("/api/core/bitstreams/" + bitstream.getID())
                .param("projection", "full"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$", BitstreamMatcher.matchFullEmbeds()))
            .andExpect(jsonPath("$", BitstreamMatcher.matchBitstreamEntry(bitstream)))
            .andExpect(jsonPath("$.metadata", matchMetadata("dc.title", "Bitstream")))
            .andExpect(jsonPath("$.metadata", matchMetadataDoesNotExist("dc.description.provenance")))
        ;

    }

    @Test
    public void getEmbeddedBundleForBitstream() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";

        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withMimeType("text/plain")
                .build();
        }

        Bundle bundle = bitstream.getBundles().get(0);

        //Get the bitstream with embedded bundle
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "?embed=bundle"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$._embedded.bundle",
                BundleMatcher.matchProperties(
                    bundle.getName(),
                    bundle.getID(),
                    bundle.getHandle(),
                    bundle.getType()
                )
            ));
    }

    @Test
    /**
     * This test proves that, if a bitstream is linked to multiple bundles, we only ever return the first bundle.
     * **NOTE: DSpace does NOT support or expect to have a bitstream linked to multiple bundles**.
     * But, because the database does allow for it, this test simply proves the REST API will respond without an error.
     */
    public void linksToFirstBundleWhenMultipleBundles() throws Exception {
        //We turn off the authorization system in order to create the structure as defined below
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

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent = "ThisIsSomeDummyText";

        //Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream")
                .withDescription("Description")
                .withMimeType("text/plain")
                .build();
        }

        // Add default content bundle to list of bundles
        List<Bundle> bundles = itemService.getBundles(publicItem1, Constants.CONTENT_BUNDLE_NAME);

        // Add this bitstream to a second bundle & append to list of bundles
        bundles.add(BundleBuilder.createBundle(context, publicItem1)
            .withName("second bundle")
            .withBitstream(bitstream).build());

        // While in DSpace code, Bundles are *unordered*, in Hibernate v5 + H2 v2.x, they are returned sorted by UUID.
        // So, we reorder this list of created Bundles by UUID to get their expected return order.
        // NOTE: Once on Hibernate v6, this might need "toString()" removed as it may sort UUIDs based on RFC 4412.
        Comparator<Bundle> compareByUUID = Comparator.comparing(b -> b.getID().toString());
        bundles.sort(compareByUUID);

        //Get bundle should contain the first bundle in the list
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/bundle"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BundleMatcher.matchProperties(
                    bundles.get(0).getName(),
                    bundles.get(0).getID(),
                    bundles.get(0).getHandle(),
                    bundles.get(0).getType()
                )
            ));
    }

    @Test
    public void linksToEmptyWhenNoBundle() throws Exception {
        // We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();

        // ** GIVEN **
        // 1. A community with a logo
        parentCommunity = CommunityBuilder.createCommunity(context).withName("Community").withLogo("logo_community")
            .build();

        // 2. A collection with a logo
        Collection col = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection")
            .withLogo("logo_collection").build();

        Bitstream bitstream = parentCommunity.getLogo();

        //Get bundle should contain an empty response
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/bundle"))
            .andExpect(status().isNoContent());
    }


    @Test
    public void thumbnailEndpointTest() throws Exception {
        // Given an Item
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1").build();

        Item item = ItemBuilder.createItem(context, col1)
            .withTitle("Test item -- thumbnail")
            .withIssueDate("2017-10-17")
            .withAuthor("Smith, Donald").withAuthor("Doe, John")
            .build();

        Bundle originalBundle = BundleBuilder.createBundle(context, item)
            .withName(Constants.DEFAULT_BUNDLE_NAME)
            .build();
        Bundle thumbnailBundle = BundleBuilder.createBundle(context, item)
            .withName("THUMBNAIL")
            .build();

        InputStream is = toInputStream("dummy", "utf-8");

        // With an ORIGINAL Bitstream & matching THUMBNAIL Bitstream
        Bitstream bitstream = BitstreamBuilder.createBitstream(context, originalBundle, is)
            .withName("test.pdf")
            .withMimeType("application/pdf")
            .build();
        Bitstream thumbnail = BitstreamBuilder.createBitstream(context, thumbnailBundle, is)
            .withName("test.pdf.jpg")
            .withMimeType("image/jpeg")
            .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/thumbnail"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.uuid", Matchers.is(thumbnail.getID().toString())))
            .andExpect(jsonPath("$.type", is("bitstream")));
    }

    @Test
    public void thumbnailEndpointTestWithSpecialCharactersInFileName() throws Exception {
        // Given an Item
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1").build();

        Item item = ItemBuilder.createItem(context, col1)
            .withTitle("Test item -- thumbnail")
            .withIssueDate("2017-10-17")
            .withAuthor("Smith, Donald").withAuthor("Doe, John")
            .build();

        Bundle originalBundle = BundleBuilder.createBundle(context, item)
            .withName(Constants.DEFAULT_BUNDLE_NAME)
            .build();
        Bundle thumbnailBundle = BundleBuilder.createBundle(context, item)
            .withName("THUMBNAIL")
            .build();

        InputStream is = toInputStream("dummy", "utf-8");

        // With an ORIGINAL Bitstream & matching THUMBNAIL Bitstream containing special characters in filenames
        Bitstream bitstream = BitstreamBuilder.createBitstream(context, originalBundle, is)
            .withName("test (2023) file.pdf")
            .withMimeType("application/pdf")
            .build();
        Bitstream thumbnail = BitstreamBuilder.createBitstream(context, thumbnailBundle, is)
            .withName("test (2023) file.pdf.jpg")
            .withMimeType("image/jpeg")
            .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        getClient(tokenAdmin).perform(get("/api/core/bitstreams/" + bitstream.getID() + "/thumbnail"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.uuid", Matchers.is(thumbnail.getID().toString())))
            .andExpect(jsonPath("$.type", is("bitstream")));
    }

    @Test
    public void thumbnailEndpointMultipleThumbnailsWithPrimaryBitstreamTest() throws Exception {
        // Given an Item
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1").build();

        Item item = ItemBuilder.createItem(context, col1)
            .withTitle("Test item -- thumbnail")
            .withIssueDate("2017-10-17")
            .withAuthor("Smith, Donald").withAuthor("Doe, John")
            .build();

        Bundle originalBundle = BundleBuilder.createBundle(context, item)
            .withName(Constants.DEFAULT_BUNDLE_NAME)
            .build();
        Bundle thumbnailBundle = BundleBuilder.createBundle(context, item)
            .withName("THUMBNAIL")
            .build();

        InputStream is = toInputStream("dummy", "utf-8");

        // With multiple ORIGINAL Bitstreams & matching THUMBNAIL Bitstreams
        Bitstream bitstream1 = BitstreamBuilder.createBitstream(context, originalBundle, is)
            .withName("test1.pdf")
            .withMimeType("application/pdf")
            .build();
        Bitstream bitstream2 = BitstreamBuilder.createBitstream(context, originalBundle, is)
            .withName("test2.pdf")
            .withMimeType("application/pdf")
            .build();
        Bitstream primaryBitstream = BitstreamBuilder.createBitstream(context, originalBundle, is)
            .withName("test3.pdf")
            .withMimeType("application/pdf")
            .build();

        Bitstream thumbnail1 = BitstreamBuilder.createBitstream(context, thumbnailBundle, is)
            .withName("test1.pdf.jpg")
            .withMimeType("image/jpeg")
            .build();
        Bitstream thumbnail2 = BitstreamBuilder.createBitstream(context, thumbnailBundle, is)
            .withName("test2.pdf.jpg")
            .withMimeType("image/jpeg")
            .build();
        Bitstream primaryThumbnail = BitstreamBuilder.createBitstream(context, thumbnailBundle, is)
            .withName("test3.pdf.jpg")
            .withMimeType("image/jpeg")
            .build();

        // and a primary Bitstream
        originalBundle.setPrimaryBitstreamID(primaryBitstream);

        context.restoreAuthSystemState();

        // Bitstream thumbnail endpoints should link to the right thumbnail Bitstreams
        getClient().perform(get("/api/core/bitstreams/" + primaryBitstream.getID() + "/thumbnail"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.uuid", Matchers.is(primaryThumbnail.getID().toString())))
            .andExpect(jsonPath("$.type", is("bitstream")));

        getClient().perform(get("/api/core/bitstreams/" + bitstream1.getID() + "/thumbnail"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.uuid", Matchers.is(thumbnail1.getID().toString())))
            .andExpect(jsonPath("$.type", is("bitstream")));

        getClient().perform(get("/api/core/bitstreams/" + bitstream2.getID() + "/thumbnail"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.uuid", Matchers.is(thumbnail2.getID().toString())))
            .andExpect(jsonPath("$.type", is("bitstream")));
    }

    @Test
    public void thumbnailEndpointItemWithoutThumbnailsTest() throws Exception {
        // Given an Item
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1").build();

        Item item = ItemBuilder.createItem(context, col1)
            .withTitle("Test item -- thumbnail")
            .withIssueDate("2017-10-17")
            .withAuthor("Smith, Donald").withAuthor("Doe, John")
            .build();

        Bundle originalBundle = BundleBuilder.createBundle(context, item)
            .withName(Constants.DEFAULT_BUNDLE_NAME)
            .build();
        // With an empty THUMBNAIL bundle
        Bundle thumbnailBundle = BundleBuilder.createBundle(context, item)
            .withName("THUMBNAIL")
            .build();

        InputStream is = toInputStream("dummy", "utf-8");

        Bitstream bitstream = BitstreamBuilder.createBitstream(context, originalBundle, is)
            .withName("test.pdf")
            .withMimeType("application/pdf")
            .build();

        context.restoreAuthSystemState();

        // Should fail with HTTP 204
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/thumbnail"))
            .andExpect(status().isNoContent());

        // With a THUMBNAIL bitstream that doesn't match the ORIGINAL Bitstream's name
        context.turnOffAuthorisationSystem();
        BitstreamBuilder.createBitstream(context, thumbnailBundle, is)
            .withName("random.pdf.jpg")
            .withMimeType("image/jpeg")
            .build();
        context.restoreAuthSystemState();

        // Should still fail with HTTP 204
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/thumbnail"))
            .andExpect(status().isNoContent());
    }

    @Test
    public void findByHandleAndFileNameForPublicItem() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream1")
                .withMimeType("text/plain")
                .build();
        }

        bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream2 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream2 = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("Bitstream2")
                .withMimeType("text/plain")
                .build();
        }


        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("filename", "Bitstream1")
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream1)
            ));

        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("filename", "Bitstream2")
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream2)
            ));
    }

    @Test
    public void findByHandleAndFileNameForEmbargoItem() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item embargoItem1 = ItemBuilder.createItem(context, col1)
                                      .withTitle("Test")
                                      .withIssueDate("2010-10-17")
                                      .withAuthor("Smith, Donald")
                                      .withEmbargoPeriod(Period.ofMonths(6))
                                      .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, embargoItem1, is)
                .withName("Bitstream1")
                .withMimeType("text/plain")
                .build();
        }

        Group group = groupService.findByName(context, Group.ANONYMOUS);

        bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream2 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream2 = BitstreamBuilder.
                createBitstream(context, embargoItem1, is)
                .withName("Bitstream2")
                .withMimeType("text/plain")
                .withReaderGroup(group)
                .build();
        }


        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", embargoItem1.getHandle())
                .param("filename", "Bitstream1")
            )
            .andExpect(status().isNoContent());

        String token = getAuthToken(eperson.getEmail(), password);
        String admintoken = getAuthToken(admin.getEmail(), password);

        getClient(token).perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", embargoItem1.getHandle())
                .param("filename", "Bitstream1")
            )
            .andExpect(status().isNoContent());

        getClient(admintoken).perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", embargoItem1.getHandle())
                .param("filename", "Bitstream1")
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream1)
            ));

        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", embargoItem1.getHandle())
                .param("filename", "Bitstream2")
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream2)
            ));
    }

    @Test
    public void findByHandleAndFileNameForPrivateItem() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item privateItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .makeUnDiscoverable()
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, privateItem1, is)
                .withName("Bitstream1")
                .withMimeType("text/plain")
                .build();
        }

        bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream2 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream2 = BitstreamBuilder.
                createBitstream(context, privateItem1, is)
                .withName("Bitstream2")
                .withMimeType("text/plain")
                .build();
        }


        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", privateItem1.getHandle())
                .param("filename", "Bitstream1")
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream1)
            ));

        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", privateItem1.getHandle())
                .param("filename", "Bitstream2")
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream2)
            ));
    }

    @Test
    public void findByHandleAndFileNameForPublicItemWithSameFileName() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("BitstreamName")
                .withMimeType("text/plain")
                .build();
        }

        bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream2 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream2 = BitstreamBuilder.
                createBitstream(context, publicItem1, is)
                .withName("BitstreamName")
                .withMimeType("text/plain")
                .build();
        }


        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("sequence", String.valueOf(bitstream1.getSequenceID()))
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream1)
            ));

        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("sequence", String.valueOf(bitstream2.getSequenceID()))

            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream2)
            ));
        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("filename", "BitstreamName")
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream1)
            ));
    }

    @Test
    public void findByHandleAndFileNameForPublicItemInLicenseBundle() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .build();

        Bundle license = BundleBuilder.createBundle(context, publicItem1)
            .withName(Constants.LICENSE_BUNDLE_NAME)
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, license, is)
                .withName("BitstreamName")
                .withMimeType("text/plain")
                .build();
        }

        // Anonymous users cannot access bitstreams in restricted bundles (LICENSE)
        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("sequence", String.valueOf(bitstream1.getSequenceID()))
            )
            .andExpect(status().isNoContent());

        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("filename", "BitstreamName")
            )
            .andExpect(status().isNoContent());

        // Admin users can still access bitstreams in restricted bundles
        String adminToken = getAuthToken(admin.getEmail(), password);
        getClient(adminToken).perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("sequence", String.valueOf(bitstream1.getSequenceID()))
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream1)
            ));

        getClient(adminToken).perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("filename", "BitstreamName")
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream1)
            ));
    }

    @Test
    public void findByHandleAndFileNameForPublicItemWithCorrectSequenceButWrongName() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .build();

        Bundle license = BundleBuilder.createBundle(context, publicItem1)
            .withName(Constants.LICENSE_BUNDLE_NAME)
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, license, is)
                .withName("BitstreamName")
                .withMimeType("text/plain")
                .build();
        }

        // Anonymous users cannot access bitstreams in restricted bundles (LICENSE)
        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("sequence", String.valueOf(bitstream1.getSequenceID()))
                .param("filename", "WrongBitstreamName")

            )
            .andExpect(status().isNoContent());

        // Admin users can still access bitstreams in restricted bundles
        String adminToken = getAuthToken(admin.getEmail(), password);
        getClient(adminToken).perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("sequence", String.valueOf(bitstream1.getSequenceID()))
                .param("filename", "WrongBitstreamName")

            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream1)
            ));
    }

    @Test
    public void findByHandleAndFileNameForPublicItemWithFaultyHandle() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .build();

        Bundle license = BundleBuilder.createBundle(context, publicItem1)
            .withName(Constants.LICENSE_BUNDLE_NAME)
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, license, is)
                .withName("BitstreamName")
                .withMimeType("text/plain")
                .build();
        }

        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("sequence", String.valueOf(bitstream1.getSequenceID()))
                .param("filename", "WrongBitstreamName")

            )
            .andExpect(status().isBadRequest());

        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", "123456789/999999999999")
                .param("sequence", String.valueOf(bitstream1.getSequenceID()))
                .param("filename", "WrongBitstreamName")

            )
            .andExpect(status().isUnprocessableEntity());

        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", parentCommunity.getHandle())
                .param("sequence", String.valueOf(bitstream1.getSequenceID()))
                .param("filename", "WrongBitstreamName")

            )
            .andExpect(status().isUnprocessableEntity());

        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", col1.getHandle())
                .param("sequence", String.valueOf(bitstream1.getSequenceID()))
                .param("filename", "WrongBitstreamName")

            )
            .andExpect(status().isUnprocessableEntity());

    }

    @Test
    public void findByHandleAndFileNameForPublicItemNoFileNameOrSequence() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .build();

        Bundle license = BundleBuilder.createBundle(context, publicItem1)
            .withName(Constants.LICENSE_BUNDLE_NAME)
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, license, is)
                .withName("BitstreamName")
                .withMimeType("text/plain")
                .build();
        }


        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
            )
            .andExpect(status().isBadRequest());

    }

    @Test
    public void findByHandleAndFileNameForPublicItemNoContent() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .build();

        Bundle license = BundleBuilder.createBundle(context, publicItem1)
            .withName(Constants.LICENSE_BUNDLE_NAME)
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, license, is)
                .withName("BitstreamName")
                .withMimeType("text/plain")
                .build();
        }

        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("filename", "WrongBitstreamName")

            )
            .andExpect(status().isNoContent());

        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("sequence", "999999")

            )
            .andExpect(status().isNoContent());
    }

    @Test
    public void findByHandleAndFileNameForPublicItemWithEmbargoOnFile() throws Exception {
        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2010-10-17")
            .withAuthor("Smith, Donald")
            .build();

        String bitstreamContent = "Embargoed bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder
                .createBitstream(context, publicItem1, is)
                .withName("Test Embargoed Bitstream")
                .withDescription("This bitstream is embargoed")
                .withMimeType("text/plain")
                .withEmbargoPeriod(Period.ofMonths(3))
                .build();
        }

        // Embargo on bitstream, but item is public, so has read_metadata access on bitstream
        getClient().perform(get("/api/core/bitstreams/search/byItemHandle")
                .param("handle", publicItem1.getHandle())
                .param("sequence", String.valueOf(bitstream1.getSequenceID()))

            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$",
                BitstreamMatcher.matchProperties(bitstream1)
            ));
    }

    @Test
    public void findByItemIdWithoutRequiredParameters() throws Exception {

        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
                                      .withTitle("Test")
                                      .withIssueDate("2010-10-17")
                                      .withAuthor("Smith, Donald")
                                      .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/core/bitstreams/search/byItemId")
                       .param("uuid", publicItem1.getID().toString()))
                   .andExpect(status().isBadRequest());

    }

    @Test
    public void findByItemIdWithMetadataFieldsAndValuesWithDifferentCardinality() throws Exception {

        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
                                      .withTitle("Test")
                                      .withIssueDate("2010-10-17")
                                      .withAuthor("Smith, Donald")
                                      .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/core/bitstreams/search/byItemId")
                       .param("uuid", publicItem1.getID().toString())
                       .param("name", "bundle name")
                       .param("filterMetadata", "dc.title"))
                   .andExpect(status().isBadRequest());

        getClient().perform(get("/api/core/bitstreams/search/byItemId")
                       .param("uuid", publicItem1.getID().toString())
                       .param("name", "bundle name")
                       .param("filterMetadata", "dc.title")
                       .param("filterMetadataValue", "Test", "Test 2"))
                   .andExpect(status().isBadRequest());

        getClient().perform(get("/api/core/bitstreams/search/byItemId")
                       .param("uuid", publicItem1.getID().toString())
                       .param("name", "bundle name")
                       .param("filterMetadata", "dc.title", "dc.date.issued", "dc.description")
                       .param("filterMetadataValue", "Test", "Test 2"))
                   .andExpect(status().isBadRequest());

    }

    @Test
    public void findByFakeItemId() throws Exception {

        String fakeId = "9cc8104e-5337-4305-b4ce-b578eb1b24ba";

        getClient().perform(get("/api/core/bitstreams/search/byItemId")
                       .param("uuid", fakeId)
                       .param("name", "bundle name")
                       .param("filterMetadata", "dc.title")
                       .param("filterMetadataValue", "test"))
                   .andExpect(status().isUnprocessableEntity());

    }

    @Test
    public void findByItemIdAndShowableByItemOnRestrictedItemAreForbiddenForAnonymous() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).withName("Parent Community").build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1").build();
        Group readers = GroupBuilder.createGroup(context).withName("Readers").build();
        Item restrictedItem = ItemBuilder.createItem(context, col1)
                                         .withTitle("Restricted")
                                         .withReaderGroup(readers)
                                         .build();
        BundleBuilder.createBundle(context, restrictedItem).withName("ORIGINAL").build();
        context.restoreAuthSystemState();

        for (String search : new String[] {"byItemId", "showableByItem"}) {
            getClient().perform(get("/api/core/bitstreams/search/" + search)
                           .param("uuid", restrictedItem.getID().toString())
                           .param("name", "ORIGINAL"))
                       .andExpect(status().isUnauthorized());

            getClient(getAuthToken(eperson.getEmail(), password))
                .perform(get("/api/core/bitstreams/search/" + search)
                    .param("uuid", restrictedItem.getID().toString())
                    .param("name", "ORIGINAL"))
                .andExpect(status().isForbidden());

            getClient(getAuthToken(admin.getEmail(), password))
                .perform(get("/api/core/bitstreams/search/" + search)
                    .param("uuid", restrictedItem.getID().toString())
                    .param("name", "ORIGINAL"))
                .andExpect(status().isOk());
        }
    }

    @Test
    public void findByItemIdWithNoMatchedBitstreams() throws Exception {

        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1").build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
                                      .withTitle("Test")
                                      .withIssueDate("2010-10-17")
                                      .withAuthor("Smith, Donald")
                                      .build();

        Bundle license = BundleBuilder.createBundle(context, publicItem1)
                                      .withName("LICENSE")
                                      .build();

        String bitstreamContent1 = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent1, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, license, is)
                .withName("license bitstream name")
                .withMimeType("text/plain")
                .build();
        }

        getClient().perform(get("/api/core/bitstreams/search/byItemId")
                       .param("uuid", publicItem1.getID().toString())
                       .param("name", license.getName())
                       .param("filterMetadata", "dc.title")
                       .param("filterMetadataValue", "wrong value"))
                       .andExpect(status().isOk())
                       .andExpect(jsonPath("$.page.totalElements", is(0)));

    }

    @Test
    public void findByItemIdAndBundleNameAndMetadataValue() throws Exception {

        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
                                      .withTitle("Test")
                                      .withIssueDate("2010-10-17")
                                      .withAuthor("Smith, Donald")
                                      .build();

        Bundle bundle = BundleBuilder.createBundle(context, publicItem1).withName("ORIGINAL").build();

        String bitstreamContent1 = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent1, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, bundle, is)
                .withName("this is a test")
                .withMimeType("text/plain")
                .build();
        }

        String bitstreamContent2 = "This is an original bitstream";
        Bitstream bitstream2 = null;
        try (InputStream is = toInputStream(bitstreamContent2, CharEncoding.UTF_8)) {
            bitstream2 = BitstreamBuilder.
                createBitstream(context, bundle, is)
                .withName("this is a test 2")
                .withMimeType("text/plain")
                .build();
        }

        getClient().perform(get("/api/core/bitstreams/search/byItemId")
                       .param("uuid", publicItem1.getID().toString())
                       .param("name", bundle.getName())
                       .param("filterMetadata", "dc.title")
                       .param("filterMetadataValue", "this is a test")
                       .param("projection", "full"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$.page.totalElements", is(1)))
                   .andExpect(jsonPath("$._embedded.bitstreams", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.bitstreams", contains(
                       BitstreamMatcher.matchBitstreamEntry(bitstream1)
                   )));

        getClient().perform(get("/api/core/bitstreams/search/byItemId")
                       .param("uuid", publicItem1.getID().toString())
                       .param("name", bundle.getName())
                       .param("filterMetadata", "dc.title")
                       .param("filterMetadataValue", "([a-z]+ [a-z]+ [a-z]+ [a-z]+)")
                       .param("projection", "full"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$.page.totalElements", is(1)))
                   .andExpect(jsonPath("$._embedded.bitstreams", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.bitstreams", contains(
                       BitstreamMatcher.matchBitstreamEntry(bitstream1)
                   )));

        getClient().perform(get("/api/core/bitstreams/search/byItemId")
                       .param("uuid", publicItem1.getID().toString())
                       .param("name", bundle.getName())
                       .param("filterMetadata", "dc.title")
                       .param("filterMetadataValue", "(this is a test.*)")
                       .param("projection", "full"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$.page.totalElements", is(2)))
                   .andExpect(jsonPath("$._embedded.bitstreams", hasSize(2)))
                   .andExpect(jsonPath("$._embedded.bitstreams", containsInAnyOrder(
                       BitstreamMatcher.matchBitstreamEntry(bitstream1),
                       BitstreamMatcher.matchBitstreamEntry(bitstream2)
                   )));

    }

    @Test
    public void findShowableByItemWithHideMetadata() throws Exception {

        //Turn off the authorization system, otherwise we can't make the objects
        context.turnOffAuthorisationSystem();

        //** GIVEN **
        //1. A community-collection structure with one parent community and one collection.
        parentCommunity =
            CommunityBuilder.createCommunity(context)
                            .withName("Parent Community")
                            .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity).withName("Collection 1").build();

        //2. A public item that is readable by Anonymous
        Item publicItem =
            ItemBuilder.createItem(context, col1)
                       .withTitle("Public item with hidden bitstream")
                       .withIssueDate("2017-10-17")
                       .withAuthor("Smith, Donald")
                       .build();

        // 3. Create visible bitstream in ORIGINAL bundle
        Bitstream visibleBitstream =
            BitstreamBuilder.createBitstream(context, publicItem, toInputStream("visible content", UTF_8))
                            .withName("visible-file.txt")
                            .withFormat("text/plain")
                            .build();

        // 4. Create hidden bitstream in ORIGINAL bundle with bitstream.hide = true metadata
        Bitstream hiddenBitstream =
            BitstreamBuilder.createBitstream(context, publicItem, toInputStream("hidden content", UTF_8))
                            .withName("hidden-file.txt")
                            .withMetadata("bitstream", "hide", null, null, "true")
                            .withFormat("text/plain")
                            .build();

        // 5. Create another visible bitstream with bitstream.hide = false (should be shown)
        Bitstream explicitlyVisibleBitstream =
            BitstreamBuilder.createBitstream(context, publicItem, toInputStream("explicitly visible", UTF_8))
                            .withName("explicitly-visible.txt")
                            .withMetadata("bitstream", "hide", null, null, "false")
                            .withFormat("text/plain")
                            .build();

        // 6. Create another hidden bitstream with bitstream.hide = yes (should be filtered)
        Bitstream hiddenBitstreamYes =
            BitstreamBuilder.createBitstream(context, publicItem, toInputStream("hidden yes content", UTF_8))
                            .withName("hidden-yes-file.txt")
                            .withFormat("text/plain")
                            .build();

        // Add bitstream.hide = yes metadata
        bitstreamService.addMetadata(context, hiddenBitstreamYes, "bitstream", "hide", null, null, "yes");

        context.commit();
        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);

        //** WHEN & THEN **
        // Test 1: Search for bitstreams in ORIGINAL bundle
        // Should return only visible bitstreams (visibleBitstream and explicitlyVisibleBitstream)
        // Should NOT return hidden bitstreams (hiddenBitstream and hiddenBitstreamYes)
        getClient(token).perform(
                            get("/api/core/bitstreams/search/showableByItem")
                                .param("uuid", publicItem.getID().toString())
                                .param("name", Constants.CONTENT_BUNDLE_NAME)
                        )
                        .andExpect(status().isOk())
                        .andExpect(content().contentType(contentType))
                        .andExpect(
                            jsonPath(
                                "$._embedded.bitstreams",
                                allOf(
                                    hasItem(BitstreamMatcher.matchProperties(visibleBitstream)),
                                    hasItem(BitstreamMatcher.matchProperties(explicitlyVisibleBitstream))
                                )
                            )
                        )
                        .andExpect(
                            jsonPath("$._embedded.bitstreams", hasSize(2))
                        )
                        .andExpect(
                            jsonPath(
                                "$._embedded.bitstreams",
                                not(
                                    anyOf(
                                        hasItem(BitstreamMatcher.matchProperties(hiddenBitstream)),
                                        hasItem(BitstreamMatcher.matchProperties(hiddenBitstreamYes))
                                    )
                                )
                            )
                        );
    }

    @Test
    public void findShowableByItemWithNegativeMetadataValueFilter() throws Exception {

        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
                                      .withTitle("Test")
                                      .withIssueDate("2010-10-17")
                                      .build();

        Bundle bundle = BundleBuilder.createBundle(context, publicItem1).withName("ORIGINAL").build();

        // Bitstream carrying the excluded value among several dc.type values
        Bitstream thumbnail = null;
        try (InputStream is = toInputStream("thumbnail", CharEncoding.UTF_8)) {
            thumbnail = BitstreamBuilder.createBitstream(context, bundle, is)
                .withName("thumbnail.jpg")
                .withMimeType("image/jpeg")
                .withMetadata("dc", "type", null, null, "Thumbnail")
                .withMetadata("dc", "type", null, null, "Image")
                .build();
        }

        // Bitstream without the excluded value
        Bitstream text = null;
        try (InputStream is = toInputStream("text", CharEncoding.UTF_8)) {
            text = BitstreamBuilder.createBitstream(context, bundle, is)
                .withName("article.pdf")
                .withMimeType("application/pdf")
                .withMetadata("dc", "type", null, null, "Text")
                .build();
        }

        context.restoreAuthSystemState();

        // Negative filter must exclude the multi-valued bitstream that still contains "Thumbnail"
        getClient().perform(get("/api/core/bitstreams/search/showableByItem")
                       .param("uuid", publicItem1.getID().toString())
                       .param("name", bundle.getName())
                       .param("filterMetadata", "dc.type")
                       .param("filterMetadataValue", "!Thumbnail")
                       .param("projection", "full"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$.page.totalElements", is(1)))
                   .andExpect(jsonPath("$._embedded.bitstreams", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.bitstreams", contains(
                       BitstreamMatcher.matchBitstreamEntry(text)
                   )));

        // Positive filter still matches the multi-valued bitstream
        getClient().perform(get("/api/core/bitstreams/search/showableByItem")
                       .param("uuid", publicItem1.getID().toString())
                       .param("name", bundle.getName())
                       .param("filterMetadata", "dc.type")
                       .param("filterMetadataValue", "Thumbnail")
                       .param("projection", "full"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$.page.totalElements", is(1)))
                   .andExpect(jsonPath("$._embedded.bitstreams", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.bitstreams", contains(
                       BitstreamMatcher.matchBitstreamEntry(thumbnail)
                   )));

    }

    @Test
    public void findByItemIdAndBundleName() throws Exception {

        context.turnOffAuthorisationSystem();

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();

        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();

        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        Item publicItem1 = ItemBuilder.createItem(context, col1)
                                      .withTitle("Test")
                                      .withIssueDate("2010-10-17")
                                      .withAuthor("Smith, Donald")
                                      .build();

        Bundle license = BundleBuilder.createBundle(context, publicItem1)
                                      .withName("LICENSE")
                                      .build();

        Bundle original = BundleBuilder.createBundle(context, publicItem1)
                                       .withName("ORIGINAL")
                                       .build();

        String bitstreamContent1 = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        try (InputStream is = toInputStream(bitstreamContent1, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.
                createBitstream(context, license, is)
                .withName("this is a test")
                .withMimeType("text/plain")
                .build();
        }

        String bitstreamContent2 = "This is an original bitstream";
        Bitstream bitstream2 = null;
        try (InputStream is = toInputStream(bitstreamContent2, CharEncoding.UTF_8)) {
            bitstream2 = BitstreamBuilder.
                createBitstream(context, original, is)
                .withName("original bitstream name")
                .withMimeType("text/plain")
                .build();
        }

        // Query the non-restricted ORIGINAL bundle: an anonymous client can read its bitstream, so it
        // appears in the response content. Querying the restricted LICENSE bundle would report a count
        // but omit the bitstream from _embedded (anonymous users cannot read LICENSE bitstreams). The
        // LICENSE bundle above remains as the bundle the name filter must exclude.
        getClient().perform(get("/api/core/bitstreams/search/byItemId")
                       .param("uuid", publicItem1.getID().toString())
                       .param("name", original.getName())
                       .param("projection", "full"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$.page.totalElements", is(1)))
                   .andExpect(jsonPath("$._embedded.bitstreams", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.bitstreams", contains(
                       BitstreamMatcher.matchBitstreamEntry(bitstream2)
                   )));

    }

    @Test
    public void deleteBitstreamsInBulk() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection")
            .build();
        Item publicItem1 = ItemBuilder.createItem(context, collection)
            .withTitle("Test item 1")
            .build();
        Item publicItem2 = ItemBuilder.createItem(context, collection)
            .withTitle("Test item 2")
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        Bitstream bitstream2 = null;
        Bitstream bitstream3 = null;
        Bitstream bitstream4 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 1")
                .withMimeType("text/plain")
                .build();
            bitstream2 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 2")
                .withMimeType("text/plain")
                .build();
            bitstream3 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 3")
                .withMimeType("text/plain")
                .build();
            bitstream4 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 4")
                .withMimeType("text/plain")
                .build();
        }
        context.restoreAuthSystemState();

        // Add three out of four bitstreams to the list of bitstreams to be deleted
        List<Operation> ops = new ArrayList<>();
        RemoveOperation removeOp1 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream1.getID());
        ops.add(removeOp1);
        RemoveOperation removeOp2 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream2.getID());
        ops.add(removeOp2);
        RemoveOperation removeOp3 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream3.getID());
        ops.add(removeOp3);
        String patchBody = getPatchContent(ops);
        String token = getAuthToken(admin.getEmail(), password);

        Assert.assertTrue(bitstreamExists(token, bitstream1, bitstream2, bitstream3, bitstream4));

        getClient(token).perform(patch("/api/core/bitstreams")
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isNoContent());

        // Verify that only the three bitstreams were deleted and the fourth one still exists
        Assert.assertTrue(bitstreamNotFound(token, bitstream1, bitstream2, bitstream3));
        Assert.assertTrue(bitstreamExists(token, bitstream4));
    }

    @Test
    public void deleteBitstreamsInBulk_invalidUUID() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection")
            .build();
        Item publicItem1 = ItemBuilder.createItem(context, collection)
            .withTitle("Test item 1")
            .build();
        Item publicItem2 = ItemBuilder.createItem(context, collection)
            .withTitle("Test item 2")
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        Bitstream bitstream2 = null;
        Bitstream bitstream3 = null;
        Bitstream bitstream4 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 1")
                .withMimeType("text/plain")
                .build();
            bitstream2 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 2")
                .withMimeType("text/plain")
                .build();
            bitstream3 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 3")
                .withMimeType("text/plain")
                .build();
            bitstream4 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 4")
                .withMimeType("text/plain")
                .build();
        }
        context.restoreAuthSystemState();

        // Add three out of four bitstreams to the list of bitstreams to be deleted
        // For the third bitstream, use an invalid UUID
        List<Operation> ops = new ArrayList<>();
        RemoveOperation removeOp1 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream1.getID());
        ops.add(removeOp1);
        RemoveOperation removeOp2 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream2.getID());
        ops.add(removeOp2);
        UUID randomUUID = UUID.randomUUID();
        RemoveOperation removeOp3 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + randomUUID);
        ops.add(removeOp3);
        String patchBody = getPatchContent(ops);
        String token = getAuthToken(admin.getEmail(), password);

        Assert.assertTrue(bitstreamExists(token, bitstream1, bitstream2, bitstream3, bitstream4));

        MvcResult result = getClient(token).perform(patch("/api/core/bitstreams")
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isUnprocessableEntity())
            .andReturn();

        // Verify our custom error message is returned when an invalid UUID is used
        assertEquals("Bitstream with uuid " + randomUUID + " could not be found in the repository",
            result.getResponse().getErrorMessage());

        // Verify that no bitstreams were deleted since the request was invalid
        Assert.assertTrue(bitstreamExists(token, bitstream1, bitstream2, bitstream3, bitstream4));
    }

    @Test
    public void deleteBitstreamsInBulk_invalidRequestSize() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection")
            .build();
        Item publicItem1 = ItemBuilder.createItem(context, collection)
            .withTitle("Test item 1")
            .build();
        Item publicItem2 = ItemBuilder.createItem(context, collection)
            .withTitle("Test item 2")
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        Bitstream bitstream2 = null;
        Bitstream bitstream3 = null;
        Bitstream bitstream4 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 1")
                .withMimeType("text/plain")
                .build();
            bitstream2 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 2")
                .withMimeType("text/plain")
                .build();
            bitstream3 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 3")
                .withMimeType("text/plain")
                .build();
            bitstream4 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 4")
                .withMimeType("text/plain")
                .build();
        }
        context.restoreAuthSystemState();

        // Add three out of four bitstreams to the list of bitstreams to be deleted
        // But set the rest.patch.operations.limit property to 2, so that the request is invalid
        List<Operation> ops = new ArrayList<>();
        RemoveOperation removeOp1 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream1.getID());
        ops.add(removeOp1);
        RemoveOperation removeOp2 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream2.getID());
        ops.add(removeOp2);
        RemoveOperation removeOp3 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream3.getID());
        ops.add(removeOp3);
        String patchBody = getPatchContent(ops);
        String token = getAuthToken(admin.getEmail(), password);

        Assert.assertTrue(bitstreamExists(token, bitstream1, bitstream2, bitstream3, bitstream4));
        DSpaceServicesFactory.getInstance().getConfigurationService().setProperty("rest.patch.operations.limit", 2);

        getClient(token).perform(patch("/api/core/bitstreams")
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isBadRequest());

        // Verify that no bitstreams were deleted since the request was invalid
        Assert.assertTrue(bitstreamExists(token, bitstream1, bitstream2, bitstream3, bitstream4));
    }

    @Test
    public void deleteBitstreamsInBulk_Unauthorized() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection")
            .build();
        Item publicItem1 = ItemBuilder.createItem(context, collection)
            .withTitle("Test item 1")
            .build();
        Item publicItem2 = ItemBuilder.createItem(context, collection)
            .withTitle("Test item 2")
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        Bitstream bitstream2 = null;
        Bitstream bitstream3 = null;
        Bitstream bitstream4 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 1")
                .withMimeType("text/plain")
                .build();
            bitstream2 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 2")
                .withMimeType("text/plain")
                .build();
            bitstream3 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 3")
                .withMimeType("text/plain")
                .build();
            bitstream4 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 4")
                .withMimeType("text/plain")
                .build();
        }
        context.restoreAuthSystemState();

        // Add three out of four bitstreams to the list of bitstreams to be deleted
        List<Operation> ops = new ArrayList<>();
        RemoveOperation removeOp1 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream1.getID());
        ops.add(removeOp1);
        RemoveOperation removeOp2 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream2.getID());
        ops.add(removeOp2);
        RemoveOperation removeOp3 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream3.getID());
        ops.add(removeOp3);
        String patchBody = getPatchContent(ops);
        String token = getAuthToken(admin.getEmail(), password);

        Assert.assertTrue(bitstreamExists(token, bitstream1, bitstream2, bitstream3, bitstream4));

        getClient().perform(patch("/api/core/bitstreams")
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isUnauthorized());
    }

    @Test
    public void deleteBitstreamsInBulk_Forbidden() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection")
            .build();
        Item publicItem1 = ItemBuilder.createItem(context, collection)
            .withTitle("Test item 1")
            .build();
        Item publicItem2 = ItemBuilder.createItem(context, collection)
            .withTitle("Test item 2")
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        Bitstream bitstream2 = null;
        Bitstream bitstream3 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 1")
                .withMimeType("text/plain")
                .build();
            bitstream2 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 2")
                .withMimeType("text/plain")
                .build();
            bitstream3 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 3")
                .withMimeType("text/plain")
                .build();
        }
        context.restoreAuthSystemState();

        // Add three out of four bitstreams to the list of bitstreams to be deleted
        List<Operation> ops = new ArrayList<>();
        RemoveOperation removeOp1 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream1.getID());
        ops.add(removeOp1);
        RemoveOperation removeOp2 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream2.getID());
        ops.add(removeOp2);
        RemoveOperation removeOp3 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream3.getID());
        ops.add(removeOp3);
        String patchBody = getPatchContent(ops);
        String token = getAuthToken(eperson.getEmail(), password);

        getClient(token).perform(patch("/api/core/bitstreams")
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isForbidden());
    }

    @Test
    public void deleteBitstreamsInBulk_collectionAdmin() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1")
            .build();
        Collection col2 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 2")
            .build();
        EPerson col1Admin = EPersonBuilder.createEPerson(context)
            .withEmail("col1admin@test.com")
            .withPassword(password)
            .build();
        EPerson col2Admin = EPersonBuilder.createEPerson(context)
                                          .withEmail("col2admin@test.com")
                                          .withPassword(password)
                                          .build();
        Group col1_AdminGroup = GroupBuilder.createCollectionAdminGroup(context, col1)
                .addMember(col1Admin)
                .build();
        Group col2_AdminGroup = GroupBuilder.createCollectionAdminGroup(context, col2)
                .addMember(col2Admin)
                .build();
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test item 1")
            .build();
        Item publicItem2 = ItemBuilder.createItem(context, col2)
            .withTitle("Test item 2")
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        Bitstream bitstream2 = null;
        Bitstream bitstream3 = null;
        Bitstream bitstream4 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 1")
                .withMimeType("text/plain")
                .build();
            bitstream2 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 2")
                .withMimeType("text/plain")
                .build();
            bitstream3 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 3")
                .withMimeType("text/plain")
                .build();
            bitstream4 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 4")
                .withMimeType("text/plain")
                .build();
        }
        context.restoreAuthSystemState();

        // Add three out of four bitstreams to the list of bitstreams to be deleted
        List<Operation> ops = new ArrayList<>();
        RemoveOperation removeOp1 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream1.getID());
        ops.add(removeOp1);
        RemoveOperation removeOp2 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream2.getID());
        ops.add(removeOp2);
        RemoveOperation removeOp3 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream3.getID());
        ops.add(removeOp3);
        String patchBody = getPatchContent(ops);

        String token = getAuthToken(col1Admin.getEmail(), password);
        //  Should return forbidden since one of the bitstreams does not originate form collection 1
        getClient(token).perform(patch("/api/core/bitstreams")
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isForbidden());

        // Remove the bitstream that does not originate from the collection we are administrator of, should return OK
        ops.remove(2);
        patchBody = getPatchContent(ops);
        getClient(token).perform(patch("/api/core/bitstreams")
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isNoContent());

        // Change the token to the admin of collection 2
        token = getAuthToken(col2Admin.getEmail(), password);

        // Add three out of four bitstreams to the list of bitstreams to be deleted
        ops = new ArrayList<>();
        removeOp1 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream2.getID());
        ops.add(removeOp1);
        removeOp2 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream3.getID());
        ops.add(removeOp2);
        removeOp3 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream4.getID());
        ops.add(removeOp3);
        patchBody = getPatchContent(ops);

        //  Should return forbidden since one of the bitstreams does not originate form collection 2
        getClient(token).perform(patch("/api/core/bitstreams")
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isForbidden());
        // Remove the bitstream that does not originate from the collection we are administrator of, should return OK
        ops.remove(0);
        patchBody = getPatchContent(ops);
        getClient(token).perform(patch("/api/core/bitstreams")
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isNoContent());
    }

    @Test
    public void deleteBitstreamsInBulk_communityAdmin() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 1")
            .build();
        Collection col2 = CollectionBuilder.createCollection(context, parentCommunity)
            .withName("Collection 2")
            .build();
        EPerson parentCommunityAdmin = EPersonBuilder.createEPerson(context)
                                          .withEmail("parentComAdmin@test.com")
                                          .withPassword(password)
                                          .build();
        Group parentComAdminGroup = GroupBuilder.createCommunityAdminGroup(context, parentCommunity)
                .addMember(parentCommunityAdmin)
                .build();
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test item 1")
            .build();
        Item publicItem2 = ItemBuilder.createItem(context, col2)
            .withTitle("Test item 2")
            .build();

        String bitstreamContent = "This is an archived bitstream";
        Bitstream bitstream1 = null;
        Bitstream bitstream2 = null;
        Bitstream bitstream3 = null;
        Bitstream bitstream4 = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 1")
                .withMimeType("text/plain")
                .build();
            bitstream2 = BitstreamBuilder.createBitstream(context, publicItem1, is)
                .withName("Bitstream 2")
                .withMimeType("text/plain")
                .build();
            bitstream3 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 3")
                .withMimeType("text/plain")
                .build();
            bitstream4 = BitstreamBuilder.createBitstream(context, publicItem2, is)
                .withName("Bitstream 4")
                .withMimeType("text/plain")
                .build();
        }
        context.restoreAuthSystemState();

        // Add three out of four bitstreams to the list of bitstreams to be deleted
        List<Operation> ops = new ArrayList<>();
        RemoveOperation removeOp1 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream1.getID());
        ops.add(removeOp1);
        RemoveOperation removeOp2 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream2.getID());
        ops.add(removeOp2);
        RemoveOperation removeOp3 = new RemoveOperation(OPERATION_PATH_BITSTREAM_REMOVE + bitstream3.getID());
        ops.add(removeOp3);
        String patchBody = getPatchContent(ops);

        String token = getAuthToken(parentCommunityAdmin.getEmail(), password);
        // Bitstreams originate from two different collections, but those collections live in the same community, so
        // a community admin should be able to delete them
        getClient(token).perform(patch("/api/core/bitstreams")
                .content(patchBody)
                .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
            .andExpect(status().isNoContent());
    }

    @Test
    public void findAccessStatusForBitstreamBadRequestTest() throws Exception {
        getClient().perform(get("/api/core/bitstreams/{uuid}/accessStatus", "1"))
                   .andExpect(status().isBadRequest());
    }

    @Test
    public void findAccessStatusForItemNotFoundTest() throws Exception {
        UUID fakeUUID = UUID.randomUUID();
        getClient().perform(get("/api/core/items/{uuid}/accessStatus", fakeUUID))
                   .andExpect(status().isNotFound());
    }

    @Test
    public void findAccessStatusForBitstreamTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();
        Item publicItem1 = ItemBuilder.createItem(context, col1)
                                           .withTitle("Test item 1")
                                           .build();
        String bitstreamContent = "ThisIsSomeDummyText";
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.createBitstream(context, publicItem1, is)
                                        .withName("Bitstream")
                                        .withDescription("Description")
                                        .withMimeType("text/plain")
                                        .build();
        }
        context.restoreAuthSystemState();

        // Bitstream access status should still be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/accessStatus"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", HalMatcher.matchNoEmbeds()))
            .andExpect(jsonPath("$.status", notNullValue()))
            .andExpect(jsonPath("$.embargoDate", nullValue()));
    }

    @Test
    public void findAccessStatusWithEmbargoDateForBitstreamTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Collection col1 = CollectionBuilder.createCollection(context, parentCommunity)
                                           .withName("Collection 1")
                                           .build();
        Item publicItem1 = ItemBuilder.createItem(context, col1)
                                           .withTitle("Test item 1")
                                           .build();
        String bitstreamContent = "ThisIsSomeDummyText";
        Bitstream bitstream = null;
        try (InputStream is = toInputStream(bitstreamContent, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.createBitstream(context, publicItem1, is)
                                        .withName("Bitstream")
                                        .withDescription("Description")
                                        .withMimeType("text/plain")
                                        .withEmbargoPeriod(Period.ofMonths(6))
                                        .build();
        }
        context.restoreAuthSystemState();

        // Bitstream access status should still be accessible by anonymous request
        getClient().perform(get("/api/core/bitstreams/" + bitstream.getID() + "/accessStatus"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", HalMatcher.matchNoEmbeds()))
            .andExpect(jsonPath("$.status", notNullValue()))
            .andExpect(jsonPath("$.embargoDate", notNullValue()));
    }

    @Test
    public void replaceBitstreamsTest() throws Exception {
        // We turn off the authorization system in order to create the structure as defined below
        context.turnOffAuthorisationSystem();
        configurationService.setProperty("replace-bitstream.enabled", true);

        //** GIVEN **
        //1. A community-collection structure with one parent community with sub-community and one collection.
        parentCommunity = CommunityBuilder.createCommunity(context)
            .withName("Parent Community")
            .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
            .withName("Sub Community")
            .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
            .withTitle("Test")
            .withIssueDate("2022-02-10")
            .withAuthor("Jens, Vannerum")
            .withSubject("ExtraEntry")
            .build();

        String bitstreamContent1 = "ThisIsSomeDummyText1";
        String bitstreamContent2 = "ThisIsSomeDummyText2";
        String bitstreamContent3 = "ThisIsSomeDummyText3";
        // Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is1 = toInputStream(bitstreamContent1, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, publicItem1, is1)
                .withName("Bitstream1")
                .withDescription("description1")
                .withMimeType("text/plain")
                .build();
        }

        // Add another bitstream to an item
        Bitstream bitstream2;
        try (InputStream is2 = toInputStream(bitstreamContent2, CharEncoding.UTF_8)) {
            bitstream2 = BitstreamBuilder.
                createBitstream(context, publicItem1, is2)
                .withName("Bitstream2")
                .withDescription("description2")
                .withMimeType("text/plain")
                .withEmbargoPeriod(Period.ofWeeks(2))
                .build();
        }

        List<ResourcePolicy> bitstream2ResourcePolicys = resourcePolicyService.find(context, bitstream2);
        ResourcePolicy bitstream2RP = bitstream2ResourcePolicys.get(0);
        bitstream2RP.setRpName("embargo");
        bitstream2RP.setStartDate(new DCDate(bitstream2RP.getStartDate().atStartOfDay(ZoneOffset.UTC)).toDate()
                .toLocalDate());
        resourcePolicyService.update(context, bitstream2RP);

        // Add another bitstream to an item
        Bitstream bitstream3 = null;
        try (InputStream is3 = toInputStream(bitstreamContent3, CharEncoding.UTF_8)) {
            bitstream3 = BitstreamBuilder.
                createBitstream(context, publicItem1, is3)
                .withName("Bitstream3")
                .withDescription("description3")
                .withMimeType("text/plain")
                .build();
        }

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);
        String input = "Hello, World!";
        MockMultipartFile newFile =
            new MockMultipartFile("file", "hello.txt",
                org.springframework.http.MediaType.TEXT_PLAIN_VALUE, input.getBytes());
        AtomicReference<String> dateRef = new AtomicReference<>();
        AtomicReference<UUID> idRefNoEmbeds = new AtomicReference<>();
        getClient(token)
            .perform(MockMvcRequestBuilders
                .multipart("/api/core/bitstreams/{id}/content", bitstream2.getID())
                .file(newFile)
                .with(request -> {
                    request.setMethod("PUT");
                    return request;
                }))
            .andExpect(status().isCreated())
            .andDo(result -> idRefNoEmbeds
                .set(UUID.fromString(read(result.getResponse().getContentAsString(), "$.id"))));

        // Bitstreams in the bundle
        getClient(token)
            .perform(get("/api/core/bundles/{id}/bitstreams",
                publicItem1.getBundles(Constants.CONTENT_BUNDLE_NAME).get(0).getID())
                .param("projection", "full"))
            .andExpect(status().isOk())
            // Should be only 3 bitstreams in the bundle
            .andExpect(jsonPath("$._embedded.bitstreams", Matchers.hasSize(3)))
            // Make sure the old bitstream is not in the bundle anymore
            .andExpect(jsonPath("$._embedded.bitstreams", Matchers.not(contains(
                BitstreamMatcher.matchBitstreamEntry(bitstream2)
            ))));

        getClient(token)
            .perform(get("/api/core/bitstreams/" + idRefNoEmbeds.get().toString()))
            .andExpect(status().isOk()) // Does the new bitstream contain the old one's metadata
            .andExpect(jsonPath("$.metadata",
                matchMetadata("dc.description", bitstream2.getDescription())))
            .andExpect(jsonPath("$.metadata",
                matchMetadata("dc.title", newFile.getOriginalFilename())))
            .andExpect(jsonPath("$.metadata.['dc.title']", hasSize(1))); // The title should be replaced

        getClient(token)
            .perform(get("/api/core/bitstreams/" + idRefNoEmbeds.get().toString() + "/content"))
            // Return the new file's content, is it the new file's content we created?
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", Matchers.is(input)));


        getClient(token)
            .perform(get("/api/authz/resourcepolicies/search/resource")
                .param("uuid", idRefNoEmbeds.get().toString()))
            .andDo(result -> dateRef
                .set(read(result.getResponse().getContentAsString(), "$._embedded.resourcepolicies[0].startDate")))
            .andExpect(status().isOk()) // Check if the resourcePolicy got copied correctly
            .andExpect(jsonPath("$._embedded.resourcepolicies[0].name",
                Matchers.is(bitstream2RP.getRpName())))
            .andExpect(jsonPath("$._embedded.resourcepolicies[0].policyType",
                Matchers.is(bitstream2RP.getRpType())))
            .andExpect(jsonPath("$._embedded.resourcepolicies[0].description",
                Matchers.is(bitstream2RP.getRpDescription())));

        // Get the date's from their source
        //  rpDateToFormat is the startdate from our local bitstream RP
        //  restDateToFormat is the startdate we're getting returned in our rest body
        Date rpDateToFormat = Date.from(new DCDate(bitstream2RP
                .getStartDate().atStartOfDay(ZoneOffset.UTC)).toDate().toInstant());
        Date restDateToFormat = Date.from(new DCDate(dateRef.get()).toDate().toInstant());

        // Format the dates to compare them accordingly
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        String local = sdf.format(rpDateToFormat);
        String rest = sdf.format(restDateToFormat);
        Assert.assertEquals(local, rest);
    }

    @Test
    public void replaceBitstreamNotFoundTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity).build();
        Item item = ItemBuilder.createItem(context, collection)
            .withTitle("TestItem")
            .build();
        Bitstream bitstream;
        try (InputStream is = toInputStream("TestContent", CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, item, is)
                .withName("TestBitstream")
                .build();
        }
        bitstreamService.delete(context, bitstream);
        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);
        String input = "Hello, World!";
        MockMultipartFile newFile =
            new MockMultipartFile("file", "hello.txt",
                org.springframework.http.MediaType.TEXT_PLAIN_VALUE, input.getBytes());
        getClient(token)
            .perform(MockMvcRequestBuilders
                .multipart("/api/core/bitstreams/{id}/content", bitstream.getID())
                .file(newFile)
                .with(request -> {
                    request.setMethod("PUT");
                    return request;
                }))
            .andExpect(status().isNotFound());
    }

    @Test
    public void replaceBitstreamUnauthorizedTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity).build();
        Item item = ItemBuilder.createItem(context, collection)
            .withTitle("TestItem")
            .build();
        Bitstream bitstream;
        try (InputStream is = toInputStream("TestContent", CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, item, is)
                .withName("TestBitstream")
                .build();
        }
        context.restoreAuthSystemState();

        String input = "Hello, World!";
        MockMultipartFile newFile =
            new MockMultipartFile("file", "hello.txt",
                org.springframework.http.MediaType.TEXT_PLAIN_VALUE, input.getBytes());
        getClient()
            .perform(MockMvcRequestBuilders
                .multipart("/api/core/bitstreams/{id}/content", bitstream.getID())
                .file(newFile)
                .with(request -> {
                    request.setMethod("PUT");
                    return request;
                }))
            .andExpect(status().isUnauthorized());
    }

    @Test
    public void replaceBitstreamForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity).build();
        Item item = ItemBuilder.createItem(context, collection)
            .withTitle("TestItem")
            .build();
        Bitstream bitstream;
        try (InputStream is = toInputStream("TestContent", CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, item, is)
                .withName("TestBitstream")
                .build();
        }
        context.restoreAuthSystemState();

        String token = getAuthToken(eperson.getEmail(), password);
        String input = "Hello, World!";
        MockMultipartFile newFile =
            new MockMultipartFile("file", "hello.txt",
                org.springframework.http.MediaType.TEXT_PLAIN_VALUE, input.getBytes());
        getClient(token)
            .perform(MockMvcRequestBuilders
                .multipart("/api/core/bitstreams/{id}/content", bitstream.getID())
                .file(newFile)
                .with(request -> {
                    request.setMethod("PUT");
                    return request;
                }))
            .andExpect(status().isForbidden());
    }

    @Test
    public void replaceBitstreamNotInBundleTest() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity).build();
        Item item = ItemBuilder.createItem(context, collection)
            .withTitle("TestItem")
            .build();
        Bitstream bitstream;
        try (InputStream is = toInputStream("TestContent", CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                createBitstream(context, item, is)
                .withName("TestBitstream")
                .build();
        }
        bundleService.removeBitstream(context, bitstream.getBundles().get(0), bitstream);
        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);
        String input = "Hello, World!";
        MockMultipartFile newFile =
            new MockMultipartFile("file", "hello.txt",
                org.springframework.http.MediaType.TEXT_PLAIN_VALUE, input.getBytes());
        getClient(token)
            .perform(MockMvcRequestBuilders
                .multipart("/api/core/bitstreams/{id}/content", bitstream.getID())
                .file(newFile)
                .with(request -> {
                    request.setMethod("PUT");
                    return request;
                }))
            .andExpect(status().isNotFound());
    }

    @Test
    public void replaceBitstreamWithNameParamTest() throws Exception {
        configurationService.setProperty("replace-bitstream.enabled", true);
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity).build();
        Item item = ItemBuilder.createItem(context, collection)
            .withTitle("Test")
            .build();
        Bitstream bitstream1;
        Bitstream bitstream2;
        try (InputStream is = toInputStream("TestContent1", CharEncoding.UTF_8)) {
            bitstream1 = BitstreamBuilder.createBitstream(context, item, is)
                .withName("OldBitstream1.txt")
                .build();
        }
        try (InputStream is = toInputStream("TestContent2", CharEncoding.UTF_8)) {
            bitstream2 = BitstreamBuilder.createBitstream(context, item, is)
                .withName("OldBitstream2.txt")
                .build();
        }
        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);
        String input = "Hello, World!";
        MockMultipartFile newFile =
            new MockMultipartFile("file", "new.txt",
                org.springframework.http.MediaType.TEXT_PLAIN_VALUE, input.getBytes());
        // Specify param to keep OLD name
        AtomicReference<UUID> idRefNoEmbeds1 = new AtomicReference<>();
        getClient(token)
            .perform(MockMvcRequestBuilders
                .multipart("/api/core/bitstreams/{id}/content", bitstream1.getID())
                .file(newFile)
                .param("replaceName", "false")
                .with(request -> {
                    request.setMethod("PUT");
                    return request;
                }))
            .andExpect(status().isCreated())
            .andDo(result -> idRefNoEmbeds1
                .set(UUID.fromString(read(result.getResponse().getContentAsString(), "$.id"))));;
        getClient(token)
            .perform(get("/api/core/bitstreams/" + idRefNoEmbeds1.get().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.metadata",
                matchMetadata("dc.title", bitstream1.getName())))
            .andExpect(jsonPath("$.metadata.['dc.title']", hasSize(1)));

        // Specify param to keep NEW name
        AtomicReference<UUID> idRefNoEmbeds2 = new AtomicReference<>();
        getClient(token)
            .perform(MockMvcRequestBuilders
                .multipart("/api/core/bitstreams/{id}/content", bitstream2.getID())
                .file(newFile)
                .param("replaceName", "true")
                .with(request -> {
                    request.setMethod("PUT");
                    return request;
                }))
            .andExpect(status().isCreated())
            .andDo(result -> idRefNoEmbeds2
                .set(UUID.fromString(read(result.getResponse().getContentAsString(), "$.id"))));
        getClient(token)
            .perform(get("/api/core/bitstreams/" + idRefNoEmbeds2.get().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.metadata",
                matchMetadata("dc.title", newFile.getOriginalFilename())))
            .andExpect(jsonPath("$.metadata.['dc.title']", hasSize(1)));
    }

    @Test
    public void replaceBitstreamsTestWhenFeatureDisabled() throws Exception {
        context.turnOffAuthorisationSystem();
        // Set the replace feature to false to test the failure case
        configurationService.setProperty("replace-bitstream.enabled", false);

        parentCommunity = CommunityBuilder.createCommunity(context)
                                          .withName("Parent Community")
                                          .build();
        Community child1 = CommunityBuilder.createSubCommunity(context, parentCommunity)
                                           .withName("Sub Community")
                                           .build();
        Collection col1 = CollectionBuilder.createCollection(context, child1).withName("Collection 1").build();

        //2. One public items that is readable by Anonymous
        Item publicItem1 = ItemBuilder.createItem(context, col1)
                                      .withTitle("Test")
                                      .withIssueDate("2022-02-10")
                                      .withAuthor("Jens, Vannerum")
                                      .withSubject("ExtraEntry")
                                      .build();

        String bitstreamContent1 = "ThisIsSomeDummyText1";
        // Add a bitstream to an item
        Bitstream bitstream = null;
        try (InputStream is1 = toInputStream(bitstreamContent1, CharEncoding.UTF_8)) {
            bitstream = BitstreamBuilder.
                    createBitstream(context, publicItem1, is1)
                    .withName("Bitstream1")
                    .withDescription("description1")
                    .withMimeType("text/plain")
                    .build();
        }

        context.restoreAuthSystemState();

        String token = getAuthToken(admin.getEmail(), password);
        String input = "Hello, World!";
        MockMultipartFile newFile =
                new MockMultipartFile("file", "hello.txt",
                        org.springframework.http.MediaType.TEXT_PLAIN_VALUE, input.getBytes());

        // Attempt to replace the bitstream when the feature is disabled
        // This should fail with a 400 Bad Request because IllegalStateException is thrown
        getClient(token)
                .perform(MockMvcRequestBuilders
                        .multipart("/api/core/bitstreams/{id}/content", bitstream.getID())
                        .file(newFile)
                        .with(request -> {
                            request.setMethod("PUT");
                            return request;
                        }))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void replaceBitstreamAndDerivedThumbnailTest() throws Exception {
        context.turnOffAuthorisationSystem();
        configurationService.setProperty("replace-bitstream.enabled", true);
        parentCommunity = CommunityBuilder.createCommunity(context).build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity).build();
        Item item = ItemBuilder.createItem(context, collection)
                        .withTitle("TestItem")
                        .build();
        Bitstream bitstream;
        try (InputStream is = new FileInputStream(testProps.getProperty("test.bitstream"))) {
            bitstream = BitstreamBuilder.createBitstream(context, item, is)
                            .withName("test1.pdf")
                            .withDescription("description")
                            .withMimeType("application/pdf")
                            .build();
        }
        assertEquals(0, runDSpaceScript("filter-media", "-i", item.getHandle(), "-f"));
        item = context.reloadEntity(item);
        context.restoreAuthSystemState();

        assertTrue(item.getBundles("TEXT").stream().anyMatch(bundle -> !bundle.getBitstreams().isEmpty()));
        assertTrue(item.getBundles("THUMBNAIL").stream().anyMatch(bundle -> !bundle.getBitstreams().isEmpty()));

        MockMultipartFile newFile =
            new MockMultipartFile("file", "test2.pdf",
                org.springframework.http.MediaType.APPLICATION_PDF_VALUE,
                new FileInputStream(testProps.getProperty("test.bitstream")));
        String token = getAuthToken(admin.getEmail(), password);
        getClient(token)
            .perform(MockMvcRequestBuilders
                         .multipart("/api/core/bitstreams/{id}/content", bitstream.getID())
                         .file(newFile)
                         .with(request -> {
                             request.setMethod("PUT");
                             return request;
                         }))
            .andExpect(status().isCreated());

        item = context.reloadEntity(item);
        assertFalse(item.getBundles("TEXT").stream().anyMatch(bundle -> !bundle.getBitstreams().isEmpty()));
        assertFalse(item.getBundles("THUMBNAIL").stream().anyMatch(bundle -> !bundle.getBitstreams().isEmpty()));

        runDSpaceScript("filter-media", "-i", item.getHandle());

        item = context.reloadEntity(item);
        assertTrue(item.getBundles("TEXT").stream().anyMatch(bundle -> !bundle.getBitstreams().isEmpty()));
        assertTrue(item.getBundles("THUMBNAIL").stream().anyMatch(bundle -> !bundle.getBitstreams().isEmpty()));
    }

    public boolean bitstreamExists(String token, Bitstream... bitstreams) throws Exception {
        for (Bitstream bitstream : bitstreams) {
            if (getClient(token).perform(get("/api/core/bitstreams/" + bitstream.getID()))
                .andReturn().getResponse().getStatus() != SC_OK) {
                return false;
            }
        }
        return true;
    }

    public boolean bitstreamNotFound(String token, Bitstream... bitstreams) throws Exception {
        for (Bitstream bitstream : bitstreams) {
            if (getClient(token).perform(get("/api/core/bitstreams/" + bitstream.getID()))
                .andReturn().getResponse().getStatus() != SC_NOT_FOUND) {
                return false;
            }
        }
        return true;
    }

}
