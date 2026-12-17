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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
    private static final String HIDDEN_FIELDS_PREFIX = "metadata.hide.";

    @InjectMocks
    private MetadataSecurityServiceImpl metadataSecurityService;

    @Mock
    private ItemService itemService;

    @Mock
    private AuthorizeService authorizeService;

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
        when(configurationService.getPropertyKeys()).thenReturn(List.of());
        when(configurationService.getBooleanProperty(anyString(), eq(true))).thenReturn(false);
    }

    private void configureHiddenFields(String... hiddenFields) {
        List<String> propertyKeys = new ArrayList<>();
        for (String hiddenField : hiddenFields) {
            String key = HIDDEN_FIELDS_PREFIX + hiddenField;
            propertyKeys.add(key);
            when(configurationService.getBooleanProperty(key, true)).thenReturn(true);
        }
        when(configurationService.getPropertyKeys()).thenReturn(propertyKeys);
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
        verifyNoInteractions(configurationService);
    }

    @Test
    public void testVisibleFieldWithNullSecurityLevelIsPublic() throws SQLException {
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, null, null);

        assertTrue(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testHiddenFieldWithNullSecurityLevelIsNotPublic() throws SQLException {
        configureHiddenFields("dc.description");
        Item item = item();
        MetadataValue value = metadataValue("dc", "description", null, null, null);

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testHiddenQualifiedFieldConfigurationIsRespected() throws SQLException {
        configureHiddenFields("dc.description.provenance");
        Item item = item();
        MetadataValue hidden = metadataValue("dc", "description", "provenance", null, null);
        MetadataValue visible = metadataValue("dc", "description", null, null, null);

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, hidden));
        assertTrue(metadataSecurityService.isPublicMetadataValue(item, visible));
    }

    @Test
    public void testHiddenFieldConfiguredFalseIsPublic() throws SQLException {
        String key = HIDDEN_FIELDS_PREFIX + "dc.description";
        when(configurationService.getPropertyKeys()).thenReturn(List.of(key));
        when(configurationService.getBooleanProperty(key, true)).thenReturn(false);
        Item item = item();
        MetadataValue value = metadataValue("dc", "description", null, null, null);

        assertTrue(metadataSecurityService.isPublicMetadataValue(item, value));
        verify(configurationService).getBooleanProperty(key, true);
    }

    @Test
    public void testUnrelatedPropertyKeysAreIgnoredForHiddenFields() throws SQLException {
        String hiddenKey = HIDDEN_FIELDS_PREFIX + "dc.description";
        when(configurationService.getPropertyKeys()).thenReturn(List.of(PUBLIC_FIELDS_PROPERTY, hiddenKey));
        when(configurationService.getBooleanProperty(hiddenKey, true)).thenReturn(true);
        Item item = item();
        MetadataValue hidden = metadataValue("dc", "description", null, null, null);
        MetadataValue visible = metadataValue("dc", "title", null, null, null);

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, hidden));
        assertTrue(metadataSecurityService.isPublicMetadataValue(item, visible));
        verify(configurationService).getBooleanProperty(hiddenKey, true);
        verify(configurationService, never()).getBooleanProperty(PUBLIC_FIELDS_PROPERTY, true);
    }

    @Test
    public void testHiddenFieldListedExactlyInPublicFieldsIsPublic() throws SQLException {
        when(configurationService.getArrayProperty(PUBLIC_FIELDS_PROPERTY))
            .thenReturn(new String[] { "dc.description" });
        configureHiddenFields("dc.description");
        Item item = item();
        MetadataValue value = metadataValue("dc", "description", null, null, null);

        assertTrue(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testHiddenFieldMatchingWildcardPublicFieldIsPublic() throws SQLException {
        when(configurationService.getArrayProperty(PUBLIC_FIELDS_PROPERTY))
            .thenReturn(new String[] { "dc.*" });
        configureHiddenFields("dc.description.abstract");
        Item item = item();
        MetadataValue value = metadataValue("dc", "description", "abstract", null, null);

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

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
        MetadataField field = value.getMetadataField();
        verify(evaluator).allowMetadataFieldReturn(null, item, field);
    }

    @Test
    public void testUnknownSecurityLevelIsNotPublic() throws SQLException {
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, 99, null);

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

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testHiddenFieldConfigurationFailureFailsClosed() throws SQLException {
        when(configurationService.getPropertyKeys()).thenThrow(new IllegalStateException("boom"));
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, null, null);

        assertFalse(metadataSecurityService.isPublicMetadataValue(item, value));
    }

    @Test
    public void testAllValuesOverloadFiltersValuesFromMultipleFields() throws SQLException {
        configureHiddenFields("dc.description");
        Item item = item();
        MetadataValue visible = metadataValue("dc", "title", null, null, null);
        MetadataValue hidden = metadataValue("dc", "description", null, null, null);
        when(itemService.getMetadata(item, Item.ANY, Item.ANY, Item.ANY, Item.ANY))
            .thenReturn(List.of(visible, hidden));

        assertEquals(List.of(visible), metadataSecurityService.getPublicMetadataValues(item));
    }

    @Test
    public void testFieldScopedOverloadOnlyReturnsValuesOfRequestedField() throws SQLException {
        configureHiddenFields("dc.description");
        Item item = item();
        MetadataValue visible = metadataValue("dc", "title", null, null, null);
        MetadataValue hidden = metadataValue("dc", "description", null, null, null);
        when(itemService.getMetadata(item, "dc", "title", null, Item.ANY))
            .thenReturn(List.of(visible, hidden));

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

        assertEquals(List.of(value), metadataSecurityService.getPublicMetadataValues(item));
        assertTrue(metadataSecurityService.isPublicMetadataValue(item, value));
        verifyNoInteractions(requestService);
    }

    @Test
    public void testAdminAndOwnerChecksAreNotConsulted() throws SQLException {
        Item item = item();
        MetadataValue value = metadataValue("dc", "title", null, null, null);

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
