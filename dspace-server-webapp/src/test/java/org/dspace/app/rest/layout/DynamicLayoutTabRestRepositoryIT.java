/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.layout;

import static com.jayway.jsonpath.JsonPath.read;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.hasJsonPath;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.hasNoJsonPath;
import static org.dspace.app.rest.matcher.DynamicLayoutBoxMatcher.matchBox;
import static org.dspace.app.rest.matcher.DynamicLayoutTabMatcher.matchRest;
import static org.dspace.app.rest.matcher.DynamicLayoutTabMatcher.matchTab;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.core.MediaType;
import org.dspace.app.rest.matcher.DynamicLayoutTabMatcher;
import org.dspace.app.rest.model.DynamicLayoutBoxRest;
import org.dspace.app.rest.model.DynamicLayoutMetadataConfigurationRest;
import org.dspace.app.rest.model.DynamicLayoutTabRest;
import org.dspace.app.rest.model.patch.Operation;
import org.dspace.app.rest.model.patch.ReplaceOperation;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.builder.BitstreamBuilder;
import org.dspace.builder.BundleBuilder;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.CrisMetricsBuilder;
import org.dspace.builder.DynamicLayoutBoxBuilder;
import org.dspace.builder.DynamicLayoutFieldBuilder;
import org.dspace.builder.DynamicLayoutMetric2BoxBuilder;
import org.dspace.builder.DynamicLayoutTabBuilder;
import org.dspace.builder.EPersonBuilder;
import org.dspace.builder.EntityTypeBuilder;
import org.dspace.builder.GroupBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.Bundle;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.EntityType;
import org.dspace.content.Item;
import org.dspace.content.MetadataField;
import org.dspace.content.MetadataSchema;
import org.dspace.content.MetadataSchemaEnum;
import org.dspace.content.authority.service.ChoiceAuthorityService;
import org.dspace.content.authority.service.MetadataAuthorityService;
import org.dspace.content.service.BitstreamService;
import org.dspace.content.service.EntityTypeService;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.MetadataFieldService;
import org.dspace.content.service.MetadataSchemaService;
import org.dspace.content.service.RelationshipService;
import org.dspace.core.service.PluginService;
import org.dspace.eperson.EPerson;
import org.dspace.eperson.Group;
import org.dspace.eperson.service.GroupService;
import org.dspace.layout.DynamicLayoutBox;
import org.dspace.layout.DynamicLayoutBoxTypes;
import org.dspace.layout.DynamicLayoutCell;
import org.dspace.layout.DynamicLayoutField;
import org.dspace.layout.DynamicLayoutFieldBitstream;
import org.dspace.layout.DynamicLayoutRow;
import org.dspace.layout.DynamicLayoutTab;
import org.dspace.layout.LayoutSecurity;
import org.dspace.layout.service.DynamicLayoutTabService;
import org.dspace.services.ConfigurationService;
import org.hamcrest.Matchers;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;

/**
 * This test class verify the REST Services for the Layout Tabs functionality (endpoint /api/layout/tabs)
 *
 * @author Danilo Di Nuzzo (danilo.dinuzzo at 4science.it)
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 *
 */
public class DynamicLayoutTabRestRepositoryIT extends AbstractControllerIntegrationTest {

    private static final String BASE_TEST_DIR = "./target/testing/dspace/assetstore/layout/";

    @Autowired
    private ItemService itemService;

    @Autowired
    private MetadataSchemaService mdss;

    @Autowired
    private MetadataFieldService mfss;

    @Autowired
    private DynamicLayoutTabService dynamicLayoutTabService;

    @Autowired
    private BitstreamService bitstreamService;

    @Autowired
    protected EntityTypeService entityTypeService;

    @Autowired
    protected RelationshipService relationshipService;

    @Autowired
    protected GroupService groupService;

    @Autowired
    private ConfigurationService configurationService;

    @Autowired
    private PluginService pluginService;

    @Autowired
    private ChoiceAuthorityService choiceAuthorityService;

    @Autowired
    private MetadataAuthorityService metadataAuthorityService;

    private final String METADATASECURITY_URL = "http://localhost:8080/api/core/metadatafield/";

    @Value("classpath:org/dspace/app/rest/simple-article.pdf")
    private Resource simpleArticle;

    /**
     * Test for endpoint /api/layout/tabs/<ID_TAB>.
     * @throws Exception
     */
    @Test
    public void testFindOne() throws Exception {
        context.turnOffAuthorisationSystem();

        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();

        MetadataSchema schema = mdss.find(context, "dc");
        MetadataField isbn = mfss.findByElement(context, schema, "identifier", "isbn");
        MetadataField uri = mfss.findByElement(context, schema, "identifier", "uri");
        MetadataField lastName = mfss.findByElement(context, schema, "familyName", null);
        MetadataField givenName = mfss.findByElement(context, schema, "givenName", null);

        DynamicLayoutBox boxOne = DynamicLayoutBoxBuilder.createBuilder(context, eType, false, false)
                                                   .withHeader("First New Box Header")
                                                   .withSecurity(LayoutSecurity.PUBLIC)
                                                   .withShortname("Shortname for new first box")
                                                   .withStyle("STYLE")
                                                   .build();

        DynamicLayoutBox boxTwo = DynamicLayoutBoxBuilder.createBuilder(context, eType, false, false)
                .withHeader("Second New Box Header")
                .withSecurity(LayoutSecurity.PUBLIC)
                .withShortname("Shortname for new second box")
                .withStyle("STYLE")
                .withType(DynamicLayoutBoxTypes.METADATA.name())
                .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, lastName, 0, 1)
                              .withLabel("LAST NAME")
                              .withRendering("TEXT")
                              .withBox(boxTwo)
                              .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, givenName, 0, 1)
            .withLabel("GIVEN NAME")
            .withRendering("TEXT")
            .withBox(boxTwo)
            .build();

        DynamicLayoutBox boxThree = DynamicLayoutBoxBuilder.createBuilder(context, eType, false, false)
                .withHeader("Third New Box Header - priority 0")
                .withSecurity(LayoutSecurity.PUBLIC)
                .withShortname("orgUnits")
                .withStyle("STYLE")
                .addMetadataSecurityField(isbn)
                .withType(DynamicLayoutBoxTypes.RELATION.name())
                .build();

        DynamicLayoutBox boxFour = DynamicLayoutBoxBuilder.createBuilder(context, eType, false, false)
                                                          .withHeader("Fourth New Box Header - priority 1")
                                                          .withSecurity(LayoutSecurity.PUBLIC)
                                                          .withShortname("Shortname 4")
                                                          .withStyle("STYLE")
                                                          .withType(DynamicLayoutBoxTypes.METRICS.name())
                                                          .withMaxColumns(2)
                                                          .build();

        DynamicLayoutBox boxFive = DynamicLayoutBoxBuilder.createBuilder(context, eType, false, false)
                .withHeader("Fifth New Box Header - priority 2")
                .withSecurity(LayoutSecurity.PUBLIC)
                .withShortname("Shortname 5")
                .withStyle("STYLE")
                .addMetadataSecurityField(isbn)
                .addMetadataSecurityField(uri)
                .build();

        DynamicLayoutBox boxSix = DynamicLayoutBoxBuilder.createBuilder(context, eType, false, false)
                .withHeader("Sixth New Box Header - priority 2")
                .withSecurity(LayoutSecurity.PUBLIC)
                .withShortname("Shortname 6")
                .withStyle("STYLE")
                .addMetadataSecurityField(uri)
                .build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
                                                .withShortName("Another New Tab shortname")
                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                .withHeader("New Tab header")
                                                .withLeading(true)
                                                .addBoxIntoNewRow(boxOne)
                                                .addBoxIntoNewRow(boxTwo, "rowTwoStyle", "cellOfRowTwoStyle")
                                                .addBoxIntoLastRow(boxThree, "style")
                                                .addBoxIntoLastCell(boxFour)
                                                .addBoxIntoNewRow(boxFive)
                                                .addBoxIntoLastCell(boxSix)
                                                .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/" + tab.getID()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.id", is(tab.getID())))
            .andExpect(jsonPath("$.shortname", is("Another New Tab shortname")))
            .andExpect(jsonPath("$.header", is("New Tab header")))
            .andExpect(jsonPath("$.leading", is(true)))
            .andExpect(jsonPath("$.security", is(LayoutSecurity.PUBLIC.getValue())))
            .andExpect(jsonPath("$.rows", hasSize(3)))
            .andExpect(jsonPath("$.rows[0].style").doesNotExist())
            .andExpect(jsonPath("$.rows[0].cells", hasSize(1)))
            .andExpect(jsonPath("$.rows[0].cells[0].style").doesNotExist())
            .andExpect(jsonPath("$.rows[0].cells[0].boxes", contains(matchBox(boxOne))))
            .andExpect(jsonPath("$.rows[1].style", is("rowTwoStyle")))
            .andExpect(jsonPath("$.rows[1].cells", hasSize(2)))
            .andExpect(jsonPath("$.rows[1].cells[0].style", is("cellOfRowTwoStyle")))
            .andExpect(jsonPath("$.rows[1].cells[0].boxes", contains(matchBox(boxTwo))))
            .andExpect(jsonPath("$.rows[1].cells[1].style", is("style")))
            .andExpect(jsonPath("$.rows[1].cells[1].boxes", contains(matchBox(boxThree), matchBox(boxFour))))
            .andExpect(jsonPath("$.rows[2].style").doesNotExist())
            .andExpect(jsonPath("$.rows[2].cells", hasSize(1)))
            .andExpect(jsonPath("$.rows[2].cells[0].style").doesNotExist())
            .andExpect(jsonPath("$.rows[2].cells[0].boxes", contains(matchBox(boxFive), matchBox(boxSix))));
    }

    /**
     * Test for endpoint /api/layout/tabs/<ID_TAB>/securitymetadata.
     * It returns all the metadatafields that define the security.
     * This endpoint is reseved for the admin user
     * @throws Exception
     */
    @Test
    public void getTabMetadatasecurity() throws Exception {
        context.turnOffAuthorisationSystem();
        // get metadata field
        MetadataSchema schema = mdss.find(context, "dc");
        MetadataField isbn = mfss.findByElement(context, schema, "identifier", "isbn");
        MetadataField uri = mfss.findByElement(context, schema, "identifier", "uri");
        MetadataField abs = mfss.findByElement(context, schema, "description", "abstract");
        MetadataField provenance = mfss.findByElement(context, schema, "description", "provenance");
        MetadataField sponsorship = mfss.findByElement(context, schema, "description", "sponsorship");
        MetadataField extent = mfss.findByElement(context, schema, "format", "extent");
        // Create entity type Publication
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        // Create tabs
        DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("New Tab 1")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addMetadatasecurity(isbn)
            .addMetadatasecurity(uri)
            .build();
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("New Tab 2")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addMetadatasecurity(abs)
            .addMetadatasecurity(provenance)
            .addMetadatasecurity(sponsorship)
            .build();
        DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("New Tab 3")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addMetadatasecurity(extent)
            .build();
        context.restoreAuthSystemState();
        // Test without authentication
        getClient().perform(get("/api/layout/tabs/" + tab.getID() + "/securitymetadata"))
            .andExpect(status().isUnauthorized()); // 401 Unauthorized;
        // Test with non admin user
        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(get("/api/layout/tabs/" + tab.getID() + "/securitymetadata"))
            .andExpect(status().isForbidden()); // 403 - user haven't sufficient permission
        // Test with admin user
        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tab.getID() + "/securitymetadata"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$._embedded.securitymetadata", Matchers.not(Matchers.empty())))
            .andExpect(jsonPath("$.page.totalElements", Matchers.is(3)));
    }

    @Test
    public void addSecurityMetadataTest() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create entity type Publication
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        // Create tab
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
                            .withShortName("New Tab")
                            .withSecurity(LayoutSecurity.PUBLIC)
                            .build();

        // get metadata field isbn
        MetadataSchema schema = mdss.find(context, "dc");
        MetadataField isbn = mfss.findByElement(context, schema, "identifier", "isbn");

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tab.getID() + "/securitymetadata"))
                             .andExpect(status().isOk())
                             .andExpect(content().contentType(contentType))
                             .andExpect(jsonPath("$._embedded.securitymetadata", Matchers.is(Matchers.empty())))
                             .andExpect(jsonPath("$.page.totalElements", Matchers.is(0)));

        getClient(tokenAdmin).perform(post("/api/layout/tabs/" + tab.getID() + "/securitymetadata")
                            .contentType(org.springframework.http.MediaType.parseMediaType
                                    (org.springframework.data.rest.webmvc.RestMediaTypes
                                         .TEXT_URI_LIST_VALUE))
                            .content(METADATASECURITY_URL + isbn.getID())
                            ).andExpect(status().isNoContent());

        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tab.getID() + "/securitymetadata"))
                             .andExpect(status().isOk())
                             .andExpect(content().contentType(contentType))
                             // Expect a not empty collection in $._embedded.securitymetadata because
                             // the previous POST invocation add the ISBN element
                             .andExpect(jsonPath("$._embedded.securitymetadata", Matchers.not(Matchers.empty())))
                             .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)));
    }

    @Test
    public void addSecurityMetadataUnauthorizedTest() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create entity type Publication
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        // Create tab
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
                            .withShortName("New Tab")
                            .withSecurity(LayoutSecurity.PUBLIC)
                            .build();

        // get metadata field isbn
        MetadataSchema schema = mdss.find(context, "dc");
        MetadataField isbn = mfss.findByElement(context, schema, "identifier", "isbn");

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tab.getID() + "/securitymetadata"))
                .andExpect(status().isOk()).andExpect(content().contentType(contentType))
                .andExpect(jsonPath("$._embedded.securitymetadata", Matchers.is(Matchers.empty())))
                .andExpect(jsonPath("$.page.totalElements", Matchers.is(0)));

        getClient().perform(post("/api/layout/tabs/" + tab.getID() + "/securitymetadata")
                    .contentType(org.springframework.http.MediaType.parseMediaType
                            (org.springframework.data.rest.webmvc.RestMediaTypes
                                 .TEXT_URI_LIST_VALUE))
                    .content(METADATASECURITY_URL + isbn.getID())
                    ).andExpect(status().isUnauthorized());

        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tab.getID() + "/securitymetadata"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType))
                .andExpect(jsonPath("$._embedded.securitymetadata", Matchers.is(Matchers.empty())))
                .andExpect(jsonPath("$.page.totalElements", Matchers.is(0)));
    }

    @Test
    public void addSecurityMetadataisForbiddenTest() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create entity type Publication
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        // Create tab
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
                            .withShortName("New Tab")
                            .withSecurity(LayoutSecurity.PUBLIC)
                            .build();

        // get metadata field isbn
        MetadataSchema schema = mdss.find(context, "dc");
        MetadataField isbn = mfss.findByElement(context, schema, "identifier", "isbn");

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tab.getID() + "/securitymetadata"))
                .andExpect(status().isOk()).andExpect(content().contentType(contentType))
                .andExpect(jsonPath("$._embedded.securitymetadata", Matchers.is(Matchers.empty())))
                .andExpect(jsonPath("$.page.totalElements", Matchers.is(0)));

        String tokenEperson = getAuthToken(eperson.getEmail(), password);
        getClient(tokenEperson).perform(post("/api/layout/tabs/" + tab.getID() + "/securitymetadata")
                                .contentType(org.springframework.http.MediaType.parseMediaType
                                        (org.springframework.data.rest.webmvc.RestMediaTypes
                                             .TEXT_URI_LIST_VALUE))
                                .content(METADATASECURITY_URL + isbn.getID()))
                               .andExpect(status().isForbidden());

        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tab.getID() + "/securitymetadata"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType))
                .andExpect(jsonPath("$._embedded.securitymetadata", Matchers.is(Matchers.empty())))
                .andExpect(jsonPath("$.page.totalElements", Matchers.is(0)));
    }

    @Test
    public void addSecurityMetadataisNotFoundTabTest() throws Exception {
        context.turnOffAuthorisationSystem();
        // get metadata field isbn
        MetadataSchema schema = mdss.find(context, "dc");
        MetadataField isbn = mfss.findByElement(context, schema, "identifier", "isbn");
        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(post("/api/layout/tabs/" + Integer.MAX_VALUE + "/securitymetadata")
                .contentType(org.springframework.http.MediaType.parseMediaType
                        (org.springframework.data.rest.webmvc.RestMediaTypes
                             .TEXT_URI_LIST_VALUE))
                .content(METADATASECURITY_URL + isbn.getID()))
                             .andExpect(status().isNotFound());
    }

    @Test
    public void addSecurityMetadataMissingMetadataTest() throws Exception {
       context.turnOffAuthorisationSystem();
       // Create entity type Publication
       EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
       // Create tab
       DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
                           .withShortName("New Tab")
                           .withSecurity(LayoutSecurity.PUBLIC)
                           .build();

       context.restoreAuthSystemState();

       String tokenAdmin = getAuthToken(admin.getEmail(), password);
       getClient(tokenAdmin).perform(
               post("/api/layout/tabs/" + tab.getID() + "/securitymetadata")
               .contentType(org.springframework.http.MediaType.parseMediaType
                       (org.springframework.data.rest.webmvc.RestMediaTypes
                            .TEXT_URI_LIST_VALUE)))
            .andExpect(status().isUnprocessableEntity());
    }

    @Test
    public void removeSecurityMetadata() throws Exception {
        context.turnOffAuthorisationSystem();
        // get metadata field
        MetadataSchema schema = mdss.find(context, "dc");
        MetadataField isbn = mfss.findByElement(context, schema, "identifier", "isbn");
        MetadataField uri = mfss.findByElement(context, schema, "identifier", "uri");
        MetadataField abs = mfss.findByElement(context, schema, "description", "abstract");
        MetadataField provenance = mfss.findByElement(context, schema, "description", "provenance");
        MetadataField sponsorship = mfss.findByElement(context, schema, "description", "sponsorship");
        // Create entity type Publication
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        // Create tabs
        DynamicLayoutTab tabOne = DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("New Tab 1")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addMetadatasecurity(uri)
            .build();
        DynamicLayoutTab tabTwo = DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("New Tab 2")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addMetadatasecurity(abs)
            .addMetadatasecurity(provenance)
            .addMetadatasecurity(sponsorship)
            .build();
        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        // try to remove a not existing metadata
        getClient(tokenAdmin)
                .perform(delete("/api/layout/tabs/" + tabOne.getID() + "/securitymetadata/" + Integer.MAX_VALUE))
                .andExpect(status().isNoContent());

        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tabOne.getID() + "/securitymetadata"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType))
                .andExpect(jsonPath("$._embedded.securitymetadata", Matchers.not(Matchers.empty())))
                .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)));

        // try to remove a not associated metadata
        getClient(tokenAdmin)
                .perform(delete("/api/layout/tabs/" + tabOne.getID() + "/securitymetadata/" + isbn.getID()))
                .andExpect(status().isNoContent());
        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tabOne.getID() + "/securitymetadata"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType))
                .andExpect(jsonPath("$._embedded.securitymetadata", Matchers.not(Matchers.empty())))
                .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)));

        // remove the only associated metadata
        getClient(tokenAdmin)
                .perform(delete("/api/layout/tabs/" + tabOne.getID() + "/securitymetadata/" + uri.getID()))
                .andExpect(status().isNoContent());

        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tabOne.getID() + "/securitymetadata"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType))
                .andExpect(jsonPath("$.page.totalElements", Matchers.is(0)));

        // remove one of the many associated metadata
        getClient(tokenAdmin)
                .perform(delete("/api/layout/tabs/" + tabTwo.getID() + "/securitymetadata/" + abs.getID()))
                .andExpect(status().isNoContent());

        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tabTwo.getID() + "/securitymetadata"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType))
                .andExpect(jsonPath("$._embedded.securitymetadata", Matchers.not(Matchers.empty())))
                .andExpect(jsonPath("$.page.totalElements", Matchers.is(2)));
    }

    /**
     * Test for endpoint /api/layout/tabs/search/findByItem?uuid=<ITEM-UUID>
     * The tabs are sorted by priority ascending. This are filtered based on the permission of the
     * current user and available data.
     * @throws Exception
     */
    @Test
    public void findByItem() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();
        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .build();
        // Create entity Type
        EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
            .build();
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Person")
            .build();
        // Create new person item
        Item item = ItemBuilder.createItem(context, collection)
                               .withPersonIdentifierFirstName("Danilo")
                               .withPersonIdentifierLastName("Di Nuzzo")
                               .withEntityType(eTypePer.getLabel())
                               .build();
        MetadataSchema schema = mdss.find(context, "person");
        MetadataField firstName = mfss.findByElement(context, schema, "givenName", null);
        MetadataField lastName = mfss.findByElement(context, schema, "familyName", null);
        MetadataField provenance = mfss.findByElement(context, schema, "description", "provenance");
        MetadataField sponsorship = mfss.findByElement(context, schema, "description", "sponsorship");

        // Create tabs for Person Entity
       DynamicLayoutBox boxOne = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
           .withShortname("Box shortname 1")
           .withSecurity(LayoutSecurity.PUBLIC)
            .withContainer(false)
           .build();
       DynamicLayoutFieldBuilder.createMetadataField(context, firstName, 0, 1)
           .withLabel("LAST NAME")
           .withRendering("TEXT")
           .withBox(boxOne)
           .build();
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eTypePer, 0)
            .withShortName("TabOne For Person - priority 0")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addBoxIntoNewRow(boxOne)
            .build();

        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
            .withShortname("Box shortname 2")
            .withSecurity(LayoutSecurity.PUBLIC)
            .build();
        DynamicLayoutBox boxTwo = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
            .withShortname("Box shortname 33")
            .withSecurity(LayoutSecurity.ADMINISTRATOR)
            .build();
        DynamicLayoutFieldBuilder.createMetadataField(context, lastName, 0, 1)
            .withLabel("LAST NAME")
            .withRendering("TEXT")
            .withBox(box)
            .build();
        DynamicLayoutTab tabTwo = DynamicLayoutTabBuilder.createTab(context, eTypePer, 1)
            .withShortName("TabTwo For Person - priority 1")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addBoxIntoNewRow(box)
            .addBoxIntoNewRow(boxTwo)
            .build();

        // tab without data
        DynamicLayoutTabBuilder.createTab(context, eTypePer, 2)
            .withShortName("New Tab For Person 2")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addMetadatasecurity(provenance)
            .addMetadatasecurity(sponsorship)
            .build();

        DynamicLayoutBox boxThree = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
            .withShortname("Box shortname 3")
            .withSecurity(LayoutSecurity.PUBLIC)
            .build();

        DynamicLayoutTabBuilder.createTab(context, eTypePer, 2)
              .withShortName("AdministratorTab")
              .withSecurity(LayoutSecurity.ADMINISTRATOR)
              .withHeader("Administrator Tab header")
              .addMetadatasecurity(provenance)
              .addMetadatasecurity(sponsorship)
              .addBoxIntoNewRow(boxThree)
              .build();

        DynamicLayoutBox administratorSecuredBox =
            DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
            .withShortname("Box shortname secured")
            .withSecurity(LayoutSecurity.ADMINISTRATOR)
            .build();
        DynamicLayoutFieldBuilder.createMetadataField(context, lastName, 0, 1)
              .withLabel("LAST NAME")
              .withRendering("TEXT")
              .withBox(administratorSecuredBox)
              .build();
        // tab With Only SecuredBox
        DynamicLayoutTabBuilder.createTab(context, eTypePer, 1)
           .withShortName("secured box holder - priority 1")
           .withSecurity(LayoutSecurity.PUBLIC)
           .withHeader("secured box holder")
           .addBoxIntoNewRow(administratorSecuredBox)
           .build();

        context.restoreAuthSystemState();
        // Test
        getClient().perform(get("/api/layout/tabs/search/findByItem").param("uuid", item.getID().toString()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.page.totalElements", Matchers.is(2))) // only two tabs have contents to show
            .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab), matchTab(tabTwo))))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(boxOne))))
            .andExpect(jsonPath("$._embedded.tabs[1].rows[0].cells[0].boxes", contains(matchBox(box))));
    }

    /**
     * Test for endpoint /api/layout/tabs/search/findByItem?uuid=<ITEM-UUID>
     * The tabs are sorted by priority ascending. This are filtered based on the permission of the
     * current user and available data.
     * The expected result is a list of tabs derived from the item type, where the item type is:
     * <ul>
     *     <li>submissionName.Authority of metadata configured in property {@code dynamic.layout.tab.metadata}</li>
     *     <li>If null, submissionName.value of that metadata</li>
     *     <li>if null, Authority of metadata configured in property {@code dynamic.layout.tab.metadata}</li>
     *     <li>If null, value of that metadata</li>
     *     <li>if null, submission name of item</li>
     *     <li>If null, value of entity type (metadata {@code dspace.entity.type})</li>
     *     <li>Otherwise, null</li>
     * </ul>
     * @throws Exception
     */
    @Test
    public void findByItemMetadata() throws Exception {
        configurationService.setProperty("authority.controlled.dc.type", "true");
        configurationService.setProperty("dynamic.layout.tab.metadata", "dc.type");
        metadataAuthorityService.clearCache();
        context.turnOffAuthorisationSystem();

        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();
        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .withSubmissionDefinition("publication")
                                                 .build();

        Collection collectionTwo = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection two")
                                                 .withSubmissionDefinition("traditional")
                                                 .build();

        Collection collectionThree = CollectionBuilder.createCollection(context, community)
                                                      .withName("Test Collection two")
                                                      .withSubmissionDefinition("patent")
                                                      .build();

        // Create entity Type
        EntityType publicationType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        EntityType journalType = EntityTypeBuilder.createEntityTypeBuilder(context, "Journal").build();
        EntityType patentType = EntityTypeBuilder.createEntityTypeBuilder(context, "Patent").build();
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();
        EntityType eTypeCollection = EntityTypeBuilder.createEntityTypeBuilder(context, "Collection").build();
        MetadataSchema schema = mdss.find(context, MetadataSchemaEnum.DC.getName());
        MetadataField title = mfss.findByElement(context, schema, "title", null);

        // Create new items
        // first uses metadata type authority and submission as custom filter
        String authority = "publication-coar-types:c_2f33";
        String metadataValue = "Resource Types::text::book";
        String submissionNameMetadataValue = "traditional." + metadataValue;
        String submissionNameAuthority = "patent." + authority;

        Item itemPublicationAuthority = ItemBuilder.createItem(context, collection)
                                                   .withTitle("TITLE")
                                                   .withType(metadataValue, authority)
                                                   .withEntityType(publicationType.getLabel())
                                                   .build();
        // second uses ametadata type value as custom filter
        Item itemPublicationValue = ItemBuilder.createItem(context, collection)
                                               .withTitle("TITLE 1")
                                               .withType(metadataValue)
                                               .withEntityType(publicationType.getLabel())
                                               .build();
        // third uses entity type value as custom filter
        Item itemPublication = ItemBuilder.createItem(context, collection)
                                          .withTitle("TITLE 2")
                                          .withEntityType(publicationType.getLabel())
                                          .build();
        // fourth uses submission name as custom filter
        Item itemPublicationSubmission = ItemBuilder.createItem(context, collection)
                                                    .withTitle("TITLE 3")
                                                    .withType("type value")
                                                    .withEntityType(publicationType.getLabel())
                                                    .build();
        // fifth uses submissionName.metadataValue as custom filter
        Item itemPublicationSubmissionMetadata = ItemBuilder.createItem(context, collectionTwo)
                                                    .withTitle("TITLE 4")
                                                    .withType(metadataValue)
                                                    .withEntityType(journalType.getLabel())
                                                    .build();

        // sixth uses submissionName.authority as custom filter
        Item itemPublicationSubmissionAuthority = ItemBuilder.createItem(context, collectionThree)
                                                    .withTitle("TITLE 5")
                                                    .withType(metadataValue, authority)
                                                    .withEntityType(patentType.getLabel())
                                                    .build();


        // Create tabs for Publication Entity
        DynamicLayoutField field = DynamicLayoutFieldBuilder.createMetadataField(context, title, 0, 1)
                                                      .withLabel("TITLE")
                                                      .withRendering("TEXT")
                                                      //.withBox(boxOne)
                                                      .build();
        DynamicLayoutBox boxOne = DynamicLayoutBoxBuilder.createBuilder(context, publicationType, false, false)
                                                   .withShortname("Box shortname 1")
                                                   .withSecurity(LayoutSecurity.PUBLIC)
                                                   .withContainer(false)
                                                   .addField(field)
                                                   .build();
        DynamicLayoutTab tabAuthority = DynamicLayoutTabBuilder.createTab(context, publicationType, 0)
                                                         .withShortName("TabOne For Publication - priority 0")
                                                         .withSecurity(LayoutSecurity.PUBLIC)
                                                         .withHeader("New Tab header")
                                                         .withCustomFilter(authority)
                                                         .addBoxIntoNewRow(boxOne)
                                                         .build();

        context.restoreAuthSystemState();
        // Test
        getClient()
            .perform(
                get("/api/layout/tabs/search/findByItem")
                    .param("uuid",itemPublicationAuthority.getID().toString())
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
            .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tabAuthority))));

        context.turnOffAuthorisationSystem();

        boxOne = DynamicLayoutBoxBuilder.createBuilder(context, publicationType, false, false)
                                     .withShortname("Box shortname 1")
                                     .withSecurity(LayoutSecurity.PUBLIC)
                                     .withContainer(false)
                                     .addField(field)
                                     .build();
        DynamicLayoutTab tabPublicationValue = DynamicLayoutTabBuilder.createTab(context, publicationType, 0)
                                                                .withShortName("TabOne For Collection - priority 0")
                                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                                .withHeader("New Tab header")
                                                                .withCustomFilter(metadataValue)
                                                                .addBoxIntoNewRow(boxOne)
                                                                .build();

        context.restoreAuthSystemState();

        getClient()
            .perform(
                get("/api/layout/tabs/search/findByItem")
                    .param("uuid",itemPublicationValue.getID().toString())
            )
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
            .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tabPublicationValue))));

        context.turnOffAuthorisationSystem();

        boxOne = DynamicLayoutBoxBuilder.createBuilder(context, publicationType, false, false)
                                     .withShortname("Box shortname 1")
                                     .withSecurity(LayoutSecurity.PUBLIC)
                                     .withContainer(false)
                                     .addField(field)
                                     .build();
        DynamicLayoutTab tabPublication = DynamicLayoutTabBuilder.createTab(context, publicationType, 0)
                                                           .withShortName("TabOne For Person - priority 0")
                                                           .withSecurity(LayoutSecurity.PUBLIC)
                                                           .withHeader("New Tab header")
                                                           .withCustomFilter(null)
                                                           .addBoxIntoNewRow(boxOne)
                                                           .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/search/findByItem").param("uuid", itemPublication.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                   .andExpect(
                       jsonPath(
                           "$._embedded.tabs",
                           contains(
                               matchTab(tabPublication)
                           )
                       )
                   );

        context.turnOffAuthorisationSystem();

        boxOne = DynamicLayoutBoxBuilder.createBuilder(context, publicationType, false, false)
                                     .withShortname("Box shortname 1")
                                     .withSecurity(LayoutSecurity.PUBLIC)
                                     .withContainer(false)
                                     .addField(field)
                                     .build();

        DynamicLayoutTab tabSubmissionName = DynamicLayoutTabBuilder.createTab(context, publicationType, 0)
                                                              .withShortName("TabOne For Submission - priority 0")
                                                              .withSecurity(LayoutSecurity.PUBLIC)
                                                              .withHeader("New Tab header")
                                                              .withCustomFilter("publication")
                                                              .addBoxIntoNewRow(boxOne)
                                                              .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/search/findByItem")
                       .param("uuid", itemPublicationSubmission.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                   .andExpect(
                       jsonPath(
                           "$._embedded.tabs",
                           contains(
                               matchTab(tabSubmissionName)
                           )
                       )
                   );

        context.turnOffAuthorisationSystem();

        boxOne = DynamicLayoutBoxBuilder.createBuilder(context, publicationType, false, false)
                                     .withShortname("Box shortname 1")
                                     .withSecurity(LayoutSecurity.PUBLIC)
                                     .withContainer(false)
                                     .addField(field)
                                     .build();

        DynamicLayoutTab tabSubmissionNameMetadata =
            DynamicLayoutTabBuilder.createTab(context, journalType, 0)
                                .withShortName("TabOne For Submission metadata value - priority 0")
                                .withSecurity(LayoutSecurity.PUBLIC)
                                .withHeader("New Tab header")
                                .withCustomFilter(submissionNameMetadataValue)
                                .addBoxIntoNewRow(boxOne)
                                .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/search/findByItem")
                       .param("uuid", itemPublicationSubmissionMetadata.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                   .andExpect(
                       jsonPath(
                           "$._embedded.tabs",
                           contains(
                               matchTab(tabSubmissionNameMetadata)
                           )
                       )
                   );

        context.turnOffAuthorisationSystem();

        boxOne = DynamicLayoutBoxBuilder.createBuilder(context, patentType, false, false)
                                     .withShortname("Box shortname 1")
                                     .withSecurity(LayoutSecurity.PUBLIC)
                                     .withContainer(false)
                                     .addField(field)
                                     .build();

        DynamicLayoutTab tabSubmissionNameAuthority =
            DynamicLayoutTabBuilder.createTab(context, patentType, 0)
                                .withShortName("TabOne For Submission authority - priority 0")
                                .withSecurity(LayoutSecurity.PUBLIC)
                                .withHeader("New Tab header")
                                .withCustomFilter(submissionNameAuthority)
                                .addBoxIntoNewRow(boxOne)
                                .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/search/findByItem")
                       .param("uuid", itemPublicationSubmissionAuthority.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                   .andExpect(
                       jsonPath(
                           "$._embedded.tabs",
                           contains(
                               matchTab(tabSubmissionNameAuthority)
                           )
                       )
                   );
    }

    /**
     * Test for the altering which happens at endpoint /api/layout/tabs/search/findByItem?uuid=<ITEM-UUID>
     * The configuration of DynamicLayoutBoxRest: boxType=METRICS, is altered by inner joining the DynamicLayoutBoxRest
     * metrics with the item's metric.
     *
     * No altering is done here since box and item share the same metrics.
     *
     * @throws Exception
     */
    @Test
    public void findByItemWithMetricBox() throws Exception {
        context.turnOffAuthorisationSystem();

        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                .withName("Test Community")
                .withTitle("Title test community")
                .build();

        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                .withName("Test Collection")
                .build();

        // Create entity type Publication
        EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
                .build();

        // Create entity Type
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Person")
                .build();

        // Create new person item
        Item item = ItemBuilder.createItem(context, collection)
                               .withPersonIdentifierFirstName("Danilo")
                               .withPersonIdentifierLastName("Di Nuzzo")
                               .withEntityType(eTypePer.getLabel())
                               .build();

        // Create box
        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer,
                        DynamicLayoutBoxTypes.METRICS.name(), true, true)
                .withShortname("box-shortname-two")
                .withSecurity(LayoutSecurity.PUBLIC)
                .build();

        // Add metrics to box
        DynamicLayoutMetric2BoxBuilder.create(context, box, "embedded-view", 0).build();
        DynamicLayoutMetric2BoxBuilder.create(context, box, "embedded-download", 1).build();

        // Add metrics to item
        CrisMetricsBuilder.createCrisMetrics(context, item)
                          .withMetricType("embedded-view").build();
        CrisMetricsBuilder.createCrisMetrics(context, item)
                                                .withMetricType("embedded-download").build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eTypePer, 0)
                .withShortName("TabOne For Person - priority 0")
                .withHeader("New Tab header")
                .addBoxIntoNewRow(box)
                .withSecurity(LayoutSecurity.PUBLIC)
                .build();

        context.restoreAuthSystemState();

        // Test
        getClient().perform(get("/api/layout/tabs/search/findByItem").param("uuid", item.getID().toString()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType))
                .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
                .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(box))))
                .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics", hasSize(2)))
                .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics[0]",
                                                        Matchers.is("embedded-view")))
                .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics[1]",
                                                        Matchers.is("embedded-download")));
    }

    /**
     * Test for the altering which happens at endpoint /api/layout/tabs/search/findByItem?uuid=<ITEM-UUID>
     * The configuration of DynamicLayoutBoxRest: boxType=METRICS, is altered by inner joining the DynamicLayoutBoxRest
     * metrics with the item's metric.
     *
     * Box is altered by removing non-matching metrics between box and item.
     *
     * @throws Exception
     */
    @Test
    public void findByItemWithMetricBoxAltered() throws Exception {
        context.turnOffAuthorisationSystem();

        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();

        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .build();

        // Create entity type Publication
        EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
                         .build();

        // Create entity Type
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Person")
                                               .build();

        // Create new person item
        Item item = ItemBuilder.createItem(context, collection)
                               .withPersonIdentifierFirstName("Danilo")
                               .withPersonIdentifierLastName("Di Nuzzo")
                               .withEntityType(eTypePer.getLabel())
                               .build();

        // Create box
        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer,
                                                               DynamicLayoutBoxTypes.METRICS.name(), true, true)
                                                .withShortname("box-shortname-two")
                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                .build();

        // Add metrics to box
        DynamicLayoutMetric2BoxBuilder.create(context, box, "altmetric", 0).build(); // will be filtered
        DynamicLayoutMetric2BoxBuilder.create(context, box, "embedded-view", 1).build();
        DynamicLayoutMetric2BoxBuilder.create(context, box, "embedded-download", 2).build();

        // Add metrics to item
        CrisMetricsBuilder.createCrisMetrics(context, item)
                                               .withMetricType("embedded-view").build();
        CrisMetricsBuilder.createCrisMetrics(context, item)
                                               .withMetricType("embedded-download").build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eTypePer,0)
                                                .withShortName("TabOne For Person - priority 0")
                                                .withHeader("New Tab header")
                                                .addBoxIntoNewRow(box)
                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                .build();

        context.restoreAuthSystemState();

        // Test
        getClient().perform(get("/api/layout/tabs/search/findByItem").param("uuid", item.getID().toString()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
            .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(box))))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics", hasSize(2)))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics[0]",
                                Matchers.is("embedded-view")))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics[1]",
                                Matchers.is("embedded-download")));
    }

    /**
     * Test for the altering which happens at endpoint /api/layout/tabs/search/findByItem?uuid=<ITEM-UUID>
     * The configuration of DynamicLayoutBoxRest: boxType=METRICS, is altered by inner joining the DynamicLayoutBoxRest
     * metrics with the item's metric.
     *
     * Box is removed because there are no matching metrics between box and item.
     *
     * @throws Exception
     */
    @Test
    public void findByItemWithNoMetricsForItem() throws Exception {
        context.turnOffAuthorisationSystem();

        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();

        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .build();

        // Create entity type Publication
        EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
                         .build();

        // Create entity Type
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Person")
                                               .build();

        MetadataSchema schema = mdss.find(context, "person");
        MetadataField lastName = mfss.findByElement(context, schema, "familyName", null);

        // Create new person item
        Item item = ItemBuilder.createItem(context, collection)
                               .withPersonIdentifierFirstName("Danilo")
                               .withPersonIdentifierLastName("Di Nuzzo")
                               .withEntityType(eTypePer.getLabel())
                               .build();

        // Create box
        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer,
                                                               DynamicLayoutBoxTypes.METRICS.name(), true, true)
                                                .withShortname("box-shortname-two")
                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                .build();

        DynamicLayoutBox box1 = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
                                                 .withHeader("Second New Box Header")
                                                 .withSecurity(LayoutSecurity.PUBLIC)
                                                 .withShortname("Shortname for new second box")
                                                 .withStyle("STYLE")
                                                 .withType(DynamicLayoutBoxTypes.METADATA.name())
                                                 .build();

        // Add field for METADATA
        DynamicLayoutFieldBuilder.createMetadataField(context, lastName, 0, 1)
                              .withLabel("LAST NAME")
                              .withRendering("TEXT")
                              .withBox(box1)
                              .build();

        // Add metrics to box
        DynamicLayoutMetric2BoxBuilder.create(context, box, "altmetric", 0).build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eTypePer,0)
                                                .withShortName("TabOne For Person - priority 0")
                                                .withHeader("New Tab header")
                                                .addBoxIntoNewRow(box)
                                                .addBoxIntoNewRow(box1)
                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                .build();

        context.restoreAuthSystemState();

        // Test
        getClient().perform(get("/api/layout/tabs/search/findByItem").param("uuid", item.getID().toString()))
                                 .andExpect(status().isOk())
                                 .andExpect(content().contentType(contentType))
                                 .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                                 .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
                                 .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", hasSize(1)))
                                 .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes",
                                                     contains(matchBox(box1))));
    }

    /**
     * Test for the altering which happens at endpoint /api/layout/tabs/search/findByItem?uuid=<ITEM-UUID>
     * The configuration of DynamicLayoutBoxRest: boxType=METRICS, is altered by inner joining the DynamicLayoutBoxRest
     * metrics with the item's metric.
     *
     * Only the box with boxType=METRICS is altered.
     *
     * @throws Exception
     */
    @Test
    public void findByItemWithDifferentBoxTypes() throws Exception {
        context.turnOffAuthorisationSystem();

        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();

        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .build();

        // Create entity Type
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
                                               .build();

        MetadataSchema schema = mdss.find(context, "person");
        MetadataField lastName = mfss.findByElement(context, schema, "familyName", null);

        // Create new person item
        Item item = ItemBuilder.createItem(context, collection)
                               .withPersonIdentifierFirstName("Danilo")
                               .withPersonIdentifierLastName("Di Nuzzo")
                               .withEntityType(eTypePer.getLabel())
                               .build();

        // Create box
        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer,
                                                               DynamicLayoutBoxTypes.METRICS.name(), true, true)
                                                .withShortname("box-shortname-one")
                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                .build();
        DynamicLayoutBox box1 = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
                                                   .withHeader("Second New Box Header")
                                                   .withSecurity(LayoutSecurity.PUBLIC)
                                                   .withShortname("Shortname for new second box")
                                                   .withStyle("STYLE")
                                                   .withType(DynamicLayoutBoxTypes.METADATA.name())
                                                   .build();

        // Add field for METADATA
        DynamicLayoutFieldBuilder.createMetadataField(context, lastName, 0, 1)
                              .withLabel("LAST NAME")
                              .withRendering("TEXT")
                              .withBox(box1)
                              .build();

        // Add metrics to boxes
        DynamicLayoutMetric2BoxBuilder.create(context, box, "altmetric", 0).build();
        DynamicLayoutMetric2BoxBuilder.create(context, box, "embedded-download", 1).build();
        DynamicLayoutMetric2BoxBuilder.create(context, box, "embedded-view", 2).build();

        DynamicLayoutMetric2BoxBuilder.create(context, box1, "altmetric", 0).build();
        DynamicLayoutMetric2BoxBuilder.create(context, box1, "embedded-download", 1).build();
        DynamicLayoutMetric2BoxBuilder.create(context, box1, "embedded-view", 2).build();

        // Add metrics to item
        CrisMetricsBuilder.createCrisMetrics(context, item).withMetricType("embedded-download").build();
        CrisMetricsBuilder.createCrisMetrics(context, item).withMetricType("embedded-view").build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eTypePer,0)
                                                .withShortName("TabOne For Person - priority 0")
                                                .withHeader("New Tab header")
                                                .addBoxIntoNewRow(box)
                                                .addBoxIntoNewRow(box1)
                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                .build();

        context.restoreAuthSystemState();

        // Test
        getClient().perform(get("/api/layout/tabs/search/findByItem").param("uuid", item.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                   .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(box))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[1].cells[0].boxes", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[1].cells[0].boxes", contains(matchBox(box1))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics",
                                       hasSize(2)))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics[0]",
                                       Matchers.is("embedded-download")))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics[1]",
                                       Matchers.is("embedded-view")));
    }

    /**
     * Test for the altering which happens at endpoint /api/layout/tabs/search/findByItem?uuid=<ITEM-UUID>
     * The configuration of DynamicLayoutBoxRest: boxType=METRICS, is altered by inner joining the DynamicLayoutBoxRest
     * metrics with the item's metric.
     *
     * Test the removal of duplicate metrics.
     *
     * @throws Exception
     */
    @Test
    public void findByItemWithDistinctMetrics() throws Exception {
        context.turnOffAuthorisationSystem();

        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
            .withName("Test Community")
            .withTitle("Title test community")
            .build();

        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
            .withName("Test Collection")
            .build();

        // Create entity Type
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
            .build();

        MetadataSchema schema = mdss.find(context, "person");
        mfss.findByElement(context, schema, "familyName", null);

        // Create new person item
        Item item = ItemBuilder.createItem(context, collection)
            .withPersonIdentifierFirstName("Danilo")
            .withPersonIdentifierLastName("Di Nuzzo")
            .withEntityType(eTypePer.getLabel())
            .build();

        // Create box
        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer,
                                                               DynamicLayoutBoxTypes.METRICS.name(), true, true)
            .withShortname("box-shortname-one")
            .withSecurity(LayoutSecurity.PUBLIC)
            .build();

        // Add metrics to boxes
        DynamicLayoutMetric2BoxBuilder.create(context, box, "altmetric", 0).build();
        DynamicLayoutMetric2BoxBuilder.create(context, box, "embedded-download", 1).build();
        DynamicLayoutMetric2BoxBuilder.create(context, box, "embedded-view", 2).build();
        // Add duplicate metric to test the distinct function
        DynamicLayoutMetric2BoxBuilder.create(context, box, "embedded-view", 3).build();

        // Add metrics to item
        CrisMetricsBuilder.createCrisMetrics(context, item).withMetricType("embedded-download").build();
        CrisMetricsBuilder.createCrisMetrics(context, item).withMetricType("embedded-view").build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eTypePer,0)
            .withShortName("TabOne For Person - priority 0")
            .withHeader("New Tab header")
            .addBoxIntoNewRow(box)
            .withSecurity(LayoutSecurity.PUBLIC)
            .build();

        context.restoreAuthSystemState();

        // Test
        getClient().perform(get("/api/layout/tabs/search/findByItem").param("uuid", item.getID().toString()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
            .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", hasSize(1)))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(box))))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics",
                                hasSize(2))) // Only shared and distinct metrics are returned
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics[0]",
                                Matchers.is("embedded-download")))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.metrics[1]",
                                Matchers.is("embedded-view")));
    }

    /**
     * Test for endpoint /api/layout/tabs/search/findByEntityType?type=<:string>. It returns all the tabs
     * that are available for the items of the specified type. This endpoint is reserved to system administrators
     * @throws Exception
     */
    @Test
    public void findByEntityType() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create entity type
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();
        EntityType eTypePub = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        EntityTypeBuilder.createEntityTypeBuilder(context, "Project").build();
        // Create new Tab for Publication Entity
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eTypePub, 0)
            .withShortName("New Tab shortname priority 0")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .build();
        DynamicLayoutTab tabTwo = DynamicLayoutTabBuilder.createTab(context, eTypePub, 1)
            .withShortName("New Tab shortname priority 1")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .build();
        DynamicLayoutTab tabThree = DynamicLayoutTabBuilder.createTab(context, eTypePub, 2)
            .withShortName("New Tab shortname priority 2")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .build();
        // Create tabs for Person
        DynamicLayoutTabBuilder.createTab(context, eTypePer, 0)
            .withShortName("First Person Tab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .build();
        DynamicLayoutTabBuilder.createTab(context, eTypePer, 0)
            .withShortName("Second Person Tab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .build();
        context.restoreAuthSystemState();
        // Test without authentication
        getClient().perform(get("/api/layout/tabs/search/findByEntityType")
            .param("type", tab.getEntity().getLabel()))
            .andExpect(status().isUnauthorized()); // 401 Unauthorized;
        // Test with a non admin user
        String token = getAuthToken(eperson.getEmail(), password);
        // Get created tab by id from REST service and check its response
        getClient(token).perform(get("/api/layout/tabs/search/findByEntityType")
            .param("type", tab.getEntity().getLabel()))
            .andExpect(status().isForbidden()); // 403 - user haven't sufficient permission
        // Get auth token of an admin user
        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        // Get created tab by id from REST service and check its response
        getClient(tokenAdmin).perform(get("/api/layout/tabs/search/findByEntityType")
            .param("type", eTypePub.getLabel()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.page.totalElements", Matchers.is(3)))
            .andExpect(jsonPath("$._embedded.tabs[0]", Matchers.is(
                DynamicLayoutTabMatcher.matchTab(tab))))
            .andExpect(jsonPath("$._embedded.tabs[1]", Matchers.is(
                    DynamicLayoutTabMatcher.matchTab(tabTwo))))
            .andExpect(jsonPath("$._embedded.tabs[2]", Matchers.is(
                    DynamicLayoutTabMatcher.matchTab(tabThree))));
    }

    /**
     * The page total reported by findByEntityType must match the tabs actually returned:
     * tabs with a custom filter are not listed, so they must not be counted either.
     * @throws Exception
     */
    @Test
    public void findByEntityTypeWithCustomFilterTabsKeepsTotalConsistent() throws Exception {
        context.turnOffAuthorisationSystem();
        EntityType eTypePub = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        DynamicLayoutTabBuilder.createTab(context, eTypePub, 0)
            .withShortName("Plain tab one")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Header")
            .build();
        DynamicLayoutTabBuilder.createTab(context, eTypePub, 1)
            .withShortName("Plain tab two")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Header")
            .build();
        DynamicLayoutTabBuilder.createTab(context, eTypePub, 0)
            .withShortName("Filtered tab")
            .withCustomFilter("filterA")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Header")
            .build();
        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(get("/api/layout/tabs/search/findByEntityType")
            .param("type", eTypePub.getLabel()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page.totalElements", Matchers.is(2)))
            .andExpect(jsonPath("$._embedded.tabs", Matchers.hasSize(2)));
    }

    @Test
    public void createTabWithInvalidFieldsReturnsUnprocessableEntity() throws Exception {
        context.turnOffAuthorisationSystem();
        EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        context.restoreAuthSystemState();

        ObjectMapper mapper = new ObjectMapper();
        String tokenAdmin = getAuthToken(admin.getEmail(), password);

        DynamicLayoutTabRest tooLongShortname = parseJson("tab.json");
        tooLongShortname.setShortname("a".repeat(256));
        getClient(tokenAdmin).perform(post("/api/layout/tabs")
            .content(mapper.writeValueAsBytes(tooLongShortname))
            .contentType(contentType))
            .andExpect(status().isUnprocessableEntity());

        DynamicLayoutTabRest tooLongEntityType = parseJson("tab.json");
        tooLongEntityType.setEntityType("a".repeat(33));
        getClient(tokenAdmin).perform(post("/api/layout/tabs")
            .content(mapper.writeValueAsBytes(tooLongEntityType))
            .contentType(contentType))
            .andExpect(status().isUnprocessableEntity());

        DynamicLayoutTabRest noPriority = parseJson("tab.json");
        noPriority.setPriority(null);
        getClient(tokenAdmin).perform(post("/api/layout/tabs")
            .content(mapper.writeValueAsBytes(noPriority))
            .contentType(contentType))
            .andExpect(status().isUnprocessableEntity());

        DynamicLayoutTabRest boxWithoutEntityType = parseJson("tab.json");
        firstBox(boxWithoutEntityType).setEntityType(null);
        getClient(tokenAdmin).perform(post("/api/layout/tabs")
            .content(mapper.writeValueAsBytes(boxWithoutEntityType))
            .contentType(contentType))
            .andExpect(status().isUnprocessableEntity());

        DynamicLayoutTabRest noSecurity = parseJson("tab.json");
        noSecurity.setSecurity(null);
        getClient(tokenAdmin).perform(post("/api/layout/tabs")
            .content(mapper.writeValueAsBytes(noSecurity))
            .contentType(contentType))
            .andExpect(status().isUnprocessableEntity());

        DynamicLayoutTabRest boxWithoutFlags = parseJson("tab.json");
        firstBox(boxWithoutFlags).setCollapsed(null);
        getClient(tokenAdmin).perform(post("/api/layout/tabs")
            .content(mapper.writeValueAsBytes(boxWithoutFlags))
            .contentType(contentType))
            .andExpect(status().isUnprocessableEntity());

        DynamicLayoutTabRest boxWithoutSecurity = parseJson("tab.json");
        firstBox(boxWithoutSecurity).setSecurity(null);
        getClient(tokenAdmin).perform(post("/api/layout/tabs")
            .content(mapper.writeValueAsBytes(boxWithoutSecurity))
            .contentType(contentType))
            .andExpect(status().isUnprocessableEntity());

        DynamicLayoutTabRest tooLongFieldLabel = parseJson("tab.json");
        DynamicLayoutMetadataConfigurationRest configuration =
            (DynamicLayoutMetadataConfigurationRest) firstBox(tooLongFieldLabel).getConfiguration();
        configuration.getRows().get(0).getCells().get(0).getFields().get(0).setLabel("a".repeat(256));
        getClient(tokenAdmin).perform(post("/api/layout/tabs")
            .content(mapper.writeValueAsBytes(tooLongFieldLabel))
            .contentType(contentType))
            .andExpect(status().isUnprocessableEntity());
    }

    private DynamicLayoutBoxRest firstBox(DynamicLayoutTabRest tab) {
        return tab.getRows().get(0).getCells().get(0).getBoxes().get(0);
    }

    /**
     * Test for endpoint POST /api/layout/tabs, Its create a new tab
     * This endpoint is reserved to system administrators
     * @throws Exception
     */
    @Test
    public void createTab() throws Exception {
        context.turnOffAuthorisationSystem();
        AtomicReference<Integer> idRef = new AtomicReference<Integer>();
        try {
            // Create entity type
            EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
            context.restoreAuthSystemState();

            DynamicLayoutTabRest rest = parseJson("tab.json");

            ObjectMapper mapper = new ObjectMapper();

            // Test without authentication
            getClient().perform(post("/api/layout/tabs")
                .content(mapper.writeValueAsBytes(rest))
                .contentType(contentType))
                .andExpect(status().isUnauthorized());

            // Test with a non admin user
            String token = getAuthToken(eperson.getEmail(), password);
            getClient(token).perform(post("/api/layout/tabs")
                .content(mapper.writeValueAsBytes(rest))
                .contentType(contentType))
                .andExpect(status().isForbidden());

            // Test with admin user
            String tokenAdmin = getAuthToken(admin.getEmail(), password);
            getClient(tokenAdmin).perform(post("/api/layout/tabs")
                .content(mapper.writeValueAsBytes(rest))
                .contentType(contentType))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$", Matchers.is(matchRest(rest))))
                .andDo(result -> idRef.set(read(result.getResponse().getContentAsString(), "$.id")));

            // Get created tab by id from REST service and check its response
            getClient().perform(get("/api/layout/tabs/" + idRef.get()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType))
                .andExpect(jsonPath("$", Matchers.is(matchRest(rest))));

            DynamicLayoutTab tab = dynamicLayoutTabService.find(context, idRef.get());
            assertThat(tab, notNullValue());
            assertThat(tab.getEntity().getLabel(), is("Publication"));
            assertThat(tab.getHeader(), is("Publication HEADER"));
            assertThat(tab.getShortName(), is("info"));
            assertThat(tab.getPriority(), is(1));
            assertThat(tab.getSecurity(), is(0));
            assertThat(tab.isLeading(), is(true));

            assertThat(tab.getRows(), hasSize(2));

            DynamicLayoutRow firstRow = tab.getRows().get(0);
            assertThat(firstRow.getStyle(), nullValue());
            assertThat(firstRow.getCells(), hasSize(2));

            DynamicLayoutCell firstCell = firstRow.getCells().get(0);
            assertThat(firstCell.getStyle(), is("col-md-6"));
            assertThat(firstCell.getBoxes(), hasSize(1));

            DynamicLayoutBox firstBox = firstCell.getBoxes().get(0);
            assertThat(firstBox.getShortname(), is("primary"));
            assertThat(firstBox.getHeader(), is("Primary Information"));
            assertThat(firstBox.getEntitytype().getLabel(), is("Publication"));
            assertThat(firstBox.getCollapsed(), is(true));
            assertThat(firstBox.isContainer(), is(false));
            assertThat(firstBox.getStyle(), is("col-md-6"));
            assertThat(firstBox.getSecurity(), is(0));
            assertThat(firstBox.getType(), is("METADATA"));
            assertThat(firstBox.getMetadataSecurityFields(), hasSize(1));
            assertThat(firstBox.getLayoutFields(), hasSize(2));

            DynamicLayoutCell secondCell = firstRow.getCells().get(1);
            assertThat(secondCell.getStyle(), is("col-md-6"));
            assertThat(secondCell.getBoxes(), hasSize(1));

            DynamicLayoutBox secondBox = secondCell.getBoxes().get(0);
            assertThat(secondBox.getShortname(), is("orgUnits"));
            assertThat(secondBox.getHeader(), is("OrgUnits"));
            assertThat(secondBox.getEntitytype().getLabel(), is("Publication"));
            assertThat(secondBox.getCollapsed(), is(false));
            assertThat(secondBox.isContainer(), is(true));
            assertThat(secondBox.getStyle(), is("col-md-6"));
            assertThat(secondBox.getSecurity(), is(0));
            assertThat(secondBox.getType(), is("RELATION"));
            assertThat(secondBox.getMetadataSecurityFields(), empty());
            assertThat(secondBox.getLayoutFields(), empty());

            DynamicLayoutRow secondRow = tab.getRows().get(1);
            assertThat(secondRow.getStyle(), is("bg-light"));
            assertThat(secondRow.getCells(), hasSize(1));

            DynamicLayoutCell thirdCell = secondRow.getCells().get(0);
            assertThat(thirdCell.getStyle(), is("col-md-12"));
            assertThat(thirdCell.getBoxes(), hasSize(1));

            DynamicLayoutBox thirdBox = thirdCell.getBoxes().get(0);
            assertThat(thirdBox.getShortname(), is("metrics"));
            assertThat(thirdBox.getHeader(), is("Metrics"));
            assertThat(thirdBox.getEntitytype().getLabel(), is("Publication"));
            assertThat(thirdBox.getCollapsed(), is(false));
            assertThat(thirdBox.isContainer(), is(true));
            assertThat(thirdBox.getStyle(), nullValue());
            assertThat(thirdBox.getSecurity(), is(0));
            assertThat(thirdBox.getType(), is("METRICS"));
            assertThat(thirdBox.getMetadataSecurityFields(), empty());
            assertThat(thirdBox.getLayoutFields(), empty());
            assertThat(thirdBox.getMaxColumns(), is(2));
            assertThat(thirdBox.getMetric2box(), hasSize(2));

        } finally {
            if (idRef.get() != null) {
                DynamicLayoutTabBuilder.delete(idRef.get());
            }
        }
    }

    /**
     * Test for endpoint DELETE /api/layout/tabs/<:id>, Its delete a tab
     * This endpoint is reserved to system administrators
     * @throws Exception
     */
    @Test
    public void deleteTab() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create entity type Publication
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        // Create new Tab for Person Entity
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
                .withShortName("New Person Tab")
                .withSecurity(LayoutSecurity.PUBLIC)
                .withHeader("New Person Tab header")
                .build();
        context.restoreAuthSystemState();

        getClient().perform(
                get("/api/layout/tabs/" + tab.getID())
        ).andExpect(status().isOk())
        .andExpect(content().contentType(contentType));

        // Delete with anonymous user
        getClient().perform(
                delete("/api/layout/tabs/" + tab.getID())
        ).andExpect(status().isUnauthorized());

        // Delete with non admin user
        String token = getAuthToken(eperson.getEmail(), password);
        getClient(token).perform(
                delete("/api/layout/tabs/" + tab.getID())
        ).andExpect(status().isForbidden());

        // delete with admin
        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        getClient(tokenAdmin).perform(
                delete("/api/layout/tabs/" + tab.getID())
        ).andExpect(status().isNoContent());

        getClient(tokenAdmin).perform(
                get("/api/layout/tabs/" + tab.getID())
        ).andExpect(status().isNotFound());
    }

    @Test
    public void patchTabReplaceShortnameTest() throws Exception {

        context.turnOffAuthorisationSystem();
        // Create new EntityType Person
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
                            .withShortName("Tab shortname")
                            .withHeader("Tab Header")
                            .withSecurity(LayoutSecurity.PUBLIC)
                            .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        String shortname = "New Shortname";
        List<Operation> ops = new ArrayList<Operation>();
        ReplaceOperation replaceOperation = new ReplaceOperation("/shortname", shortname);
        ops.add(replaceOperation);
        String patchBody = getPatchContent(ops);

        getClient(tokenAdmin).perform(patch("/api/layout/tabs/" + tab.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isOk())
                 .andExpect(content().contentType(contentType))
                 .andExpect(jsonPath("$", Matchers.allOf(
                         hasJsonPath("$.shortname", is(shortname)),
                         hasJsonPath("$.header", is(tab.getHeader()))
                         )));

        getClient().perform(get("/api/layout/tabs/" + tab.getID()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$", Matchers.allOf(
                hasJsonPath("$.shortname", is(shortname)),
                hasJsonPath("$.header", is(tab.getHeader())))));

        tab = context.reloadEntity(tab);
        assertThat(tab.getShortName(), is(shortname));
    }

    @Test
    public void patchTabReplacePriorityTest() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create new EntityType Person
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
                            .withShortName("Tab shortname")
                            .withHeader("Tab Header")
                            .withSecurity(LayoutSecurity.PUBLIC)
                            .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        int newPriority = 99;
        List<Operation> ops = new ArrayList<Operation>();
        ReplaceOperation replaceOperation = new ReplaceOperation("/priority", newPriority);
        ops.add(replaceOperation);
        String patchBody = getPatchContent(ops);

        getClient(tokenAdmin).perform(patch("/api/layout/tabs/" + tab.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isOk())
                 .andExpect(content().contentType(contentType))
                 .andExpect(jsonPath("$", Matchers.allOf(
                         hasJsonPath("$.shortname", is("Tab shortname")),
                         hasJsonPath("$.priority", is(99)),
                         hasJsonPath("$.header", is(tab.getHeader()))
                         )));

        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tab.getID()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$", Matchers.allOf(
                           hasJsonPath("$.shortname", is("Tab shortname")),
                           hasJsonPath("$.priority", is(99)),
                           hasJsonPath("$.header", is(tab.getHeader()))
                           )));
    }

    @Test
    public void patchTabReplacePriorityBadRequestTest() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create new EntityType Person
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
                            .withShortName("Tab shortname")
                            .withHeader("Tab Header")
                            .withSecurity(LayoutSecurity.PUBLIC)
                            .build();

        context.restoreAuthSystemState();

        String tokenAdmin = getAuthToken(admin.getEmail(), password);
        String newPriority = "wrongPriority";
        List<Operation> ops = new ArrayList<Operation>();
        ReplaceOperation replaceOperation = new ReplaceOperation("/priority", newPriority);
        ops.add(replaceOperation);
        String patchBody = getPatchContent(ops);

        getClient(tokenAdmin).perform(patch("/api/layout/tabs/" + tab.getID())
                 .content(patchBody)
                 .contentType(MediaType.APPLICATION_JSON_PATCH_JSON))
                 .andExpect(status().isBadRequest());

        getClient(tokenAdmin).perform(get("/api/layout/tabs/" + tab.getID()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$", Matchers.allOf(
                           hasJsonPath("$.shortname", is("Tab shortname")),
                           hasJsonPath("$.priority", is(0)),
                           hasJsonPath("$.header", is(tab.getHeader()))
                           )));
    }

    @Test
    public void testGetTabWithMetadataBox() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create entity type Publication
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        // get metadata field
        MetadataSchema schema = mdss.find(context, "dc");
        MetadataSchema schemaOaire = mdss.find(context, "oairecerif");
        MetadataField isbn = mfss.findByElement(context, schema, "identifier", "isbn");
        MetadataField uri = mfss.findByElement(context, schema, "identifier", "uri");
        MetadataField abs = mfss.findByElement(context, schema, "description", "abstract");
        MetadataField provenance = mfss.findByElement(context, schema, "description", "provenance");
        MetadataField sponsorship = mfss.findByElement(context, schema, "description", "sponsorship");
        MetadataField extent = mfss.findByElement(context, schema, "format", "extent");
        // nested metadata
        MetadataField author = mfss.findByElement(context, schema, "contributor", "author");
        MetadataField affiliation = mfss.findByElement(context, schemaOaire, "author", "affiliation");
        List<MetadataField> nestedMetadata = new ArrayList<>();
        nestedMetadata.add(author);
        nestedMetadata.add(affiliation);
        // Create boxes
        DynamicLayoutBoxBuilder.createBuilder(context, eType, true, true)
            .withShortname("box-shortname-one")
            .build();
        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eType, true, true)
            .withShortname("box-shortname-two")
            .build();
        DynamicLayoutFieldBuilder.createMetadataField(context, isbn, 0, 0)
            .withLabel("LABEL ISBN")
            .withRendering("RENDERIGN ISBN")
            .withRowStyle("row")
            .withLabelStyle("col-6")
            .withValueStyle("col-6")
            .withBox(box)
            .build();
        DynamicLayoutFieldBuilder.createMetadataField(context, uri, 0, 1)
            .withLabel("LABEL URI")
            .withRendering("RENDERIGN URI")
            .withRowStyle("row")
            .withLabelStyle("col-6")
            .withValueStyle("col-6")
            .withBox(box)
            .build();
        DynamicLayoutFieldBuilder.createMetadataField(context, abs, 1, 0)
            .withLabel("LABEL ABS")
            .withRendering("RENDERIGN ABS")
            .withRowStyle("row")
            .withLabelStyle("col-6")
            .withValueStyle("col-6")
            .withBox(box)
            .build();
        DynamicLayoutFieldBuilder.createMetadataField(context, provenance, 1, 1)
            .withLabel("LABEL PROVENANCE")
            .withRendering("RENDERIGN PROVENANCE")
            .withRowStyle("row")
            .withLabelStyle("col-6")
            .withValueStyle("col-6")
            .withBox(box)
            .build();
        DynamicLayoutFieldBuilder.createMetadataField(context, sponsorship, 1, 2)
            .withLabel("LABEL SPRONSORSHIP")
            .withRendering("RENDERIGN SPRONSORSHIP")
            .withRowStyle("row")
            .withLabelStyle("col-6")
            .withValueStyle("col-6")
            .withBox(box)
            .build();
        DynamicLayoutFieldBuilder.createMetadataField(context, extent, 2, 0)
            .withLabel("LABEL EXTENT")
            .withRendering("RENDERIGN EXTENT")
            .withRowStyle("row")
            .withLabelStyle("col-6")
            .withValueStyle("col-6")
            .withBox(box)
            .build();
        // nested field
        DynamicLayoutFieldBuilder.createMetadataField(context, author, 0, 1)
            .withLabel("Authors")
            .withRendering("table")
            .withRowStyle("row")
            .withLabelStyle("col-6")
            .withValueStyle("col-6")
            .withNestedField(nestedMetadata)
            .withBox(box)
            .build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("TabOne For Person - priority 0")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addBoxIntoNewRow(box)
            .build();

        context.restoreAuthSystemState();

        String firstConfigurationCell = "$.rows[0].cells[0].boxes[0].configuration.rows[0].cells[0]";

        getClient().perform(get("/api/layout/tabs/" + tab.getID()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.id", is(tab.getID())))
            .andExpect(jsonPath("$.rows", hasSize(1)))
            .andExpect(jsonPath("$.rows[0].style").doesNotExist())
            .andExpect(jsonPath("$.rows[0].cells", hasSize(1)))
            .andExpect(jsonPath("$.rows[0].cells[0].style").doesNotExist())
            .andExpect(jsonPath("$.rows[0].cells[0].boxes", hasSize(1)))
            .andExpect(jsonPath("$.rows[0].cells[0].boxes[0].configuration.rows[0].cells[0].fields", hasSize(3)))
            .andExpect(jsonPath("$.rows[0].cells[0].boxes[0].configuration.rows[1].cells[0].fields", hasSize(3)))
            .andExpect(jsonPath("$.rows[0].cells[0].boxes[0].configuration.rows[2].cells[0].fields", hasSize(1)))
            .andExpect(jsonPath(firstConfigurationCell + ".fields[2].metadata", is("dc.contributor.author")))
            .andExpect(jsonPath(firstConfigurationCell + ".fields[2].label", is("Authors")))
            .andExpect(jsonPath(firstConfigurationCell + ".fields[2].rendering", is("table")))
            .andExpect(jsonPath(firstConfigurationCell + ".fields[2].styleLabel", is("col-6")))
            .andExpect(jsonPath(firstConfigurationCell + ".fields[2].styleValue", is("col-6")))
            .andExpect(jsonPath(firstConfigurationCell + ".fields[2].metadataGroup.leading",
                is("dc.contributor.author")))
            .andExpect(jsonPath(firstConfigurationCell + ".fields[2].metadataGroup.elements", hasSize(2)))
            .andExpect(jsonPath(firstConfigurationCell + ".fields[2].metadataGroup.elements[1].metadata",
                is("oairecerif.author.affiliation")));
    }

    @Test
    public void testGetTabWithMetricsBox() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create entity type Publication
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();

        // Create boxes
        DynamicLayoutBoxBuilder.createBuilder(context, eType, DynamicLayoutBoxTypes.METRICS.name(), true, true)
            .withShortname("box-shortname-one")
            .build();
        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eType,
            DynamicLayoutBoxTypes.METRICS.name(), true, true)
            .withShortname("box-shortname-two")
            .withMaxColumns(2)
            .build();
        // Add metrics
        DynamicLayoutMetric2BoxBuilder.create(context, box, "metric1", 0).build();
        DynamicLayoutMetric2BoxBuilder.create(context, box, "metric2", 1).build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("TabOne For Person - priority 0")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addBoxIntoNewRow(box)
            .build();

        DynamicLayoutBoxBuilder.createBuilder(context, eType, DynamicLayoutBoxTypes.METRICS.name(), true, true)
            .withShortname("box-shortname-three")
            .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/" + tab.getID()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.id", is(tab.getID())))
            .andExpect(jsonPath("$.rows", hasSize(1)))
            .andExpect(jsonPath("$.rows[0].style").doesNotExist())
            .andExpect(jsonPath("$.rows[0].cells", hasSize(1)))
            .andExpect(jsonPath("$.rows[0].cells[0].style").doesNotExist())
            .andExpect(jsonPath("$.rows[0].cells[0].boxes", hasSize(1)))
            .andExpect(jsonPath("$.rows[0].cells[0].boxes[0].configuration.maxColumns", Matchers.is(2)))
            .andExpect(jsonPath("$.rows[0].cells[0].boxes[0].configuration.metrics", hasSize(2)))
            .andExpect(jsonPath("$.rows[0].cells[0].boxes[0].configuration.metrics[0]", Matchers.is("metric1")))
            .andExpect(jsonPath("$.rows[0].cells[0].boxes[0].configuration.metrics[1]", Matchers.is("metric2")));
    }

    @Test
    public void testGetTabWithRelationBox() throws Exception {
        context.turnOffAuthorisationSystem();
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();

        DynamicLayoutBoxBuilder.createBuilder(context, eType, DynamicLayoutBoxTypes.RELATION.name(), true, true)
            .withShortname("box-shortname-one")
            .build();
        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eType,
            DynamicLayoutBoxTypes.RELATION.name(), true, true)
            .withShortname("authors")
            .build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("TabOne For Person - priority 0")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addBoxIntoNewRow(box)
            .build();

        DynamicLayoutBoxBuilder.createBuilder(context, eType, DynamicLayoutBoxTypes.RELATION.name(), true, true)
            .withShortname("box-shortname-three")
            .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/" + tab.getID()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.id", is(tab.getID())))
            .andExpect(jsonPath("$.rows", hasSize(1)))
            .andExpect(jsonPath("$.rows[0].style").doesNotExist())
            .andExpect(jsonPath("$.rows[0].cells", hasSize(1)))
            .andExpect(jsonPath("$.rows[0].cells[0].style").doesNotExist())
            .andExpect(jsonPath("$.rows[0].cells[0].boxes", hasSize(1)))
            .andExpect(jsonPath("$.rows[0].cells[0].boxes[0].configuration.discovery-configuration",
                is("RELATION.Publication.authors")));
    }

    @Test
    public void findByItemTabsWithCustomSecurityLayoutAnonynousTest() throws Exception {
        configurationService.setProperty("plugin.named.org.dspace.content.authority.ChoiceAuthority",
            new String[] {
                "org.dspace.content.authority.EPersonAuthority = EPersonAuthority",
                "org.dspace.content.authority.GroupAuthority = GroupAuthority"
            });
        configurationService.setProperty("choices.plugin.dspace.policy.eperson", "EPersonAuthority");
        configurationService.setProperty("choices.plugin.dspace.policy.group", "GroupAuthority");
        configurationService.setProperty("authority.controlled.dspace.policy.eperson", "true");
        configurationService.setProperty("authority.controlled.dspace.policy.group", "true");
        pluginService.clearNamedPluginClasses();
        choiceAuthorityService.clearCache();
        metadataAuthorityService.clearCache();

        context.turnOffAuthorisationSystem();

        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();

        EPerson userA = EPersonBuilder.createEPerson(context)
                                      .withNameInMetadata("Mykhaylo", "Boychuk")
                                      .withEmail("user.a@example.com")
                                      .withPassword(password)
                                      .build();

        EPerson userB = EPersonBuilder.createEPerson(context)
                                      .withNameInMetadata("Volodyner", "Chornenkiy")
                                      .withEmail("user.b@example.com")
                                      .withPassword(password)
                                      .build();

        Group groupA = GroupBuilder.createGroup(context)
                                   .withName("Group A")
                                   .addMember(userB)
                                   .build();

        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();

        Collection col1 = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .build();

        Item item = ItemBuilder.createItem(context, col1)
                               .withTitle("Title Of Item")
                               .withIssueDate("2015-06-25")
                               .withAuthor("Smith, Maria")
                               .withEntityType("Person")
                               .build();

        itemService.addMetadata(context, item, "dc", "description", "abstract", null, "A secured abstract");
        itemService.addMetadata(context, item, "dspace", "policy", "eperson", null, userA.getFullName(),
                                userA.getID().toString(), 600);
        itemService.addMetadata(context, item, "dspace", "policy", "group", null, groupA.getName(),
                                groupA.getID().toString(), 600);

        MetadataField policyEperson = mfss.findByElement(context, "dspace", "policy", "eperson");
        MetadataField policyGroup = mfss.findByElement(context, "dspace", "policy", "group");

        MetadataField abs = mfss.findByElement(context, "dc", "description", "abstract");
        MetadataField title = mfss.findByElement(context, "dc", "title", null);

        DynamicLayoutBox box1 = DynamicLayoutBoxBuilder.createBuilder(context, eType, true, true)
                                                 .withShortname("box-shortname-one")
                                                 .withSecurity(LayoutSecurity.CUSTOM_DATA)
                                                 .addMetadataSecurityField(policyEperson)
                                                 .addMetadataSecurityField(policyGroup)
                                                 .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, abs, 0, 0)
                              .withLabel("LABEL ABS")
                              .withRendering("RENDERIGN ABS")
                              .withRowStyle("STYLE")
                              .withBox(box1)
                              .build();

        DynamicLayoutBox box2 = DynamicLayoutBoxBuilder.createBuilder(context, eType, true, true)
                                                 .withShortname("box-shortname-two")
                                                 .withSecurity(LayoutSecurity.PUBLIC)
                                                 .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, title, 0, 0)
                              .withLabel("LABEL TITLE")
                              .withRendering("RENDERIGN TITLE")
                              .withRowStyle("STYLE")
                              .withBox(box2)
                              .build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
                            .withShortName("TabOne For Person - priority 0")
                            .withHeader("New Tab header")
                            .addBoxIntoNewRow(box1)
                            .addBoxIntoNewRow(box2)
                            .withSecurity(LayoutSecurity.PUBLIC)
                            .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/search/findByItem")
                           .param("uuid", item.getID().toString()))
                           .andExpect(status().isOk())
                           .andExpect(content().contentType(contentType))
                           .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                           .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
                           .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", hasSize(1)))
                           .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(box2))))
                           .andExpect(jsonPath("$._embedded.tabs[0].rows[1]").doesNotExist());

        String tokenUserA = getAuthToken(userA.getEmail(), password);
        getClient(tokenUserA).perform(get("/api/layout/tabs/search/findByItem")
                           .param("uuid", item.getID().toString()))
                           .andExpect(status().isOk())
                           .andExpect(content().contentType(contentType))
                           .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                           .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
                           .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", hasSize(1)))
                           .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(box1))))
                           .andExpect(jsonPath("$._embedded.tabs[0].rows[1].cells[0].boxes", hasSize(1)))
                           .andExpect(jsonPath("$._embedded.tabs[0].rows[1].cells[0].boxes", contains(matchBox(box2))));
    }

    @Test
    public void findThumbnailUsingLayoutTabBoxConfiguration() throws Exception {
        context.turnOffAuthorisationSystem();
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        // Setting up configuration for dc.type = logo with rendering thumbnail
        MetadataField metadataField = mfss.findByElement(context, "dc", "type", null);

        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eType,
            DynamicLayoutBoxTypes.RELATION.name(), true, true)
            .withShortname("description-test")
            .withSecurity(LayoutSecurity.PUBLIC)
            .build();
        DynamicLayoutField field =
            DynamicLayoutFieldBuilder.createBistreamField(context, metadataField, "ORIGINAL", 0, 0, 0)
            .withRendering("thumbnail")
            .withBox(box)
            .build();
        ((DynamicLayoutFieldBitstream)field).setMetadataValue("logo");
        DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("TabOne")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addBoxIntoNewRow(box)
            .build();

        Community testCommunity = CommunityBuilder.createCommunity(context).build();
        Collection testCollection = CollectionBuilder.createCollection(context, testCommunity).build();
        Item item = ItemBuilder.createItem(context, testCollection).withEntityType("Publication").build();

        Bundle original = BundleBuilder.createBundle(context, item).withName("ORIGINAL").build();

        org.dspace.content.Bitstream bitstream0 = BitstreamBuilder
            .createBitstream(context, original, InputStream.nullInputStream()).withType("other").build();
        org.dspace.content.Bitstream bitstream1 = BitstreamBuilder
            .createBitstream(context, original, InputStream.nullInputStream()).withType("other").build();
        org.dspace.content.Bitstream bitstream2 = BitstreamBuilder
            .createBitstream(context, original, InputStream.nullInputStream())
            .withType("Logo").withMimeType("image/png").build();

        original.setPrimaryBitstreamID(bitstream0);

        context.restoreAuthSystemState();

        getClient().perform(get("/api/core/items/" + item.getID() + "/thumbnail"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.id", is(bitstream2.getID().toString())))
            .andExpect(jsonPath("$.id", not(bitstream0.getID().toString())))
            .andExpect(jsonPath("$.id", not(bitstream1.getID().toString())))
            .andExpect(jsonPath("$.uuid", is(bitstream2.getID().toString())))
            .andExpect(jsonPath("$.uuid", not(bitstream0.getID().toString())))
            .andExpect(jsonPath("$.uuid", not(bitstream1.getID().toString())))
            .andExpect(jsonPath("$.metadata.['dc.type'][0].value", is("Logo")))
            .andExpect(jsonPath("$.bundleName", is("ORIGINAL")))
            .andExpect(jsonPath("$.type", is("bitstream")))
            .andExpect(jsonPath("$.name", is(bitstream2.getName())));

    }

    @Test
    public void thumbnailFieldsOfRestrictedBoxesAreIgnoredForUnauthorizedUsers() throws Exception {
        context.turnOffAuthorisationSystem();
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        MetadataField metadataField = mfss.findByElement(context, "dc", "type", null);

        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eType,
            DynamicLayoutBoxTypes.RELATION.name(), true, true)
            .withShortname("restricted-thumbnail")
            .withSecurity(LayoutSecurity.ADMINISTRATOR)
            .build();
        DynamicLayoutField field =
            DynamicLayoutFieldBuilder.createBistreamField(context, metadataField, "ORIGINAL", 0, 0, 0)
            .withRendering("thumbnail")
            .withBox(box)
            .build();
        ((DynamicLayoutFieldBitstream) field).setMetadataValue("logo");
        DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("TabOne")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .addBoxIntoNewRow(box)
            .build();

        Community testCommunity = CommunityBuilder.createCommunity(context).build();
        Collection testCollection = CollectionBuilder.createCollection(context, testCommunity).build();
        Item item = ItemBuilder.createItem(context, testCollection).withEntityType("Publication").build();
        Bundle original = BundleBuilder.createBundle(context, item).withName("ORIGINAL").build();
        BitstreamBuilder.createBitstream(context, original, InputStream.nullInputStream()).withType("other").build();
        org.dspace.content.Bitstream logo = BitstreamBuilder
            .createBitstream(context, original, InputStream.nullInputStream())
            .withType("Logo").withMimeType("image/png").build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/core/items/" + item.getID() + "/thumbnail"))
            .andExpect(status().isNoContent());

        getClient(getAuthToken(admin.getEmail(), password))
            .perform(get("/api/core/items/" + item.getID() + "/thumbnail"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.uuid", is(logo.getID().toString())));
    }

    @Test
    public void excludeThumbnailNegativeMetadataValueMatcherTabBoxConfiguration() throws Exception {
        context.turnOffAuthorisationSystem();
        EntityType eType =
            EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();
        // Setting up configuration for dc.type = logo with rendering thumbnail
        MetadataField metadataField =
            mfss.findByElement(context, "dc", "type", null);

        DynamicLayoutBox box =
            DynamicLayoutBoxBuilder.createBuilder(context, eType, true, false)
                                .withShortname("researcherprofile")
                                .withSecurity(LayoutSecurity.PUBLIC)
                                .build();

        DynamicLayoutField field =
            DynamicLayoutFieldBuilder.createBistreamField(context, metadataField, "ORIGINAL", 0, 0, 0)
                                  .withRendering("thumbnail")
                                  .withBox(box)
                                  .build();

        // filter out bitstreams with "personal picture" as dc.type
        ((DynamicLayoutFieldBitstream)field).setMetadataValue("!personal picture");

        DynamicLayoutTab tab =
            DynamicLayoutTabBuilder.createTab(context, eType, 0)
                                .withShortName("otherinfo")
                                .withSecurity(LayoutSecurity.PUBLIC)
                                .withHeader("Other")
                                .addBoxIntoNewRow(box)
                                .build();

        Community community = CommunityBuilder.createCommunity(context).build();
        Collection personCollection = CollectionBuilder.createCollection(context, community).build();
        Item item = ItemBuilder.createItem(context, personCollection).withEntityType("Person").build();

        Bundle original = BundleBuilder.createBundle(context, item).withName("ORIGINAL").build();

        org.dspace.content.Bitstream bitstream0 =
            BitstreamBuilder.createBitstream(context, original, InputStream.nullInputStream())
                            .withType("logo")
                            .build();

        original.setPrimaryBitstreamID(bitstream0);

        context.commit();
        context.restoreAuthSystemState();

        item = context.reloadEntity(item);

        getClient().perform(get("/api/layout/tabs/search/findByItem")
                                .param("uuid", item.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                   .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(box))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[1]").doesNotExist());

        context.turnOffAuthorisationSystem();

        original = context.reloadEntity(original);
        org.dspace.content.Bitstream bitstream1 =
            BitstreamBuilder.createBitstream(context, original, InputStream.nullInputStream())
                            .withType("personal picture")
                            .build();
        original.setPrimaryBitstreamID(bitstream1);

        context.commit();
        context.restoreAuthSystemState();

        item = context.reloadEntity(item);

        getClient().perform(get("/api/layout/tabs/search/findByItem")
                                .param("uuid", item.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                   .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(box))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[1]").doesNotExist());

        context.turnOffAuthorisationSystem();

        bitstream0 = context.reloadEntity(bitstream0);

        bitstreamService.delete(context, bitstream0);

        context.commit();
        context.restoreAuthSystemState();

        context.reloadEntity(item);

        getClient().perform(get("/api/layout/tabs/search/findByItem")
                                .param("uuid", item.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", Matchers.is(0)))
                   .andExpect(jsonPath("$._embedded.tabs").doesNotExist());

    }

    @Test
    public void excludeThumbnailNegativeMetadataValueMatcherTabMultiBoxConfiguration() throws Exception {
        context.turnOffAuthorisationSystem();
        EntityType eType =
            EntityTypeBuilder.createEntityTypeBuilder(context, "Person").build();
        // Setting up configuration for dc.type = logo with rendering thumbnail
        MetadataField dcType =
            mfss.findByElement(context, "dc", "type", null);
        MetadataField dcTitle =
            mfss.findByElement(context, "dc", "title", null);

        DynamicLayoutBox thumbnailBox =
            DynamicLayoutBoxBuilder.createBuilder(context, eType, true, false)
                                .withShortname("researcherprofile")
                                .withSecurity(LayoutSecurity.PUBLIC)
                                .build();
        DynamicLayoutBox titleBox =
            DynamicLayoutBoxBuilder.createBuilder(context, eType, true, false)
                                .withShortname("title")
                                .withSecurity(LayoutSecurity.PUBLIC)
                                .build();

        DynamicLayoutField thumbnailField =
            DynamicLayoutFieldBuilder.createBistreamField(context, dcType, "ORIGINAL", 0, 0, 0)
                                  .withRendering("thumbnail")
                                  .withBox(thumbnailBox)
                                  .build();

        // filter out bitstreams with "personal picture" as dc.type
        ((DynamicLayoutFieldBitstream)thumbnailField).setMetadataValue("!personal picture");

        DynamicLayoutField titleField =
            DynamicLayoutFieldBuilder.createMetadataField(context, dcTitle, 0, 0)
                                  .withRendering("heading")
                                  .withBox(titleBox)
                                  .build();

        DynamicLayoutTab tab =
            DynamicLayoutTabBuilder.createTab(context, eType, 0)
                                .withShortName("otherinfo")
                                .withSecurity(LayoutSecurity.PUBLIC)
                                .withHeader("Other")
                                .addBoxIntoNewRow(thumbnailBox)
                                .addBoxIntoNewRow(titleBox)
                                .build();

        Community community = CommunityBuilder.createCommunity(context).build();
        Collection personCollection = CollectionBuilder.createCollection(context, community).build();
        Item item =
            ItemBuilder.createItem(context, personCollection)
                       .withEntityType("Person")
                       .withTitle("Custom Person")
                       .build();

        Bundle original =
            BundleBuilder.createBundle(context, item)
                         .withName("ORIGINAL")
                         .build();

        org.dspace.content.Bitstream bitstream0 =
            BitstreamBuilder.createBitstream(context, original, InputStream.nullInputStream())
                            .withType("personal picture")
                            .build();

        original.setPrimaryBitstreamID(bitstream0);

        context.commit();
        context.restoreAuthSystemState();

        item = context.reloadEntity(item);

        getClient().perform(get("/api/layout/tabs/search/findByItem")
                                .param("uuid", item.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                   .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes",
                                       not(contains(matchBox(thumbnailBox), matchBox(titleBox)))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(titleBox))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[1]").doesNotExist());
    }

    @Test
    public void testFindByItemWithAlternativeTabs() throws Exception {
        context.turnOffAuthorisationSystem();

        MetadataSchema schema = mdss.find(context, "person");
        MetadataField firstName = mfss.findByElement(context, schema, "givenName", null);
        Group adminGroup = groupService.findByName(context, Group.ADMIN);
        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();
        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .build();
        // Create entity Type
        EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
                         .build();
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Person")
                                               .build();
        // Create new person item
        Item item = ItemBuilder.createItem(context, collection)
                               .withPersonIdentifierFirstName("Danilo")
                               .withPersonIdentifierLastName("Di Nuzzo")
                               .withEntityType(eTypePer.getLabel())
                               .build();

        DynamicLayoutBox boxOne = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
                                                   .withShortname("Box shortname 1")
                                                   .withSecurity(LayoutSecurity.PUBLIC)
                                                   .withContainer(false)
                                                   .build();

        DynamicLayoutBox boxTwo = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
                                                   .withShortname("Box shortname 2")
                                                   .withSecurity(LayoutSecurity.PUBLIC)
                                                   .withContainer(false)
                                                   .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, firstName, 0, 1)
                              .withLabel("GIVEN NAME")
                              .withRendering("TEXT")
                              .withBox(boxOne)
                              .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, firstName, 0, 1)
                              .withLabel("GIVEN NAME")
                              .withRendering("TEXT")
                              .withBox(boxTwo)
                              .build();

        // add boxOne to tabOne, the ADMINISTRATOR-only alternative tab for tabTwo
        DynamicLayoutTab tabOne =
            DynamicLayoutTabBuilder.createTab(context, eTypePer, 0)
                                .withShortName("TabOne For Person - priority 0")
                                .withSecurity(LayoutSecurity.ADMINISTRATOR)
                                .withHeader("New Tab header")
                                .addBoxIntoNewRow(boxOne, "rowTwoStyle", "cellOfRowTwoStyle")
                                .build();

        // add boxTwo to tabTwo
        DynamicLayoutTab tabTwo =
            DynamicLayoutTabBuilder.createTab(context, eTypePer, 0)
                                .withShortName("Tab2 For Person - priority 0")
                                .withSecurity(LayoutSecurity.CUSTOM_DATA)
                                .withHeader("New Tab2 header")
                                .addBoxIntoNewRow(boxTwo, "rowTwoStyle2", "cellOfRowTwoStyle2")
                                .addTab2SecurityGroups(adminGroup, tabOne)
                                .build();

        context.restoreAuthSystemState();

        // admin user will see two tabs
        getClient(getAuthToken(admin.getEmail(), password))
            .perform(get("/api/layout/tabs/search/findByItem")
                .param("uuid", item.getID().toString()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.page.totalElements", is(2)))
            .andExpect(jsonPath("$._embedded.tabs[0].id", is(tabOne.getID())))
            .andExpect(jsonPath("$._embedded.tabs[0].shortname", is("TabOne For Person - priority 0")))
            .andExpect(jsonPath("$._embedded.tabs[0].header", is("New Tab header")))
            .andExpect(jsonPath("$._embedded.tabs[0].security", is(LayoutSecurity.ADMINISTRATOR.getValue())))
            .andExpect(jsonPath("$._embedded.tabs[0].rows", hasSize(1)))
            .andExpect(jsonPath("$._embedded.tabs[1].id", is(tabTwo.getID())))
            .andExpect(jsonPath("$._embedded.tabs[1].shortname", is("Tab2 For Person - priority 0")))
            .andExpect(jsonPath("$._embedded.tabs[1].header", is("New Tab2 header")))
            .andExpect(jsonPath("$._embedded.tabs[1].security", is(LayoutSecurity.CUSTOM_DATA.getValue())))
            .andExpect(jsonPath("$._embedded.tabs[1].rows", hasSize(1)));

        // anonymous user cannot access tabTwo; the alternative tabOne is ADMINISTRATOR-only,
        // so after the finding #8 fix it must NOT be leaked either (no tabs returned)
        getClient().perform(get("/api/layout/tabs/search/findByItem")
                       .param("uuid", item.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", is(1)))
                   .andExpect(jsonPath("$._embedded.tabs[0].id", is(tabOne.getID())))
                   .andExpect(jsonPath("$._embedded.tabs[0].shortname", is("TabOne For Person - priority 0")))
                   .andExpect(jsonPath("$._embedded.tabs[0].header", is("New Tab header")))
                   .andExpect(jsonPath("$._embedded.tabs[0].security", is(LayoutSecurity.ADMINISTRATOR.getValue())))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].style", is("rowTwoStyle")))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].style", is("cellOfRowTwoStyle")))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(boxOne))));
    }

    @Test
    public void testFindByItemWithAlternativeBoxes() throws Exception {
        context.turnOffAuthorisationSystem();

        MetadataSchema schema = mdss.find(context, "person");
        MetadataField firstName = mfss.findByElement(context, schema, "givenName", null);
        Group adminGroup = groupService.findByName(context, Group.ADMIN);
        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();
        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .build();
        // Create entity Type
        EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
                         .build();
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Person")
                                               .build();
        // Create new person item
        Item item = ItemBuilder.createItem(context, collection)
                               .withPersonIdentifierFirstName("Danilo")
                               .withPersonIdentifierLastName("Di Nuzzo")
                               .withEntityType(eTypePer.getLabel())
                               .build();

        DynamicLayoutBox boxOne = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
                                                   .withShortname("Box shortname 1")
                                                   .withSecurity(LayoutSecurity.PUBLIC)
                                                   .withContainer(false)
                                                   .build();

        // add boxOne as alternative to boxTwo
        DynamicLayoutBox boxTwo = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
                                                   .withShortname("Box shortname 2")
                                                   .withSecurity(LayoutSecurity.CUSTOM_DATA)
                                                   .withContainer(false)
                                                   .addBox2SecurityGroups(adminGroup, boxOne)
                                                   .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, firstName, 0, 1)
                              .withLabel("GIVEN NAME")
                              .withRendering("TEXT")
                              .withBox(boxOne)
                              .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, firstName, 0, 1)
                              .withLabel("GIVEN NAME")
                              .withRendering("TEXT")
                              .withBox(boxTwo)
                              .build();

        // add boxTwo to tab
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eTypePer, 0)
                                                .withShortName("TabOne For Person - priority 0")
                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                .withHeader("New Tab header")
                                                .withLeading(true)
                                                .addBoxIntoNewRow(boxTwo, "rowTwoStyle", "cellOfRowTwoStyle")
                                                .build();

        context.restoreAuthSystemState();

        // admin user will see boxTwo
        getClient(getAuthToken(admin.getEmail(), password))
            .perform(get("/api/layout/tabs/search/findByItem")
                .param("uuid", item.getID().toString()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$._embedded.tabs[0].id", is(tab.getID())))
            .andExpect(jsonPath("$._embedded.tabs[0].shortname", is("TabOne For Person - priority 0")))
            .andExpect(jsonPath("$._embedded.tabs[0].header", is("New Tab header")))
            .andExpect(jsonPath("$._embedded.tabs[0].leading", is(true)))
            .andExpect(jsonPath("$._embedded.tabs[0].security", is(LayoutSecurity.PUBLIC.getValue())))
            .andExpect(jsonPath("$._embedded.tabs[0].rows", hasSize(1)))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].style", is("rowTwoStyle")))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells", hasSize(1)))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].style", is("cellOfRowTwoStyle")))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(boxTwo))));

        // anonymous user will see boxOne
        getClient().perform(get("/api/layout/tabs/search/findByItem")
                       .param("uuid", item.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$._embedded.tabs[0].id", is(tab.getID())))
                   .andExpect(jsonPath("$._embedded.tabs[0].shortname", is("TabOne For Person - priority 0")))
                   .andExpect(jsonPath("$._embedded.tabs[0].header", is("New Tab header")))
                   .andExpect(jsonPath("$._embedded.tabs[0].leading", is(true)))
                   .andExpect(jsonPath("$._embedded.tabs[0].security", is(LayoutSecurity.PUBLIC.getValue())))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].style", is("rowTwoStyle")))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells", hasSize(1)))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].style", is("cellOfRowTwoStyle")))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(boxOne))));
    }

    /**
     * Verifies that when a user cannot access a tab, the fallback alternative tab is only
     * returned if the same user can access it too. A non-public
     * alternative tab must never be leaked to an unauthorized user.
     *
     * @throws Exception if an error occurs
     */
    @Test
    public void testFindByItemAlternativeTabRespectsAccess() throws Exception {
        context.turnOffAuthorisationSystem();

        MetadataSchema schema = mdss.find(context, "person");
        MetadataField firstName = mfss.findByElement(context, schema, "givenName", null);
        Group adminGroup = groupService.findByName(context, Group.ADMIN);
        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();
        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .build();
        // Create entity Type
        EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
                         .build();
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Person")
                                               .build();
        // Create new person item
        Item item = ItemBuilder.createItem(context, collection)
                               .withPersonIdentifierFirstName("Danilo")
                               .withPersonIdentifierLastName("Di Nuzzo")
                               .withEntityType(eTypePer.getLabel())
                               .build();

        DynamicLayoutBox boxOne = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
                                                         .withShortname("Box shortname 1")
                                                         .withSecurity(LayoutSecurity.PUBLIC)
                                                         .withContainer(false)
                                                         .build();

        DynamicLayoutBox boxTwo = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
                                                         .withShortname("Box shortname 2")
                                                         .withSecurity(LayoutSecurity.PUBLIC)
                                                         .withContainer(false)
                                                         .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, firstName, 0, 1)
                                 .withLabel("GIVEN NAME")
                                 .withRendering("TEXT")
                                 .withBox(boxOne)
                                 .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, firstName, 0, 1)
                                 .withLabel("GIVEN NAME")
                                 .withRendering("TEXT")
                                 .withBox(boxTwo)
                                 .build();

        // the alternative tab is ADMINISTRATOR-only and must not be exposed to anonymous users
        DynamicLayoutTab adminTab =
            DynamicLayoutTabBuilder.createTab(context, eTypePer, 0)
                                   .withShortName("Administrator alternative tab")
                                   .withSecurity(LayoutSecurity.ADMINISTRATOR)
                                   .withHeader("Administrator Tab header")
                                   .addBoxIntoNewRow(boxOne, "rowTwoStyle", "cellOfRowTwoStyle")
                                   .build();

        DynamicLayoutTab restrictedTab =
            DynamicLayoutTabBuilder.createTab(context, eTypePer, 0)
                                   .withShortName("Restricted tab - priority 0")
                                   .withSecurity(LayoutSecurity.CUSTOM_DATA)
                                   .withHeader("Restricted Tab header")
                                   .addBoxIntoNewRow(boxTwo, "rowTwoStyle2", "cellOfRowTwoStyle2")
                                   .addTab2SecurityGroups(adminGroup, adminTab)
                                   .build();

        context.restoreAuthSystemState();

        // admin user will see both tabs
        getClient(getAuthToken(admin.getEmail(), password))
            .perform(get("/api/layout/tabs/search/findByItem")
                         .param("uuid", item.getID().toString()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.page.totalElements", is(2)))
            .andExpect(jsonPath("$._embedded.tabs[0].id", is(adminTab.getID())))
            .andExpect(jsonPath("$._embedded.tabs[1].id", is(restrictedTab.getID())));

        // anonymous user cannot access restrictedTab and must NOT see the ADMINISTRATOR alternative either
        getClient().perform(get("/api/layout/tabs/search/findByItem")
                                .param("uuid", item.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", is(0)))
                   .andExpect(jsonPath("$._embedded.tabs").doesNotExist());
    }

    /**
     * Verifies that when a user cannot access a box, the fallback alternative box is only
     * returned if the same user can access it too (review finding #9). A non-public
     * alternative box must never be leaked to an unauthorized user.
     *
     * @throws Exception if an error occurs
     */
    @Test
    public void testFindByItemAlternativeBoxRespectsAccess() throws Exception {
        context.turnOffAuthorisationSystem();

        MetadataSchema schema = mdss.find(context, "person");
        MetadataField firstName = mfss.findByElement(context, schema, "givenName", null);
        Group adminGroup = groupService.findByName(context, Group.ADMIN);
        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();
        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .build();
        // Create entity Type
        EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
                         .build();
        EntityType eTypePer = EntityTypeBuilder.createEntityTypeBuilder(context, "Person")
                                               .build();
        // Create new person item
        Item item = ItemBuilder.createItem(context, collection)
                               .withPersonIdentifierFirstName("Danilo")
                               .withPersonIdentifierLastName("Di Nuzzo")
                               .withEntityType(eTypePer.getLabel())
                               .build();

        // the alternative box is ADMINISTRATOR-only and must not be exposed to anonymous users
        DynamicLayoutBox adminBox = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
                                                   .withShortname("Administrator alternative box")
                                                   .withSecurity(LayoutSecurity.ADMINISTRATOR)
                                                   .withContainer(false)
                                                   .build();

        // add adminBox as alternative to the restricted box
        DynamicLayoutBox restrictedBox = DynamicLayoutBoxBuilder.createBuilder(context, eTypePer, false, false)
                                                   .withShortname("Restricted box")
                                                   .withSecurity(LayoutSecurity.CUSTOM_DATA)
                                                   .withContainer(false)
                                                   .addBox2SecurityGroups(adminGroup, adminBox)
                                                   .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, firstName, 0, 1)
                              .withLabel("GIVEN NAME")
                              .withRendering("TEXT")
                              .withBox(adminBox)
                              .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, firstName, 0, 1)
                              .withLabel("GIVEN NAME")
                              .withRendering("TEXT")
                              .withBox(restrictedBox)
                              .build();

        // add restrictedBox to a public tab
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eTypePer, 0)
                                                .withShortName("TabOne For Person - priority 0")
                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                .withHeader("New Tab header")
                                                .withLeading(true)
                                                .addBoxIntoNewRow(restrictedBox, "rowTwoStyle", "cellOfRowTwoStyle")
                                                .build();

        context.restoreAuthSystemState();

        // admin user will see the restricted box
        getClient(getAuthToken(admin.getEmail(), password))
            .perform(get("/api/layout/tabs/search/findByItem")
                .param("uuid", item.getID().toString()))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$._embedded.tabs[0].id", is(tab.getID())))
            .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(restrictedBox))));

        // anonymous user cannot access restrictedBox and must NOT see the ADMINISTRATOR alternative either;
        // the tab therefore has no visible boxes and is filtered out entirely
        getClient().perform(get("/api/layout/tabs/search/findByItem")
                       .param("uuid", item.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", is(0)))
                   .andExpect(jsonPath("$._embedded.tabs").doesNotExist());
    }

    @Test
    public void findByItemWithAttachment() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();
        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .build();
        // Create entity Type
        EntityType entityType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
                                                 .build();

        // Create new Publication item
        Item item = ItemBuilder.createItem(context, collection)
                               .withTitle("test item")
                               .withEntityType(entityType.getLabel())
                               .withFulltext("simple-article.pdf", "/local/path/simple-article.pdf",
                                   simpleArticle.getInputStream())
                               .build();
        MetadataSchema schema = mdss.find(context, "dc");
        MetadataField title = mfss.findByElement(context, schema, "title", null);

        // Create tabs for Publication Entity
        DynamicLayoutBox boxOne = DynamicLayoutBoxBuilder.createBuilder(context, entityType, false, false)
                                                   .withShortname("Box shortname 1")
                                                   .withSecurity(LayoutSecurity.PUBLIC)
                                                   .withContainer(false)
                                                   .build();

        DynamicLayoutFieldBuilder.createMetadataField(context, title, 0, 1)
                              .withLabel("TITLE")
                              .withRendering("TEXT")
                              .withBox(boxOne)
                              .build();

        DynamicLayoutField attachField =
            DynamicLayoutFieldBuilder.createBistreamField(context, null, "ORIGINAL", 1, 0, 0)
                                                            .withLabel("ADVANCED ATTACHMENT")
                                                            .withRendering("advancedattachment")
                                                            .withBox(boxOne)
                                                            .build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, entityType, 0)
                                                .withShortName("TabOne For Publication - priority 0")
                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                .withHeader("New Tab header")
                                                .addBoxIntoNewRow(boxOne)
                                                .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/search/findByItem").param("uuid", item.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                   .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(boxOne))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.rows", hasSize(2)))
                   .andExpect(jsonPath(
                       "$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.rows[1].cells[0].fields[0]",
                       allOf(
                       hasJsonPath("$.label", is("ADVANCED ATTACHMENT")),
                       hasJsonPath("$.rendering", is( "advancedattachment")),
                       hasJsonPath("$.fieldType", is("BITSTREAM")),
                       hasJsonPath("$.bitstream.bundle", is( "ORIGINAL")))));

    }

    @Test
    public void findByItemWithoutAttachment() throws Exception {
        context.turnOffAuthorisationSystem();
        // Create new community
        Community community = CommunityBuilder.createCommunity(context)
                                              .withName("Test Community")
                                              .withTitle("Title test community")
                                              .build();
        // Create new collection
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("Test Collection")
                                                 .build();
        // Create entity Type
        EntityType entityType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication")
                                                 .build();

        // Create new person item
        Item item = ItemBuilder.createItem(context, collection)
                               .withTitle("test item")
                               .withEntityType(entityType.getLabel())
                               .build();
        MetadataSchema schema = mdss.find(context, "dc");
        MetadataField title = mfss.findByElement(context, schema, "title", null);

        // Create tabs for Publication Entity
        DynamicLayoutBox boxOne = DynamicLayoutBoxBuilder.createBuilder(context, entityType, false, false)
                                                   .withShortname("Box shortname 1")
                                                   .withSecurity(LayoutSecurity.PUBLIC)
                                                   .withContainer(false)
                                                   .build();
        DynamicLayoutFieldBuilder.createMetadataField(context, title, 0, 1)
                              .withLabel("TITLE")
                              .withRendering("TEXT")
                              .withBox(boxOne)
                              .build();

        DynamicLayoutFieldBuilder.createBistreamField(context, null, "ORIGINAL", 1, 0, 1)
                              .withLabel("ADVANCED ATTACHMENT")
                              .withRendering("advancedattachment")
                              .withBox(boxOne)
                              .build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, entityType, 0)
                                                .withShortName("TabOne For Publication - priority 0")
                                                .withSecurity(LayoutSecurity.PUBLIC)
                                                .withHeader("New Tab header")
                                                .addBoxIntoNewRow(boxOne)
                                                .build();

        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/search/findByItem").param("uuid", item.getID().toString()))
                   .andExpect(status().isOk())
                   .andExpect(content().contentType(contentType))
                   .andExpect(jsonPath("$.page.totalElements", Matchers.is(1)))
                   .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tab))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes", contains(matchBox(boxOne))))
                   .andExpect(jsonPath("$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.rows", hasSize(1)))
                   .andExpect(jsonPath(
                       "$._embedded.tabs[0].rows[0].cells[0].boxes[0].configuration.rows[0].cells[0].fields[0]",
                       allOf(
                           hasJsonPath("$.label", not(equalTo("ADVANCED ATTACHMENT"))),
                           hasJsonPath("$.rendering", not(equalTo( "advancedattachment"))),
                           hasJsonPath("$.fieldType", not(equalTo("BITSTREAM"))),
                           hasNoJsonPath("$.bitstream"))));

    }

    @Test
    public void findByItemSecondPageReturnsContent() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context)
            .withName("Test Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, community)
            .withName("Test Collection")
            .build();
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Person")
            .build();
        Item item = ItemBuilder.createItem(context, collection)
            .withPersonIdentifierFirstName("Danilo")
            .withPersonIdentifierLastName("Di Nuzzo")
            .withEntityType(eType.getLabel())
            .build();
        MetadataSchema schema = mdss.find(context, "person");
        MetadataField firstName = mfss.findByElement(context, schema, "givenName", null);

        buildTabWithField(eType, firstName, 0, "tab-one");
        buildTabWithField(eType, firstName, 1, "tab-two");
        DynamicLayoutTab tabThree = buildTabWithField(eType, firstName, 2, "tab-three");
        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/search/findByItem")
                .param("uuid", item.getID().toString())
                .param("page", "1")
                .param("size", "2"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.page.totalElements", Matchers.is(3)))
            .andExpect(jsonPath("$.page.totalPages", Matchers.is(2)))
            .andExpect(jsonPath("$.page.number", Matchers.is(1)))
            .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tabThree))));
    }

    @Test
    public void findByItemPaginationReportsFilteredTotal() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context)
            .withName("Test Community")
            .build();
        Collection collection = CollectionBuilder.createCollection(context, community)
            .withName("Test Collection")
            .build();
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Person")
            .build();
        Item item = ItemBuilder.createItem(context, collection)
            .withPersonIdentifierFirstName("Danilo")
            .withPersonIdentifierLastName("Di Nuzzo")
            .withEntityType(eType.getLabel())
            .build();
        MetadataSchema schema = mdss.find(context, "person");
        MetadataField firstName = mfss.findByElement(context, schema, "givenName", null);
        MetadataField provenance = mfss.findByElement(context, schema, "description", "provenance");

        buildTabWithField(eType, firstName, 0, "tab-one");
        // a tab with no displayable rows: filtered out before pagination
        DynamicLayoutTabBuilder.createTab(context, eType, 1)
            .withShortName("empty-tab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .addMetadatasecurity(provenance)
            .build();
        DynamicLayoutTab tabThree = buildTabWithField(eType, firstName, 2, "tab-three");
        context.restoreAuthSystemState();

        getClient().perform(get("/api/layout/tabs/search/findByItem")
                .param("uuid", item.getID().toString())
                .param("page", "1")
                .param("size", "1"))
            .andExpect(status().isOk())
            .andExpect(content().contentType(contentType))
            .andExpect(jsonPath("$.page.totalElements", Matchers.is(2)))
            .andExpect(jsonPath("$.page.totalPages", Matchers.is(2)))
            .andExpect(jsonPath("$.page.number", Matchers.is(1)))
            .andExpect(jsonPath("$._embedded.tabs", contains(matchTab(tabThree))));
    }

    private DynamicLayoutTab buildTabWithField(EntityType eType, MetadataField field, int priority, String shortName)
        throws Exception {
        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, eType, false, false)
            .withShortname(shortName + "-box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .build();
        DynamicLayoutFieldBuilder.createMetadataField(context, field, 0, 1)
            .withLabel("LABEL")
            .withRendering("TEXT")
            .withBox(box)
            .build();
        return DynamicLayoutTabBuilder.createTab(context, eType, priority)
            .withShortName(shortName)
            .withSecurity(LayoutSecurity.PUBLIC)
            .addBoxIntoNewRow(box)
            .build();
    }

    private DynamicLayoutTabRest parseJson(String name) throws Exception {
        return new ObjectMapper().readValue(getFileInputStream(name), DynamicLayoutTabRest.class);
    }

    private FileInputStream getFileInputStream(String name) throws FileNotFoundException {
        return new FileInputStream(new File(BASE_TEST_DIR, name));
    }

}