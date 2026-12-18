/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.security;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.dspace.app.util.service.MetadataExposureService;
import org.dspace.authorize.service.AuthorizeService;
import org.dspace.content.Item;
import org.dspace.content.MetadataField;
import org.dspace.content.MetadataSchema;
import org.dspace.content.MetadataValue;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.MetadataSecurityEvaluation;
import org.dspace.services.ConfigurationService;
import org.dspace.services.RequestService;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for the request-independent public metadata visibility operations of
 * {@link MetadataSecurityServiceImpl}.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class MetadataSecurityServiceImplTest {

    private static final String PUBLIC_FIELDS_PROPERTY = "metadata.publicField";

    @InjectMocks
    private MetadataSecurityServiceImpl metadataSecurityService;

    @Mock
    private ItemService itemService;

    @Mock
    private AuthorizeService authorizeService;

    @Mock
    private MetadataExposureService metadataExposureService;

    @Mock
    private RequestService requestService;

    @Mock
    private ConfigurationService configurationService;

    private Map<String, MetadataSecurityEvaluation> securityLevels;

    @Before
    public void setUp() {
        securityLevels = new HashMap<>();
        ReflectionTestUtils.setField(metadataSecurityService, "securityLevelsMap", securityLevels);
        when(configurationService.getArrayProperty(PUBLIC_FIELDS_PROPERTY)).thenReturn(new String[] {});
    }

    @Test
    public void testNullItemIsNeverPublic() {
        MetadataValue value = metadataValue("dc", "title", null, null, null);

        assertFalse(metadataSecurityService.isPublicMetadataValue(null, value));
        assertEquals(List.of(), metadataSecurityService.getPublicMetadataValues(null));
        assertEquals(List.of(),
            metadataSecurityService.getPublicMetadataValues(null, "dc", "title", null));
    }

    @Test
    public void testNullMetadataValueIsNotPublic() {
        Item item = item();

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, null));
    }

    @Test
    public void testWithdrawnItemExposesNoPublicValues() throws SQLException {
        Item item = item();
        when(item.isWithdrawn()).thenReturn(true);
        MetadataValue value = metadataValue("dc", "title", null, null, null);
        when(itemService.getMetadata(item, Item.ANY, Item.ANY, Item.ANY, Item.ANY))
            .thenReturn(List.of(value));

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
        assertEquals(List.of(), metadataSecurityService.getPublicMetadataValues(item));
        verifyNoInteractions(metadataExposureService);
    }

    @Test
    public void testVisibleFieldWithNullSecurityLevelIsPublic() throws SQLException {
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, null, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull())).thenReturn(false);

        assertTrue(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testHiddenFieldWithNullSecurityLevelIsNotPublic() throws SQLException {
        Item item = item();
        MetadataValue value = metadataValue("dc", "description", null, null, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("description"), isNull()))
            .thenReturn(true);

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testHiddenFieldListedExactlyInPublicFieldsIsPublic() throws SQLException {
        when(configurationService.getArrayProperty(PUBLIC_FIELDS_PROPERTY))
            .thenReturn(new String[] { "dc.description" });
        Item item = item();
        MetadataValue value = metadataValue("dc", "description", null, null, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("description"), isNull()))
            .thenReturn(true);

        assertTrue(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testHiddenFieldMatchingWildcardPublicFieldIsPublic() throws SQLException {
        when(configurationService.getArrayProperty(PUBLIC_FIELDS_PROPERTY))
            .thenReturn(new String[] { "dc.*" });
        Item item = item();
        MetadataValue value = metadataValue("dc", "description", "abstract", null, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("description"), eq("abstract")))
            .thenReturn(true);

        assertTrue(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testSecurityLevelZeroEvaluatorTrueIsPublic() throws SQLException {
        MetadataSecurityEvaluation evaluator = mock(MetadataSecurityEvaluation.class);
        when(evaluator.allowMetadataFieldReturn(isNull(), any(Item.class), any(MetadataField.class)))
            .thenReturn(true);
        securityLevels.put("0", evaluator);
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, 0, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull())).thenReturn(false);

        assertTrue(metadataSecurityService.isPublicMetadataValue(item, value));
        MetadataField field = value.getMetadataField();
        verify(evaluator).allowMetadataFieldReturn(null, item, field);
    }

    @Test
    public void testSecurityLevelOneWithNullContextIsNotPublic() throws SQLException {
        MetadataSecurityEvaluation evaluator = mock(MetadataSecurityEvaluation.class);
        when(evaluator.allowMetadataFieldReturn(isNull(), any(Item.class), any(MetadataField.class)))
            .thenReturn(false);
        securityLevels.put("1", evaluator);
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, 1, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull())).thenReturn(false);

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
        MetadataField field = value.getMetadataField();
        verify(evaluator).allowMetadataFieldReturn(null, item, field);
    }

    @Test
    public void testSecurityLevelTwoWithNullContextIsNotPublic() throws SQLException {
        MetadataSecurityEvaluation evaluator = mock(MetadataSecurityEvaluation.class);
        when(evaluator.allowMetadataFieldReturn(isNull(), any(Item.class), any(MetadataField.class)))
            .thenReturn(false);
        securityLevels.put("2", evaluator);
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, 2, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull())).thenReturn(false);

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
        MetadataField field = value.getMetadataField();
        verify(evaluator).allowMetadataFieldReturn(null, item, field);
    }

    @Test
    public void testUnknownSecurityLevelIsNotPublic() throws SQLException {
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, 99, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull())).thenReturn(false);

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testEvaluatorThrowingSqlExceptionIsNotPublic() throws SQLException {
        MetadataSecurityEvaluation evaluator = mock(MetadataSecurityEvaluation.class);
        when(evaluator.allowMetadataFieldReturn(isNull(), any(Item.class), any(MetadataField.class)))
            .thenThrow(new SQLException("boom"));
        securityLevels.put("1", evaluator);
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, 1, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull())).thenReturn(false);

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testEvaluatorThrowingRuntimeExceptionIsNotPublic() throws SQLException {
        MetadataSecurityEvaluation evaluator = mock(MetadataSecurityEvaluation.class);
        when(evaluator.allowMetadataFieldReturn(isNull(), any(Item.class), any(MetadataField.class)))
            .thenThrow(new IllegalStateException("boom"));
        securityLevels.put("1", evaluator);
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, 1, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull())).thenReturn(false);

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testExposureServiceFailureFailsClosed() throws SQLException {
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, null, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull()))
            .thenThrow(new SQLException("boom"));

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testAllValuesOverloadFiltersValuesFromMultipleFields() throws SQLException {
        Item item = item();
        MetadataValue visible = metadataValue("dc", "title", null, null, null);
        MetadataValue hidden = metadataValue("dc", "description", null, null, null);
        when(itemService.getMetadata(item, Item.ANY, Item.ANY, Item.ANY, Item.ANY))
            .thenReturn(List.of(visible, hidden));
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull())).thenReturn(false);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("description"), isNull()))
            .thenReturn(true);

        assertEquals(List.of(visible), metadataSecurityService.getPublicMetadataValues(item));
    }

    @Test
    public void testFieldScopedOverloadOnlyReturnsValuesOfRequestedField() throws SQLException {
        Item item = item();
        MetadataValue visible = metadataValue("dc", "title", null, null, null);
        MetadataValue hidden = metadataValue("dc", "description", null, null, null);
        when(itemService.getMetadata(item, "dc", "title", null, Item.ANY))
            .thenReturn(List.of(visible, hidden));
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull())).thenReturn(false);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("description"), isNull()))
            .thenReturn(true);

        assertEquals(List.of(visible),
            metadataSecurityService.getPublicMetadataValues(item, "dc", "title", null));
        verify(itemService).getMetadata(item, "dc", "title", null, Item.ANY);
        verify(itemService, never()).getMetadata(item, Item.ANY, Item.ANY, Item.ANY, Item.ANY);
    }

    @Test
    public void testGetMetadataRuntimeExceptionReturnsEmptyList() {
        Item item = item();
        when(itemService.getMetadata(item, Item.ANY, Item.ANY, Item.ANY, Item.ANY))
            .thenThrow(new IllegalStateException("boom"));

        assertEquals(List.of(), metadataSecurityService.getPublicMetadataValues(item));
    }

    @Test
    public void testSubmissionRequestAttributeIsIgnored() throws SQLException {
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, null, null);
        when(itemService.getMetadata(item, Item.ANY, Item.ANY, Item.ANY, Item.ANY))
            .thenReturn(List.of(value));
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull())).thenReturn(false);

        assertEquals(List.of(value), metadataSecurityService.getPublicMetadataValues(item));
        assertTrue(metadataSecurityService.isPublicMetadataValue(item, value));
        verifyNoInteractions(requestService);
    }

    @Test
    public void testAdminAndOwnerChecksAreNotConsulted() throws SQLException {
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, null, null);
        when(metadataExposureService.isHidden(isNull(), eq("dc"), eq("title"), isNull())).thenReturn(false);

        assertTrue(metadataSecurityService.isPublicMetadataValue(item, value));
        verifyNoInteractions(authorizeService, requestService);
        verify(itemService, never()).canEdit(any(), any());
    }

    private Item item() {
        Item item = mock(Item.class);
        when(item.getID()).thenReturn(UUID.randomUUID());
        return item;
    }

    private MetadataValue metadataValue(String schema, String element, String qualifier, Integer securityLevel,
                                        String language) {
        MetadataSchema metadataSchema = mock(MetadataSchema.class);
        when(metadataSchema.getName()).thenReturn(schema);

        MetadataField metadataField = mock(MetadataField.class);
        when(metadataField.getMetadataSchema()).thenReturn(metadataSchema);
        when(metadataField.getElement()).thenReturn(element);
        when(metadataField.getQualifier()).thenReturn(qualifier);
        String fieldName = schema + "." + element + (qualifier != null ? "." + qualifier : "");
        when(metadataField.toString('.')).thenReturn(fieldName);

        MetadataValue metadataValue = mock(MetadataValue.class);
        when(metadataValue.getMetadataField()).thenReturn(metadataField);
        when(metadataValue.getSecurityLevel()).thenReturn(securityLevel);
        when(metadataValue.getLanguage()).thenReturn(language);
        return metadataValue;
    }
}
