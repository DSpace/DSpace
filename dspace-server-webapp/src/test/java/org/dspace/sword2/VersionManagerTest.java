/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.sword2;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.dspace.content.Bitstream;
import org.dspace.content.Bundle;
import org.dspace.content.Item;
import org.dspace.content.service.BundleService;
import org.dspace.content.service.ItemService;
import org.dspace.core.Context;
import org.dspace.services.ConfigurationService;
import org.junit.Test;

/**
 * Tests for SWORD bundle versioning.
 */
public class VersionManagerTest {

    /**
     * Creating a version must leave unrelated bundles and the new archive intact.
     *
     * @throws Exception if bundle removal fails
     */
    @Test
    public void archiveCreationDoesNotInvalidateBundleIteration() throws Exception {
        Context context = mock(Context.class);
        Item item = mock(Item.class);
        Bundle original = mock(Bundle.class);
        Bundle other = mock(Bundle.class);
        Bundle archive = mock(Bundle.class);
        Bitstream file = mock(Bitstream.class);
        List<Bundle> bundles = new ArrayList<>(List.of(original, other));
        when(item.getBundles()).thenReturn(bundles);
        when(item.getBundles("ORIGINAL")).thenCallRealMethod();
        when(original.getName()).thenReturn("ORIGINAL");
        when(other.getName()).thenReturn("LICENSE");
        when(original.getBitstreams()).thenAnswer(invocation -> new ArrayList<>(List.of(file)));

        VersionManager manager = mock(VersionManager.class, CALLS_REAL_METHODS);
        manager.configurationService = mock(ConfigurationService.class);
        manager.bundleService = mock(BundleService.class);
        manager.itemService = mock(ItemService.class);
        when(manager.configurationService.getBooleanProperty("swordv2-server.versions.keep")).thenReturn(true);
        when(manager.bundleService.create(eq(context), eq(item), anyString())).thenAnswer(invocation -> {
            bundles.add(archive);
            return archive;
        });
        doAnswer(invocation -> {
            bundles.remove(original);
            return null;
        }).when(manager.itemService).removeBundle(context, item, original);

        manager.removeBundle(context, item, "ORIGINAL");

        verify(manager.bundleService).addBitstream(context, archive, file);
        verify(manager.bundleService).removeBitstream(context, original, file);
        verify(manager.itemService).removeBundle(context, item, original);
        assertEquals(List.of(other, archive), bundles);
    }
}
