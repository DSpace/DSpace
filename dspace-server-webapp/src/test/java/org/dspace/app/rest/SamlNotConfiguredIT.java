/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.junit.Assert.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.saml2.DSpaceRelyingPartyRegistrationRepository;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

/**
 * Tests that SAML support is not initialized when no SAML relying party is configured, which is the default.
 * See {@link SamlAuthenticationRestControllerIT} for the tests with a configured relying party.
 */
public class SamlNotConfiguredIT extends AbstractControllerIntegrationTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    public void testSamlBeansAreNotRegistered() {
        assertEquals(0, applicationContext.getBeanNamesForType(DSpaceRelyingPartyRegistrationRepository.class).length);
    }

    @Test
    public void testSamlAuthenticateEndpointDoesNotExist() throws Exception {
        getClient().perform(get("/saml2/authenticate/testrp"))
            .andExpect(status().isNotFound());
    }

    @Test
    public void testSamlMetadataEndpointDoesNotExist() throws Exception {
        getClient().perform(get("/saml2/service-provider-metadata/testrp"))
            .andExpect(status().isNotFound());
    }
}
