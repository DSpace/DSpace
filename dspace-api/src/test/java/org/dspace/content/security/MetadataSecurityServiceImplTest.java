/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.security;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.dspace.content.Item;
import org.dspace.content.MetadataField;
import org.dspace.content.MetadataSchema;
import org.dspace.core.Context;
import org.dspace.eperson.EPerson;
import org.dspace.layout.DynamicLayoutBox;
import org.dspace.layout.DynamicLayoutFieldMetadata;
import org.dspace.layout.service.DynamicLayoutBoxAccessService;
import org.dspace.layout.service.DynamicLayoutBoxService;
import org.dspace.services.ConfigurationService;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

@RunWith(MockitoJUnitRunner.Silent.class)
public class MetadataSecurityServiceImplTest {

    @Mock
    private org.dspace.content.service.ItemService itemService;
    @Mock
    private DynamicLayoutBoxService dynamicLayoutBoxService;
    @Mock
    private DynamicLayoutBoxAccessService dynamicLayoutBoxAccessService;
    @Mock
    private ConfigurationService configurationService;
    @Mock
    private org.dspace.app.util.service.MetadataExposureService metadataExposureService;
    @Mock
    private org.dspace.authorize.service.AuthorizeService authorizeService;

    @InjectMocks
    private MetadataSecurityServiceImpl service;

    private Context context;
    private Item item;
    private MetadataField field;

    @Before
    public void setUp() throws Exception {
        context = mock(Context.class);
        when(context.getCurrentUser()).thenReturn(mock(EPerson.class));
        item = mock(Item.class);
        when(itemService.getEntityTypeLabel(item)).thenReturn("Publication");

        MetadataSchema schema = mock(MetadataSchema.class);
        when(schema.getName()).thenReturn("dc");
        field = mock(MetadataField.class);
        when(field.getMetadataSchema()).thenReturn(schema);
        when(field.getElement()).thenReturn("title");
        when(field.toString('.')).thenReturn("dc.title");

        DynamicLayoutFieldMetadata layoutField = mock(DynamicLayoutFieldMetadata.class);
        when(layoutField.getMetadataField()).thenReturn(field);
        when(layoutField.getDynamicMetadataGroupList()).thenReturn(List.of());
        DynamicLayoutBox box = mock(DynamicLayoutBox.class);
        when(box.isPublic()).thenReturn(false);
        when(box.isNotPublic()).thenReturn(true);
        when(box.getLayoutFields()).thenReturn(List.of(layoutField));
        when(dynamicLayoutBoxService.findByEntityType(any(), eq("Publication"), anyInt(), anyInt()))
            .thenReturn(List.of(box));
        when(dynamicLayoutBoxAccessService.hasAccess(any(), any(), eq(box), eq(item))).thenReturn(false);
    }

    @Test
    public void fieldInRestrictedBoxIsHiddenWhenNotConfiguredPublic() {
        when(configurationService.getArrayProperty("metadata.publicField")).thenReturn(new String[0]);
        assertFalse(service.checkMetadataFieldVisibility(context, item, field));
    }

    @Test
    public void publicFieldConfigurationIsHonoredWhenBoxesExist() {
        when(configurationService.getArrayProperty("metadata.publicField")).thenReturn(new String[] { "dc.title" });
        assertTrue(service.checkMetadataFieldVisibility(context, item, field));
    }
}
