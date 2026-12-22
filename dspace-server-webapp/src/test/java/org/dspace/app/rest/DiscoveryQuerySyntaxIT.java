/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.dspace.app.rest.model.ViewEventRest;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.Item;
import org.dspace.services.ConfigurationService;
import org.dspace.statistics.factory.StatisticsServiceFactory;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Integration tests ensuring that user input to Discovery search and browse cannot inject Solr syntax which
 * reaches beyond the search core (local parameters, nested queries), while ordinary query syntax keeps working.
 */
public class DiscoveryQuerySyntaxIT extends AbstractControllerIntegrationTest {

    /**
     * A join against the statistics core: matches the items viewed from the given IP address.
     */
    private static final String JOIN_STATISTICS = "{!join from=id to=search.resourceid fromIndex=statistics}ip:";

    private static final String SEARCH = "/api/discover/search/objects";

    @Autowired
    private ConfigurationService configurationService;

    private Item item;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        configurationService.setProperty("solr-statistics.autoCommit", false);
        StatisticsServiceFactory.getInstance().getSolrLoggerService().removeIndex("*:*");

        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Community").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Collection")
                                                 .build();
        item = ItemBuilder.createItem(context, collection).withTitle("Public item").withIssueDate("2017-10-17")
                          .build();
        context.restoreAuthSystemState();

        // Record a view of the item (from 127.0.0.1), so the statistics core has a document for it
        ViewEventRest viewEvent = new ViewEventRest();
        viewEvent.setTargetType("item");
        viewEvent.setTargetId(item.getID());
        getClient().perform(post("/api/statistics/viewevents")
                                .content(new ObjectMapper().writeValueAsBytes(viewEvent))
                                .contentType(contentType))
                   .andExpect(status().isCreated());
    }

    @Test
    public void queryWithLocalParametersIsRejected() throws Exception {
        getClient().perform(get(SEARCH).param("query", JOIN_STATISTICS + "127.0.0.1"))
                   .andExpect(status().isBadRequest());
        getClient().perform(get(SEARCH).param("query", "title:public AND {!join from=id to=id}*:*"))
                   .andExpect(status().isBadRequest());
        getClient().perform(get("/api/discover/facets/author").param("query", JOIN_STATISTICS + "127.0.0.1"))
                   .andExpect(status().isBadRequest());
    }

    @Test
    public void queryWithNestedQueryFieldIsRejected() throws Exception {
        getClient().perform(get(SEARCH).param("query", "_query_:\"" + JOIN_STATISTICS + "127.0.0.1\""))
                   .andExpect(status().isBadRequest());
        getClient().perform(get(SEARCH).param("query", "_val_:\"recip(1,1,1,1)\""))
                   .andExpect(status().isBadRequest());
        // The query parser decodes escaped characters in field names
        getClient().perform(get(SEARCH).param("query", "\\_query\\_:\"" + JOIN_STATISTICS + "127.0.0.1\""))
                   .andExpect(status().isBadRequest());
        getClient().perform(get(SEARCH).param("query",
                                              "\\u005fquery\\u005f:\"" + JOIN_STATISTICS + "127.0.0.1\""))
                   .andExpect(status().isBadRequest());
    }

    @Test
    public void ordinaryQuerySyntaxIsAccepted() throws Exception {
        getClient().perform(get(SEARCH).param("query", "dc.title:Public AND (item OR nothing) -dc.title:other"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$._embedded.searchResult.page.totalElements", is(1)));
        getClient().perform(get(SEARCH).param("query", "\"Public item\""))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$._embedded.searchResult.page.totalElements", is(1)));
        getClient().perform(get(SEARCH).param("query", "dc.date.issued:[2017 TO 2018]"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$._embedded.searchResult.page.totalElements", is(1)));
    }

    @Test
    public void rangeFilterIsAccepted() throws Exception {
        getClient().perform(get(SEARCH).param("f.dateIssued", "[2000 TO 2020],equals"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$._embedded.searchResult.page.totalElements", is(1)));
        getClient().perform(get(SEARCH).param("f.dateIssued", "[2018 TO 2020],equals"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$._embedded.searchResult.page.totalElements", is(0)));
    }

    @Test
    public void filterValueLookingLikeARangeCannotInjectANestedQuery() throws Exception {
        // Shaped like a range ("[" ... "TO" ... "]") but adding a nested query: it is searched for as a literal
        // value, so it does not match the item (nor reveal whether the IP address viewed it)
        String value = "[* TO *] AND _query_:\"" + JOIN_STATISTICS + "127.0.0.1\" AND title:[* TO *]";
        getClient().perform(get(SEARCH).param("f.title", value + ",equals"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$._embedded.searchResult.page.totalElements", is(0)));
    }

    @Test
    public void dateBrowseStartsWithCannotEscapeTheRangeBound() throws Exception {
        // Without escaping, the quote closes the bound and "OR *:*" matches every item despite the start in 3000
        getClient().perform(get("/api/discover/browses/dateissued/items")
                                .param("startsWith", "3000\" TO *] OR *:* OR bi_sort_2_sort:[\"3000"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$.page.totalElements", is(0)));
        // An ordinary start date still works
        getClient().perform(get("/api/discover/browses/dateissued/items").param("startsWith", "2017"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$.page.totalElements", is(1)));
        // ... in both sort directions (descending: the bound becomes the end of the given year)
        getClient().perform(get("/api/discover/browses/dateissued/items").param("startsWith", "2017")
                                                                         .param("sort", "default,DESC"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$.page.totalElements", is(1)));
        getClient().perform(get("/api/discover/browses/dateissued/items").param("startsWith", "2016-05")
                                                                         .param("sort", "default,DESC"))
                   .andExpect(status().isOk())
                   .andExpect(jsonPath("$.page.totalElements", is(0)));
    }
}
