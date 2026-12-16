
/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout.service.impl;

import static java.util.Collections.emptyList;
import static java.util.stream.Collectors.toList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.core.Is.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import org.dspace.authorize.service.AuthorizeService;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.service.ItemService;
import org.dspace.core.Context;
import org.dspace.eperson.EPerson;
import org.dspace.layout.DynamicLayoutBox;
import org.dspace.layout.DynamicLayoutCell;
import org.dspace.layout.DynamicLayoutRow;
import org.dspace.layout.DynamicLayoutTab;
import org.dspace.layout.dao.DynamicLayoutTabDAO;
import org.dspace.layout.service.DynamicLayoutTabAccessService;
import org.dspace.services.ConfigurationService;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

/**
 * Unit tests for {@link DynamicLayoutTabServiceImpl} class.
 * Covers findByItem and hasAccess
 *
 * @author Corrado Lombardi (corrado.lombardi at 4science.it)
 */
@RunWith(MockitoJUnitRunner.class)
public class DynamicLayoutTabServiceImplTest {

    @Mock
    private Context context;
    @Mock
    private DynamicLayoutTabDAO tabDao;
    @Mock
    private AuthorizeService authorizeService;
    @Mock
    private ItemService itemService;
    @Mock
    private ConfigurationService configurationService;
    @Mock
    private DynamicLayoutTabAccessService dynamicLayoutTabAccessService;

    @InjectMocks
    private DynamicLayoutTabServiceImpl dynamicLayoutTabService;

    @Test
    public void allTabsAreReturned() throws SQLException {
        String itemUuid = UUID.randomUUID().toString();
        Item item = mock(Item.class);
        String entityType = "relationshipEntity";

        DynamicLayoutTab tabOne = tab("tab1", box(), box(), box());
        DynamicLayoutTab tabTwo = tab("tab2", box(), box(), box());
        DynamicLayoutTab tabThree = tab("tab3", box(), box());
        DynamicLayoutTab tabWithoutBoxes = tab("empty");

        when(itemService.find(context, UUID.fromString(itemUuid)))
            .thenReturn(item);

        when(itemService.getMetadata(item, "dspace.entity.type"))
            .thenReturn(entityType);

        when(tabDao.findByEntityTypeAndEagerlyFetchBoxes(context, entityType, null))
            .thenReturn(Arrays.asList(tabOne, tabTwo, tabThree, tabWithoutBoxes));

        List<DynamicLayoutTab> tabs = dynamicLayoutTabService.findByItem(context, itemUuid);

        assertThat(tabs.stream().map(DynamicLayoutTab::getShortName).collect(toList()),
            containsInAnyOrder("tab1", "tab2", "tab3", "empty"));
    }

    @Test
    public void noTabsFoundForEntityType() throws SQLException {
        String itemUuid = UUID.randomUUID().toString();
        String entityType = UUID.randomUUID().toString();

        Item item = mock(Item.class);

        when(itemService.find(context, UUID.fromString(itemUuid)))
            .thenReturn(item);

        when(itemService.getMetadata(item, "dspace.entity.type"))
            .thenReturn(entityType);

        when(tabDao.findByEntityTypeAndEagerlyFetchBoxes(context, entityType, null)).thenReturn(emptyList());

        List<DynamicLayoutTab> tabs = dynamicLayoutTabService.findByItem(context, itemUuid);

        assertThat(tabs, is(emptyList()));
    }

    @Test
    public void nullTabsFoundForEntityType() throws SQLException {
        String itemUuid = UUID.randomUUID().toString();
        String entityType = UUID.randomUUID().toString();

        Item item = mock(Item.class);

        when(itemService.find(context, UUID.fromString(itemUuid)))
            .thenReturn(item);

        when(itemService.getMetadata(item, "dspace.entity.type"))
            .thenReturn(entityType);

        when(tabDao.findByEntityTypeAndEagerlyFetchBoxes(context, entityType, null)).thenReturn(null);

        List<DynamicLayoutTab> tabs = dynamicLayoutTabService.findByItem(context, itemUuid);

        assertThat(tabs, is(emptyList()));
    }

    @Test
    public void tabsWithCustomFilterTakePrecedenceOverUnfilteredOnes() throws SQLException {
        String itemUuid = UUID.randomUUID().toString();
        String entityType = "Publication";
        String filter = "article";
        Item item = mock(Item.class);
        MetadataValue layoutMetadata = mock(MetadataValue.class);

        when(itemService.find(context, UUID.fromString(itemUuid))).thenReturn(item);
        when(itemService.getMetadata(item, "dspace.entity.type")).thenReturn(entityType);
        when(configurationService.getProperty("dynamic.layout.tab.metadata")).thenReturn("dc.type");
        when(itemService.getMetadataByMetadataString(item, "dc.type")).thenReturn(List.of(layoutMetadata));
        when(layoutMetadata.getValue()).thenReturn(filter);
        when(tabDao.findByEntityTypeAndEagerlyFetchBoxes(context, entityType, "." + filter))
            .thenReturn(List.of(tab("filtered")));

        List<DynamicLayoutTab> tabs = dynamicLayoutTabService.findByItem(context, itemUuid);

        assertThat(tabs.stream().map(DynamicLayoutTab::getShortName).collect(toList()), contains("filtered"));
        verify(tabDao, never()).findByEntityTypeAndEagerlyFetchBoxes(context, entityType, null);
    }

    @Test
    public void unfilteredTabsAreUsedWhenNoTabMatchesTheCustomFilter() throws SQLException {
        String itemUuid = UUID.randomUUID().toString();
        String entityType = "Publication";
        Item item = mock(Item.class);
        MetadataValue layoutMetadata = mock(MetadataValue.class);

        when(itemService.find(context, UUID.fromString(itemUuid))).thenReturn(item);
        when(itemService.getMetadata(item, "dspace.entity.type")).thenReturn(entityType);
        when(configurationService.getProperty("dynamic.layout.tab.metadata")).thenReturn("dc.type");
        when(itemService.getMetadataByMetadataString(item, "dc.type")).thenReturn(List.of(layoutMetadata));
        when(layoutMetadata.getValue()).thenReturn("article");
        when(tabDao.findByEntityTypeAndEagerlyFetchBoxes(context, entityType, null))
            .thenReturn(List.of(tab("default")));

        List<DynamicLayoutTab> tabs = dynamicLayoutTabService.findByItem(context, itemUuid);

        assertThat(tabs.stream().map(DynamicLayoutTab::getShortName).collect(toList()), contains("default"));
    }

    @Test
    public void hasAccessDelegatesToTheTabAccessService() {
        EPerson user = mock(EPerson.class);
        Item item = mock(Item.class);
        DynamicLayoutTab tab = tab("restricted");

        when(context.getCurrentUser()).thenReturn(user);
        when(dynamicLayoutTabAccessService.hasAccess(context, user, tab, item)).thenReturn(false);

        assertThat(dynamicLayoutTabService.hasAccess(context, tab, item), is(false));

        when(dynamicLayoutTabAccessService.hasAccess(context, user, tab, item)).thenReturn(true);

        assertThat(dynamicLayoutTabService.hasAccess(context, tab, item), is(true));
    }

    @Test(expected = NullPointerException.class)
    public void nullItemThrowsNullPointerException() throws SQLException {
        UUID itemUuid = UUID.randomUUID();

        when(itemService.find(context, itemUuid)).thenReturn(null);

        dynamicLayoutTabService.findByItem(context, itemUuid.toString());
    }


    private DynamicLayoutTab tab(String shortName, DynamicLayoutBox... boxes) {
        DynamicLayoutTab tab = new DynamicLayoutTab();
        tab.setShortName(shortName);

        for (DynamicLayoutBox box : boxes) {
            DynamicLayoutRow row = new DynamicLayoutRow();
            DynamicLayoutCell cell = new DynamicLayoutCell();
            tab.addRow(row);
            row.addCell(cell);
            cell.addBox(box);
        }

        return tab;
    }

    private DynamicLayoutBox box() {
        DynamicLayoutBox box = new DynamicLayoutBox();
        box.setId(new Random().nextInt(10000));
        return box;
    }
}
