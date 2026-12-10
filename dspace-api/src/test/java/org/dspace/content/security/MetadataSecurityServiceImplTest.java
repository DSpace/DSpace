/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.security;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.List;

import org.dspace.app.util.service.MetadataExposureService;
import org.dspace.content.Item;
import org.dspace.content.MetadataField;
import org.dspace.content.MetadataSchema;
import org.dspace.content.MetadataValue;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.DSpaceObjectService;
import org.dspace.content.service.ItemService;
import org.dspace.core.Context;
import org.dspace.services.ConfigurationService;
import org.dspace.services.RequestService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.MockitoJUnitRunner;

/**
 * Unit tests for {@link MetadataSecurityServiceImpl}: hidden fields and the item edit check.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class MetadataSecurityServiceImplTest {

    @Mock
    private ItemService itemService;
    @Mock
    private MetadataExposureService metadataExposureService;
    @Mock
    private RequestService requestService;
    @Mock
    private ConfigurationService configurationService;
    @InjectMocks
    private MetadataSecurityServiceImpl metadataSecurityService;

    private final Context context = mock(Context.class);
    private final Item item = mock(Item.class);
    private final DSpaceObjectService<Item> itemObjectService = mock(DSpaceObjectService.class);
    private MockedStatic<ContentServiceFactory> contentServiceFactory;

    private MetadataField title;
    private MetadataField provenance;

    @Before
    public void setUp() throws SQLException {
        ContentServiceFactory factory = mock(ContentServiceFactory.class);
        contentServiceFactory = mockStatic(ContentServiceFactory.class);
        contentServiceFactory.when(ContentServiceFactory::getInstance).thenReturn(factory);
        when(factory.getDSpaceObjectService(item)).thenReturn(itemObjectService);
        when(configurationService.getArrayProperty("metadata.publicField")).thenReturn(new String[0]);

        title = field("title", null, false);
        provenance = field("description", "provenance", true);
    }

    @After
    public void tearDown() {
        contentServiceFactory.close();
    }

    @Test
    public void hiddenValuesAreRemovedAndEditRightsCheckedOnce() throws SQLException {
        MetadataValue titleValue = value(title);
        withMetadata(titleValue, value(provenance), value(provenance), value(provenance));
        when(itemService.canEdit(context, item)).thenReturn(false);

        List<MetadataValue> visible = metadataSecurityService.getPermissionFilteredMetadataValues(context, item);

        assertEquals(List.of(titleValue), visible);
        verify(itemService, times(1)).canEdit(context, item);
        verify(metadataExposureService, times(1)).isHidden(context, "dc", "description", "provenance");
    }

    @Test
    public void hiddenValuesAreKeptForUsersWhoCanEdit() throws SQLException {
        List<MetadataValue> all = List.of(value(title), value(provenance), value(provenance));
        withMetadata(all.toArray(new MetadataValue[0]));
        when(itemService.canEdit(context, item)).thenReturn(true);

        List<MetadataValue> visible = metadataSecurityService.getPermissionFilteredMetadataValues(context, item);

        assertEquals(all, visible);
        verify(itemService, times(1)).canEdit(context, item);
    }

    @Test
    public void editRightsNotCheckedWithoutHiddenFields() throws SQLException {
        List<MetadataValue> all = List.of(value(title), value(title));
        withMetadata(all.toArray(new MetadataValue[0]));

        List<MetadataValue> visible = metadataSecurityService.getPermissionFilteredMetadataValues(context, item);

        assertEquals(all, visible);
        verify(itemService, never()).canEdit(any(Context.class), any(Item.class));
    }

    private MetadataField field(String element, String qualifier, boolean hidden) throws SQLException {
        MetadataSchema schema = mock(MetadataSchema.class);
        when(schema.getName()).thenReturn("dc");
        MetadataField field = mock(MetadataField.class);
        when(field.getMetadataSchema()).thenReturn(schema);
        when(field.getElement()).thenReturn(element);
        when(field.getQualifier()).thenReturn(qualifier);
        when(metadataExposureService.isHidden(context, "dc", element, qualifier)).thenReturn(hidden);
        return field;
    }

    private MetadataValue value(MetadataField field) {
        MetadataValue value = mock(MetadataValue.class);
        when(value.getMetadataField()).thenReturn(field);
        when(value.getSecurityLevel()).thenReturn(null);
        return value;
    }

    private void withMetadata(MetadataValue... values) {
        when(itemObjectService.getMetadata(item, Item.ANY, Item.ANY, Item.ANY, Item.ANY)).thenReturn(List.of(values));
    }
}
