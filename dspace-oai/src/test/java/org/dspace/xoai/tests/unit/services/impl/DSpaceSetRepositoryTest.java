/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.xoai.tests.unit.services.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.lyncode.xoai.dataprovider.core.ListSetsResult;
import com.lyncode.xoai.dataprovider.core.Set;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.MetadataField;
import org.dspace.content.MetadataValue;
import org.dspace.content.service.CollectionService;
import org.dspace.content.service.CommunityService;
import org.dspace.content.service.MetadataFieldService;
import org.dspace.content.service.MetadataValueService;
import org.dspace.core.Context;
import org.dspace.xoai.services.impl.xoai.DSpaceSetRepository;
import org.junit.Test;

/* The DSpaceSetRepository's constructor looks its services up through static DSpace factories,
therefore it needs to be partially mocked (Mockito CALLS_REAL_METHODS is used, so the real
retrieveSets and its private helpers run).

Default fixture: 10 communities ("Community 1" - "Community 10") followed by
5 collections ("Collection 1" - "Collection 5") and 5 DDC Sets ("DDC 501" - "DDC 505").
Sets are compared by name. */
public class DSpaceSetRepositoryTest {

    // ---- fixture -------------------------------------------------------------

    private DSpaceSetRepository setRepository(int communityCount, int collectionCount, int ddcCount) throws Exception {
        final List<Community> communities = new ArrayList<>();
        for (int i = 1; i < communityCount + 1; i++) {
            Community community = mock(Community.class);
            when(community.getHandle()).thenReturn("123456789/" + i);
            when(community.getName()).thenReturn("Community " + i);
            communities.add(community);
        }
        final List<Collection> collections = new ArrayList<>();
        for (int i = 1; i < collectionCount + 1; i++) {
            Collection collection = mock(Collection.class);
            when(collection.getHandle()).thenReturn("123456789/" + (1000 + i));
            when(collection.getName()).thenReturn("Collection " + i);
            collections.add(collection);
        }
        final List<MetadataValue> ddcs = new ArrayList<>();
        for (int i = 1; i < ddcCount + 1; i++) {
            MetadataValue ddc = mock(MetadataValue.class);
            when(ddc.getValue()).thenReturn(String.valueOf(500 + i));
            ddcs.add(ddc);
        }

        CommunityService communityService = mock(CommunityService.class);
        when(communityService.countTotal(any(Context.class))).thenReturn(communities.size());
        when(communityService.findAll(any(Context.class))).thenReturn(communities);
        when(communityService.findAll(any(Context.class), any(Integer.class), any(Integer.class)))
            .thenAnswer(invocation -> slice(communities, invocation.getArgument(1), invocation.getArgument(2)));

        CollectionService collectionService = mock(CollectionService.class);
        when(collectionService.countTotal(any(Context.class))).thenReturn(collections.size());
        when(collectionService.findAll(any(Context.class))).thenReturn(collections);
        when(collectionService.findAll(any(Context.class), any(Integer.class), any(Integer.class)))
            .thenAnswer(invocation -> slice(collections, invocation.getArgument(1), invocation.getArgument(2)));

        MetadataField ddcField = mock(MetadataField.class);
        MetadataFieldService metadataFieldService = mock(MetadataFieldService.class);
        when(metadataFieldService.findByElement(any(Context.class), any(String.class), any(String.class),
            any(String.class)))
            .thenReturn(ddcField);
        MetadataValueService metadataValueService = mock(MetadataValueService.class);
        when(metadataValueService.findDistinctValuesByField(any(Context.class), any(MetadataField.class)))
            .thenAnswer(invocation -> ddcs);

        // Bypass the constructor (which needs DSpace's static service factories)
        DSpaceSetRepository dSpaceSetRepository = mock(DSpaceSetRepository.class, CALLS_REAL_METHODS);
        inject(dSpaceSetRepository, "_context", mock(Context.class));
        inject(dSpaceSetRepository, "communityService", communityService);
        inject(dSpaceSetRepository, "collectionService", collectionService);
        inject(dSpaceSetRepository, "metadataFieldService", metadataFieldService);
        inject(dSpaceSetRepository, "metadataValueService", metadataValueService);
        return dSpaceSetRepository;
    }

    /** Mimics findAll(context, limit, offset). */
    private static <T> List<T> slice(List<T> source, int limit, int offset) {
        int from = Math.min(offset, source.size());
        int to = Math.min(offset + limit, source.size());
        return new ArrayList<>(source.subList(from, to));
    }

    private static void inject(Object target, String fieldName, Object value) throws Exception {
        Field field = DSpaceSetRepository.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static List<String> names(ListSetsResult result) {
        List<String> names = new ArrayList<>();
        for (Set set : result.getResults()) {
            names.add(set.getSetName());
        }
        return names;
    }

    // ---- tests ---------------------------------------------------------------

    @Test
    public void pageInsideCommunities() throws Exception {
        ListSetsResult result = setRepository(10, 5, 5).retrieveSets(0, 4);

        assertEquals(Arrays.asList("Community 1", "Community 2", "Community 3", "Community 4"), names(result));
        assertTrue(result.hasMore());
        assertEquals(20, result.getTotalResults());
    }

    @Test
    public void pageSpanningCommunitiesAndCollections() throws Exception {
        ListSetsResult result = setRepository(10, 5, 5).retrieveSets(8, 4);

        assertEquals(Arrays.asList("Community 9", "Community 10", "Collection 1", "Collection 2"), names(result));
        assertTrue(result.hasMore());
        assertEquals(20, result.getTotalResults());
    }

    @Test
    public void pageEndingExactlyAtCommunityBoundary() throws Exception {
        ListSetsResult result = setRepository(10, 5, 5).retrieveSets(6, 4);

        assertEquals(Arrays.asList("Community 7", "Community 8", "Community 9", "Community 10"), names(result));
        assertTrue(result.hasMore());
        assertEquals(20, result.getTotalResults());
    }

    @Test
    public void pageStartingExactlyAtCommunityBoundary() throws Exception {
        ListSetsResult result = setRepository(10, 5, 5).retrieveSets(10, 3);

        assertEquals(Arrays.asList("Collection 1", "Collection 2", "Collection 3"), names(result));
        assertTrue(result.hasMore());
        assertEquals(20, result.getTotalResults());
    }

    @Test
    public void pageInsideCollectionsWithLengthLargerThanCollectionsSize() throws Exception {
        ListSetsResult result = setRepository(10, 5, 5).retrieveSets(12, 4);

        assertEquals(4, result.getResults().size());
        assertEquals(Arrays.asList("Collection 3", "Collection 4", "Collection 5", "DDC 501"), names(result));
        assertTrue(result.hasMore());
        assertEquals(20, result.getTotalResults());
    }

    @Test
    public void lastPageEndingExactlyAtTotal() throws Exception {
        ListSetsResult result = setRepository(10, 5, 5).retrieveSets(15, 5);

        assertEquals(Arrays.asList("DDC 501", "DDC 502","DDC 503", "DDC 504", "DDC 505"), names(result));
        assertFalse(result.hasMore());
        assertEquals(20, result.getTotalResults());
    }

    @Test
    public void pageOneItemShortOfTotalHasMore() throws Exception {
        ListSetsResult result = setRepository(10, 5, 5).retrieveSets(0, 19);

        assertEquals(19, result.getResults().size());
        assertTrue(result.hasMore());
        assertEquals(20, result.getTotalResults());
    }

    @Test
    public void singlePageContainingEverything() throws Exception {
        ListSetsResult result = setRepository(10, 5, 5).retrieveSets(0, 100);

        List<String> names = names(result);
        assertEquals("Community 1", names.getFirst());
        assertEquals("Community 10", names.get(9));
        assertEquals("Collection 1", names.get(10));
        assertEquals("Collection 5", names.get(14));
        assertEquals("DDC 501", names.get(15));
        assertEquals("DDC 505", names.getLast());
        assertFalse(result.hasMore());
        assertEquals(20, result.getTotalResults());
    }

    @Test
    public void offsetBeyondTotalReturnsNothing() throws Exception {
        ListSetsResult result = setRepository(10, 5, 5).retrieveSets(21, 4);

        assertTrue(result.getResults().isEmpty());
        assertFalse(result.hasMore());
        assertEquals(20, result.getTotalResults());
    }

    @Test
    public void offsetEqualToTotalReturnsNothing() throws Exception {
        ListSetsResult result = setRepository(10, 5, 5).retrieveSets(20, 4);

        assertTrue(result.getResults().isEmpty());
        assertFalse(result.hasMore());
        assertEquals(20, result.getTotalResults());
    }

    @Test
    public void offsetOneShortOfToTotalReturnsLastSet() throws Exception {
        ListSetsResult result = setRepository(10, 5, 5).retrieveSets(19, 4);

        assertEquals(List.of("DDC 505"), names(result));
        assertFalse(result.hasMore());
        assertEquals(20, result.getTotalResults());
    }

    @Test
    public void noSetsAtAll() throws Exception {
        ListSetsResult result = setRepository(0, 0, 0).retrieveSets(0, 10);

        assertTrue(result.getResults().isEmpty());
        assertFalse(result.hasMore());
        assertEquals(0, result.getTotalResults());
    }

    @Test
    public void pagingThroughEverythingYieldsEachSetExactlyOnceInOrder() throws Exception {
        DSpaceSetRepository repository = setRepository(10, 5, 5);
        List<String> collected = new ArrayList<>();
        int offset = 0;
        int length = 4;
        ListSetsResult result;
        do {
            result = repository.retrieveSets(offset, length);
            collected.addAll(names(result));
            offset += length;
        } while (result.hasMore());

        assertEquals(
            Arrays.asList("Community 1", "Community 2", "Community 3", "Community 4", "Community 5",
                "Community 6", "Community 7", "Community 8", "Community 9", "Community 10",
                "Collection 1", "Collection 2", "Collection 3", "Collection 4", "Collection 5",
                "DDC 501", "DDC 502", "DDC 503", "DDC 504", "DDC 505"),
            collected);
    }
}
