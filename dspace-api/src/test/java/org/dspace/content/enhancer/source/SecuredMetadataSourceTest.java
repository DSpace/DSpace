/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.enhancer.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.enhancer.source.impl.ItemMetadataSource;
import org.dspace.content.enhancer.source.impl.SolrMetadataSource;
import org.dspace.content.security.service.MetadataSecurityService;
import org.dspace.core.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

/**
 * Unit tests for {@link SecuredMetadataSource}.
 *
 * @author Adamo Fapohunda (adamo.fapohunda at 4science.com)
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class SecuredMetadataSourceTest {

    private static final String FIELD = "dc.title";

    private static final String SCHEMA = "dc";

    private static final String ELEMENT = "title";

    private static final String QUALIFIER = null;

    @Mock
    private MetadataSource delegate;

    @Mock
    private Item item;

    @Mock
    private MetadataSecurityService metadataSecurityService;

    @Test
    public void testPublicReturnsAllValuesWhenAllPublic() {
        MetadataValue one = metadataValue("One", "en", null);
        MetadataValue two = metadataValue("Two", "it", "auth-two");
        when(delegate.getValues(FIELD)).thenReturn(List.of(
                raw("One", "en", null, 0),
                raw("Two", "it", "auth-two", 600)));
        when(metadataSecurityService.getPublicMetadataValues(item, SCHEMA, ELEMENT, QUALIFIER))
                .thenReturn(List.of(one, two));

        List<RawMetadataValue> result = publicSource().getValues(FIELD);

        assertEquals(List.of(
                raw("One", "en", null, 0),
                raw("Two", "it", "auth-two", 600)), result);
    }

    @Test
    public void testPublicFiltersOutDeniedValue() {
        MetadataValue one = metadataValue("One", "en", null);
        when(delegate.getValues(FIELD)).thenReturn(List.of(
                raw("One", "en", null, 0),
                raw("Hidden", "en", null, 0)));
        when(metadataSecurityService.getPublicMetadataValues(item, SCHEMA, ELEMENT, QUALIFIER))
                .thenReturn(List.of(one));

        List<RawMetadataValue> result = publicSource().getValues(FIELD);

        assertEquals(List.of(raw("One", "en", null, 0)), result);
    }

    @Test
    public void testPublicDuplicateRawValuesAreConsumedOneToOne() {
        MetadataValue same = metadataValue("Same", "en", null);
        when(delegate.getValues(FIELD)).thenReturn(List.of(
                raw("Same", "en", null, 0),
                raw("Same", "en", null, 0)));
        when(metadataSecurityService.getPublicMetadataValues(item, SCHEMA, ELEMENT, QUALIFIER))
                .thenReturn(List.of(same));

        List<RawMetadataValue> result = publicSource().getValues(FIELD);

        assertEquals(1, result.size());
        assertEquals(raw("Same", "en", null, 0), result.get(0));
    }

    @Test
    public void testValuesWithDifferentLanguageOrAuthorityDoNotMatch() {
        MetadataValue sameLanguage = metadataValue("Same", "en", null);
        MetadataValue otherAuthority = metadataValue("Same", "en", "auth-b");
        when(delegate.getValues(FIELD)).thenReturn(List.of(
                raw("Same", "it", null, 0),
                raw("Same", "en", "auth-a", 0)));
        when(metadataSecurityService.getPublicMetadataValues(item, SCHEMA, ELEMENT, QUALIFIER))
                .thenReturn(List.of(sameLanguage, otherAuthority));

        List<RawMetadataValue> result = publicSource().getValues(FIELD);

        assertTrue(result.isEmpty());
    }

    @Test
    public void testConfidenceIsIgnoredWhenCorrelating() {
        MetadataValue same = metadataValue("Same", "en", "auth-a");
        when(delegate.getValues(FIELD)).thenReturn(List.of(
                raw("Same", "en", "auth-a", 600)));
        when(metadataSecurityService.getPublicMetadataValues(item, SCHEMA, ELEMENT, QUALIFIER))
                .thenReturn(List.of(same));

        List<RawMetadataValue> result = publicSource().getValues(FIELD);

        assertEquals(List.of(raw("Same", "en", "auth-a", 600)), result);
    }

    @Test
    public void testNeverUsesRequestUserFiltering() {
        MetadataValue one = metadataValue("One", "en", null);
        when(delegate.getValues(FIELD)).thenReturn(List.of(raw("One", "en", null, 0)));
        when(metadataSecurityService.getPublicMetadataValues(item, SCHEMA, ELEMENT, QUALIFIER))
                .thenReturn(List.of(one));

        publicSource().getValues(FIELD);

        verify(metadataSecurityService).getPublicMetadataValues(item, SCHEMA, ELEMENT, QUALIFIER);
        verify(metadataSecurityService, never()).getPermissionFilteredMetadataValues(
                any(Context.class), any(), anyString(), anyString(), any(), anyString());
    }

    @Test
    public void testMissingItemYieldsEmpty() {
        SecuredMetadataSource source = new SecuredMetadataSource(
                delegate, null, metadataSecurityService);

        assertTrue(source.getValues(FIELD).isEmpty());
        verifyNoInteractions(delegate, metadataSecurityService);
    }

    @Test
    public void testNullAndBlankFieldsYieldEmpty() {
        SecuredMetadataSource source = publicSource();

        assertTrue(source.getValues(null).isEmpty());
        assertTrue(source.getValues("").isEmpty());
        assertTrue(source.getValues("   ").isEmpty());
        verifyNoInteractions(delegate, metadataSecurityService);
    }

    @Test
    public void testNullDelegateResultYieldsEmpty() {
        when(delegate.getValues(FIELD)).thenReturn(null);

        assertTrue(publicSource().getValues(FIELD).isEmpty());
    }

    @Test
    public void testSecurityServiceFailureFailsClosed() {
        when(delegate.getValues(FIELD)).thenReturn(List.of(raw("One", "en", null, 0)));
        when(metadataSecurityService.getPublicMetadataValues(item, SCHEMA, ELEMENT, QUALIFIER))
                .thenThrow(new IllegalStateException("boom"));

        assertTrue(publicSource().getValues(FIELD).isEmpty());
    }

    @Test
    public void testDelegateOrderIsPreserved() {
        MetadataValue first = metadataValue("First", "en", null);
        MetadataValue second = metadataValue("Second", "en", null);
        MetadataValue third = metadataValue("Third", "en", null);
        when(delegate.getValues(FIELD)).thenReturn(List.of(
                raw("Third", "en", null, 0),
                raw("First", "en", null, 0),
                raw("Second", "en", null, 0)));
        when(metadataSecurityService.getPublicMetadataValues(item, SCHEMA, ELEMENT, QUALIFIER))
                .thenReturn(List.of(first, second, third));

        List<RawMetadataValue> result = publicSource().getValues(FIELD);

        assertEquals(List.of(
                raw("Third", "en", null, 0),
                raw("First", "en", null, 0),
                raw("Second", "en", null, 0)), result);
    }

    @Test
    public void testAdaptersStillImplementMetadataSource() {
        assertTrue(MetadataSource.class.isAssignableFrom(ItemMetadataSource.class));
        assertTrue(MetadataSource.class.isAssignableFrom(SolrMetadataSource.class));
    }

    private SecuredMetadataSource publicSource() {
        return new SecuredMetadataSource(delegate, item, metadataSecurityService);
    }

    private static RawMetadataValue raw(String value, String language, String authority, int confidence) {
        return new RawMetadataValue(value, language, authority, confidence);
    }

    private static MetadataValue metadataValue(String value, String language, String authority) {
        MetadataValue metadataValue = mock(MetadataValue.class);
        when(metadataValue.getValue()).thenReturn(value);
        when(metadataValue.getLanguage()).thenReturn(language);
        when(metadataValue.getAuthority()).thenReturn(authority);
        return metadataValue;
    }

}
