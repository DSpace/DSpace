/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.saml2;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.apache.commons.configuration2.spring.ConfigurationPropertySource;
import org.dspace.AbstractDSpaceTest;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.junit.Test;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.mock.env.MockEnvironment;

/**
 * Unit tests for {@link SamlRelyingPartyConfiguredCondition}.
 */
public class SamlRelyingPartyConfiguredConditionTest extends AbstractDSpaceTest {

    private final MockEnvironment environment = new MockEnvironment();

    @Test
    public void testNoRelyingPartyConfigured() {
        // This property is set by default in authentication-saml.cfg, so it must not enable SAML.
        environment.setProperty("authentication-saml.relying-party-url", "http://localhost/saml2");

        assertFalse(matches());
    }

    @Test
    public void testRelyingPartyConfiguredWithMetadataUri() {
        environment.setProperty("saml-relying-party.auth0.asserting-party.metadata-uri", "classpath:metadata.xml");

        assertTrue(matches());
    }

    @Test
    public void testRelyingPartyConfiguredWithoutMetadataUri() {
        environment.setProperty("saml-relying-party.my-idp.asserting-party.entity-id", "urn:idp.example.com");

        assertTrue(matches());
    }

    @Test
    public void testRelyingPartyConfiguredInDSpaceConfiguration() {
        ConfigurationService configurationService = DSpaceServicesFactory.getInstance().getConfigurationService();
        // DSpaceConfigurationInitializer adds the DSpace configuration to the Spring environment in the same way.
        environment.getPropertySources().addFirst(
            new ConfigurationPropertySource("dspace", configurationService.getConfiguration()));

        assertFalse(matches());

        configurationService.setProperty("saml-relying-party.auth0.asserting-party.entity-id", "urn:idp.example.com");
        try {
            assertTrue(matches());
        } finally {
            configurationService.setProperty("saml-relying-party.auth0.asserting-party.entity-id", null);
        }
    }

    private boolean matches() {
        ConditionContext context = mock(ConditionContext.class);
        when(context.getEnvironment()).thenReturn(environment);

        return new SamlRelyingPartyConfiguredCondition().matches(context, null);
    }
}
