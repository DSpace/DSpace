/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.dspace.app.rest.matcher.ScriptMatcher;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.junit.Test;

/**
 * Verifies that the {@code solr-core-management} script cannot be discovered or started through the REST API.
 *
 * <p>The script is registered in the REST context as a {@code SolrCoreExportImportScriptConfiguration} which always
 * denies execution, so it must never appear in the script listing and any attempt to inspect or launch it by name
 * must be forbidden. The script stays fully usable from the command line (see the {@code dspace-api} module).</p>
 *
 * @author Vincenzo Mecca (vins01-4science - vincenzo.mecca at 4science.com)
 */
public class SolrCoreExportImportRestIT extends AbstractControllerIntegrationTest {

    private static final String SCRIPT_NAME = "solr-core-management";
    private static final String SCRIPT_DESCRIPTION = "Unsupported REST solr-core-management script";

    @Test
    public void solrCoreManagementIsNotListedTest() throws Exception {
        String token = getAuthToken(admin.getEmail(), password);

        getClient(token).perform(get("/api/system/scripts").param("size", "100"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$._embedded.scripts", not(hasItem(
                            ScriptMatcher.matchScript(SCRIPT_NAME, SCRIPT_DESCRIPTION)))));
    }

    @Test
    public void solrCoreManagementFindOneIsForbiddenTest() throws Exception {
        String token = getAuthToken(admin.getEmail(), password);

        getClient(token).perform(get("/api/system/scripts/" + SCRIPT_NAME))
                        .andExpect(status().isForbidden());
    }

    @Test
    public void solrCoreManagementFindOneNotAuthenticatedTest() throws Exception {
        getClient().perform(get("/api/system/scripts/" + SCRIPT_NAME))
                   .andExpect(status().isUnauthorized());
    }

    @Test
    public void solrCoreManagementStartProcessIsForbiddenTest() throws Exception {
        String token = getAuthToken(admin.getEmail(), password);

        getClient(token).perform(multipart("/api/system/scripts/" + SCRIPT_NAME + "/processes"))
                        .andExpect(status().isForbidden());
    }
}
