/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.xoai.services.impl.xoai;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.lyncode.xoai.dataprovider.core.ListSetsResult;
import com.lyncode.xoai.dataprovider.core.Set;
import com.lyncode.xoai.dataprovider.services.api.SetRepository;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.DSpaceObject;
import org.dspace.content.MetadataField;
import org.dspace.content.MetadataSchemaEnum;
import org.dspace.content.MetadataValue;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.CollectionService;
import org.dspace.content.service.CommunityService;
import org.dspace.content.service.MetadataFieldService;
import org.dspace.content.service.MetadataValueService;
import org.dspace.core.Context;
import org.dspace.handle.factory.HandleServiceFactory;
import org.dspace.handle.service.HandleService;
import org.dspace.xoai.data.DSpaceSet;
import org.dspace.xoai.util.DdcUtils;

/**
 * @author Lyncode Development Team (dspace at lyncode dot com)
 */
public class DSpaceSetRepository implements SetRepository {
    private static final Logger log = LogManager.getLogger(DSpaceSetRepository.class);

    private final Context _context;

    private final HandleService handleService;
    private final CommunityService communityService;
    private final CollectionService collectionService;
    private final MetadataFieldService metadataFieldService;
    private final MetadataValueService metadataValueService;

    public DSpaceSetRepository(Context context) {
        _context = context;
        handleService = HandleServiceFactory.getInstance().getHandleService();
        communityService = ContentServiceFactory.getInstance().getCommunityService();
        collectionService = ContentServiceFactory.getInstance().getCollectionService();
        metadataFieldService = ContentServiceFactory.getInstance().getMetadataFieldService();
        metadataValueService = ContentServiceFactory.getInstance().getMetadataValueService();
    }

    private int getCommunityCount() {
        try {
            return communityService.countTotal(_context);
        } catch (SQLException e) {
            log.error(e.getMessage(), e);
        }
        return 0;
    }

    private int getCollectionCount() {
        try {
            return collectionService.countTotal(_context);
        } catch (SQLException e) {
            log.error(e.getMessage(), e);
        }
        return 0;
    }

    /**
     * Produce a list of DSpaceCommunitySet.  The list is a segment of the full
     * list of Community ordered alphabetically by name.
     *
     * @param offset start this far down the list of Community.
     * @param length return up to this many Sets.
     * @return some Sets representing the Community list segment.
     */
    private List<Set> community(int offset, int length) {
        List<Set> array = new ArrayList<>();

        try {
            List<Community> communityList = communityService.findAll(_context, length, offset);

            for (Community community : communityList) {
                array.add(DSpaceSet.newDSpaceCommunitySet(
                    community.getHandle(),
                    community.getName()));
            }
        } catch (SQLException e) {
            log.error(e.getMessage(), e);
        }
        return array;
    }

    /**
     * Produce a list of DSpaceCollectionSet.  The list is a segment of the full
     * list of Collection ordered alphabetically by name.
     *
     * @param offset start this far down the list of Collection.
     * @param length return up to this many Sets.
     * @return some Sets representing the Collection list segment.
     */
    private List<Set> collection(int offset, int length) {
        List<Set> array = new ArrayList<>();

        try {
            List<Collection> collectionList = collectionService.findAll(_context, length, offset);

            for (Collection collection : collectionList) {
                array.add(DSpaceSet.newDSpaceCollectionSet(
                    collection.getHandle(),
                    collection.getName()));
            }
        } catch (SQLException e) {
            log.error(e.getMessage(), e);
        }
        return array;
    }

    /**
     * Produce a list of DDC DSpaceSet. The list is ordered alphanumerical by name.
     *
     * @return a list of all DDC Sets in the repository.
     */
    private List<Set> getDdcSets() {
        List<Set> array = new ArrayList<>();

        try {
            MetadataField ddcMetadataField = metadataFieldService.findByElement(
                _context,
                MetadataSchemaEnum.DC.getName(),
                "subject",
                "ddc");
            List<MetadataValue> ddcMetadataValues = metadataValueService.findDistinctValuesByField(
                _context,
                ddcMetadataField
            );
            List<String> ddcList = new ArrayList<>();
            for (MetadataValue ddcValue : ddcMetadataValues) {
                var ddcNumbers = DdcUtils.extractDdcNumbers(ddcValue.getValue());
                for (String ddcNumber : ddcNumbers) {
                    if (!ddcList.contains(ddcNumber)) {
                        ddcList.add(ddcNumber);
                    }
                }
            }
            Collections.sort(ddcList);
            for (String ddcNumber : ddcList) {
                array.add(DSpaceSet.newDSpaceDDCSet(ddcNumber));
                log.debug("DDC added to array: " + ddcNumber);
            }
        } catch (SQLException e) {
            log.error(e.getMessage(), e);
        }
        return array;
    }

    private int getDdcSetCount() {
        return getDdcSets().size();
    }

    private List<Set> ddcs(int offset, int length) {
        var ddcList = getDdcSets();
        int from = Math.min(offset, ddcList.size());
        int to = Math.min(offset + length, ddcList.size());
        return ddcList.subList(from, to);
    }

    /** A source of sets that can be paged independently (communities, collections, ...). */
    private interface SetSource {
        int count();
        List<Set> fetch(int offset, int length);
    }

    private List<SetSource> sources() {
        // Order here defines the order in the combined listing.
        return List.of(
            new SetSource() {
                public int count() {
                    return getCommunityCount();
                }
                public List<Set> fetch(int offset, int length) {
                    return community(offset, length);
                }
            },
            new SetSource() {
                public int count() {
                    return getCollectionCount();
                }
                public List<Set> fetch(int offset, int length) {
                    return collection(offset, length);
                }
            },
            new SetSource() {
                public int count() {
                    return getDdcSetCount();
                }
                public List<Set> fetch(int offset, int length) {
                    return ddcs(offset, length);
                }
            }
        );
    }

    @Override
    public ListSetsResult retrieveSets(int offset, int length) {
        // Only database sets (virtual sets are added by lyncode common library)
        log.debug("Querying sets. Offset: {} - Length: {}", offset, length);

        List<SetSource> sources = sources();
        int total = sources.stream().mapToInt(SetSource::count).sum();
        List<Set> result = new ArrayList<>();
        int sourceStart = 0;   // global index where the current source begins
        int remaining = length;

        for (SetSource source : sources) {
            int count = source.count();
            int sourceEnd = sourceStart + count;

            // Only touch sources that overlap the requested window
            if (remaining > 0 && offset < sourceEnd) {
                int localOffset = Math.max(0, offset - sourceStart);
                List<Set> page = source.fetch(localOffset, remaining);
                result.addAll(page);
                remaining -= page.size();
            }
            sourceStart = sourceEnd;
        }

        boolean hasMore = offset + length < total;
        log.debug("Total sets: {}. Has more results: {}", total, hasMore);
        return new ListSetsResult(hasMore, result, total);
    }

    @Override
    public boolean supportSets() {
        return true;
    }

    @Override
    public boolean exists(String setSpec) {
        if (setSpec.startsWith("col_")) {
            try {

                DSpaceObject dso = handleService.resolveToObject(_context,
                                                                 setSpec.replace("col_", "").replace("_", "/"));
                if (dso == null || !(dso instanceof Collection)) {
                    return false;
                }
                return true;
            } catch (SQLException ex) {
                log.error(ex.getMessage(), ex);
            }
        } else if (setSpec.startsWith("com_")) {
            try {
                DSpaceObject dso = handleService.resolveToObject(_context,
                                                                 setSpec.replace("com_", "").replace("_", "/"));
                if (dso == null || !(dso instanceof Community)) {
                    return false;
                }
                return true;
            } catch (SQLException ex) {
                log.error(ex.getMessage(), ex);
            }
        } else if (setSpec.startsWith("ddc:")) {
            var ddcs = getDdcSets();
            return ddcs.stream().anyMatch(ddcSet -> ddcSet.getSetSpec().equals(setSpec));
        }
        return false;
    }

}

