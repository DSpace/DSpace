/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.saml2;

import java.util.Arrays;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * A Spring condition that matches when at least one SAML relying party is configured, i.e. when any property
 * starting with "saml-relying-party." exists. It is used to avoid initializing SAML support (and the OpenSAML
 * library) on sites that do not use SAML.
 * <p>
 * The relying party IDs are chosen by the site, so there is no fixed property name to check with
 * {@code @ConditionalOnProperty}. DSpace's configuration is available in the Spring environment at this point,
 * because it is added there before the application context is refreshed.
 */
public class SamlRelyingPartyConfiguredCondition implements Condition {

    private static final String RELYING_PARTY_PREFIX = "saml-relying-party.";

    /**
     * Determines if any SAML relying party property exists in the environment.
     *
     * @param context the condition context, which provides the environment
     * @param metadata the metadata of the annotated class or method (not used)
     * @return true if at least one relying party property exists, false otherwise
     */
    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        return context.getEnvironment() instanceof ConfigurableEnvironment environment
            && environment.getPropertySources().stream()
                .filter(EnumerablePropertySource.class::isInstance)
                .map(EnumerablePropertySource.class::cast)
                .flatMap(propertySource -> Arrays.stream(propertySource.getPropertyNames()))
                .anyMatch(name -> name.startsWith(RELYING_PARTY_PREFIX));
    }
}
