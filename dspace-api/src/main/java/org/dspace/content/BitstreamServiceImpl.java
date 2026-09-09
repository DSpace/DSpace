/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content;

import static org.apache.commons.lang3.StringUtils.startsWith;

import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.Spliterators;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import jakarta.annotation.Nullable;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.Logger;
import org.dspace.app.mediafilter.FormatFilter;
import org.dspace.app.mediafilter.service.MediaFilterService;
import org.dspace.app.requestitem.RequestItem;
import org.dspace.app.requestitem.service.RequestItemService;
import org.dspace.authorize.AuthorizeException;
import org.dspace.authorize.ResourcePolicy;
import org.dspace.authorize.service.AuthorizeService;
import org.dspace.content.dao.BitstreamDAO;
import org.dspace.content.service.BitstreamFormatService;
import org.dspace.content.service.BitstreamLinkingService;
import org.dspace.content.service.BitstreamService;
import org.dspace.content.service.BundleService;
import org.dspace.content.service.ItemService;
import org.dspace.core.Constants;
import org.dspace.core.Context;
import org.dspace.core.LogHelper;
import org.dspace.core.exception.SQLRuntimeException;
import org.dspace.core.factory.CoreServiceFactory;
import org.dspace.event.DetailType;
import org.dspace.event.Event;
import org.dspace.event.EventDetail;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.dspace.storage.bitstore.service.BitstreamStorageService;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Service implementation for the Bitstream object.
 * This class is responsible for all business logic calls for the Bitstream object and is autowired by spring.
 * This class should never be accessed directly.
 *
 * @author kevinvandevelde at atmire.com
 */
public class BitstreamServiceImpl extends DSpaceObjectServiceImpl<Bitstream> implements BitstreamService {

    /**
     * log4j logger
     */
    private static final Logger log
            = org.apache.logging.log4j.LogManager.getLogger();


    @Autowired(required = true)
    protected BitstreamDAO bitstreamDAO;
    @Autowired(required = true)
    protected ItemService itemService;


    @Autowired(required = true)
    protected AuthorizeService authorizeService;
    @Autowired(required = true)
    protected BitstreamFormatService bitstreamFormatService;
    @Autowired(required = true)
    protected BundleService bundleService;
    @Autowired(required = true)
    protected BitstreamStorageService bitstreamStorageService;
    @Autowired(required = true)
    protected RequestItemService requestItemService;
    @Autowired(required = true)
    protected BitstreamLinkingService bitstreamLinkingService;
    @Autowired(required = true)
    protected ConfigurationService configurationService;
    @Autowired
    protected MediaFilterService mediaFilterService;

    protected BitstreamServiceImpl() {
        super();
    }

    @Override
    public Bitstream find(Context context, UUID id) throws SQLException {
        Bitstream bitstream = bitstreamDAO.findByID(context, Bitstream.class, id);

        if (bitstream == null) {
            if (log.isDebugEnabled()) {
                log.debug(LogHelper.getHeader(context, "find_bitstream",
                                               "not_found,bitstream_id=" + id));
            }

            return null;
        }

        // not null, return Bitstream
        if (log.isDebugEnabled()) {
            log.debug(LogHelper.getHeader(context, "find_bitstream",
                                           "bitstream_id=" + id));
        }

        return bitstream;
    }

    @Override
    public List<Bitstream> findAll(Context context) throws SQLException {
        return bitstreamDAO.findAll(context, Bitstream.class);
    }

    @Override
    public Bitstream clone(Context context, Bitstream bitstream)
            throws SQLException, AuthorizeException {
        Bitstream clonedBitstream = null;
        context.turnOffAuthorisationSystem();
        try {
            // Create a new bitstream with a new ID.
            clonedBitstream = bitstreamDAO.create(context, new Bitstream());
            // Set the internal identifier, file size, checksum, and
            // checksum algorithm as same as the given bitstream.
            clonedBitstream.setInternalId(bitstream.getInternalId());
            clonedBitstream.setSizeBytes(bitstream.getSizeBytes());
            clonedBitstream.setChecksum(bitstream.getChecksum());
            clonedBitstream.setChecksumAlgorithm(bitstream.getChecksumAlgorithm());
            clonedBitstream.setFormat(bitstream.getBitstreamFormat());
            clonedBitstream.setStoreNumber(bitstream.getStoreNumber());

            bitstreamLinkingService.cloneMetadata(context, bitstream, clonedBitstream);
            update(context, clonedBitstream);
        } finally {
            context.restoreAuthSystemState();
        }
        return clonedBitstream;
    }

    @Override
    public Iterator<Bitstream> findAll(Context context, int limit, int offset) throws SQLException {
        return bitstreamDAO.findAll(context, limit, offset);
    }

    @Override
    public Bitstream create(Context context, InputStream is) throws IOException, SQLException {
        // Store the bits
        UUID bitstreamID = bitstreamStorageService.store(context, bitstreamDAO.create(context, new Bitstream()), is);

        log.info(LogHelper.getHeader(context, "create_bitstream",
                                      "bitstream_id=" + bitstreamID));

        // Set the format to "unknown"
        Bitstream bitstream = find(context, bitstreamID);
        setFormat(context, bitstream, null);

        context.addEvent(
            new Event(Event.CREATE, Constants.BITSTREAM, bitstreamID,
                bitstream.getChecksum(), DetailType.BITSTREAM_CHECKSUM,
                getIdentifiers(context, bitstream)));

        return bitstream;
    }

    @Override
    public Bitstream create(Context context, Bundle bundle, InputStream is)
        throws IOException, SQLException, AuthorizeException {
        // Check authorisation
        authorizeService.authorizeAction(context, bundle, Constants.ADD);

        Bitstream b = create(context, is);
        bundleService.addBitstream(context, bundle, b);
        UUID itemUUID = getItem(b).stream().findFirst().map(Item::getID).orElse(null);
        context.addEvent(
            new Event(Event.CREATE, Constants.BITSTREAM, b.getID(), Constants.ITEM, itemUUID,
                b.getChecksum(), DetailType.BITSTREAM_CHECKSUM, getIdentifiers(context, b)));
        return b;
    }

    @Override
    public Bitstream replace(Context context, Bitstream oldBitstream, Bitstream newBitstream, boolean replaceName)
        throws SQLException, AuthorizeException, IOException {

        if (!configurationService.getBooleanProperty("replace-bitstream.enabled", false)) {
            throw new IllegalStateException("Bitstream replacement is not enabled");
        }

        Bundle firstBundle = oldBitstream.getBundles().get(0);
        if (firstBundle == null) {
            throw new IllegalArgumentException(
                String.format("Can't replace bitstream (id:%s) that isn't in a bundle", oldBitstream.getID()));
        }
        bundleService.addBitstream(context, firstBundle, newBitstream);
        newBitstream.setFormat(bitstreamFormatService.guessFormat(context, newBitstream));

        String newBitstreamName = oldBitstream.getName();
        if (replaceName) {
            // Undo title change of copy function
            newBitstreamName = newBitstream.getName();
        } else if (
            !Objects.equals(
                FilenameUtils.getExtension(newBitstream.getName()),
                FilenameUtils.getExtension(oldBitstream.getName()))
        ) {
            newBitstreamName = String.join(
                ".",
                FilenameUtils.removeExtension(oldBitstream.getName()),
                FilenameUtils.getExtension(newBitstream.getName())
            );
        }
        bitstreamLinkingService.replaceMetadata(context, oldBitstream, newBitstream, newBitstreamName);
        // Move bitstream policies
        List<ResourcePolicy> oldResourcePolicies = oldBitstream.getResourcePolicies();
        authorizeService.removeAllPolicies(context, newBitstream);
        authorizeService.addPolicies(context, oldResourcePolicies, newBitstream);

        // Restore primary if needed
        if (firstBundle.getPrimaryBitstream() == oldBitstream) {
            firstBundle.unsetPrimaryBitstreamID();
            firstBundle.setPrimaryBitstreamID(newBitstream);
        }
        Item item = (Item) getParentObject(context, oldBitstream);
        if (item != null) {
            deleteDerivedBitstreams(context, item, oldBitstream);
        }
        for (Bundle bundle: oldBitstream.getBundles()) {
            // Add new bitstream to all other bundles old bitstream was in
            if (!bundle.getID().equals(firstBundle.getID())) {
                bundleService.addBitstream(context, bundle, newBitstream);
            }
            // Restore order of bitstreams in every bundle
            restoreOrderOfBitstreams(context, bundle, oldBitstream, newBitstream);
            // Remove old bitstream from every bundle
            bundle.removeBitstream(oldBitstream);
        }
        delete(context, oldBitstream);
        return newBitstream;
    }

    private void deleteDerivedBitstreams(Context context, Item item, Bitstream bitstream) {
        String[] filterNames = DSpaceServicesFactory.getInstance().getConfigurationService()
                                   .getArrayProperty("filter.plugins");
        for (String filterName : filterNames) {
            //get filter of this name & add to list of filters
            FormatFilter filter = (FormatFilter) CoreServiceFactory.getInstance().getPluginService()
                                                     .getNamedPlugin(FormatFilter.class, filterName);
            if (filter == null) {
                continue;
            }
            try {
                List<Bitstream> derivedBitstreamList =
                    mediaFilterService.getBitstreamsDerivedFromFilter(item, bitstream, filter).getLeft();
                for (Bitstream derivedBitstream : derivedBitstreamList) {
                    delete(context, derivedBitstream);
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    /**
     * Restores the original order of bitstreams after replacing a bitstream in its bundle.
     * @param context the current DSpace context
     * @param bundle the bundle we want ro restore the order of bitstreams froms
     * @param oldBitstream the old bitstream object we are removing
     * @param newBitstream the new bitstream object that will be replacing the oldBistream
     */
    private void restoreOrderOfBitstreams(Context context, Bundle bundle, Bitstream oldBitstream,
                                          Bitstream newBitstream) throws AuthorizeException, SQLException {

        Bitstream[] bitstreams = bundle.getBitstreams().toArray(Bitstream[]::new);
        UUID[] newBitstreamOrder = new UUID[bitstreams.length];
        for (int i = 0; i < bitstreams.length; i++) {
            if (bitstreams[i].getID() == oldBitstream.getID()) {
                newBitstreamOrder[i] = newBitstream.getID();
            } else if (bitstreams[i].getID() == newBitstream.getID()) {
                newBitstreamOrder[i] = oldBitstream.getID();
            } else {
                newBitstreamOrder[i] = bitstreams[i].getID();
            }
        }
        // Set the new order in our bundle !
        bundleService.setOrder(context, bundle, newBitstreamOrder);
        bundleService.update(context, bundle);
    }

    @Override
    public Bitstream register(Context context, Bundle bundle, int assetstore, String bitstreamPath)
        throws IOException, SQLException, AuthorizeException {
        // check authorisation
        authorizeService.authorizeAction(context, bundle, Constants.ADD);

        Bitstream bitstream = register(context, assetstore, bitstreamPath);

        bundleService.addBitstream(context, bundle, bitstream);
        return bitstream;
    }

    /**
     * Register a new bitstream, with a new ID.  The checksum and file size
     * are calculated.  This method is not public, and does not check
     * authorisation; other methods such as Bundle.createBitstream() will
     * check authorisation.  The newly created bitstream has the "unknown"
     * format.
     *
     * @param context       DSpace context object
     * @param assetstore    corresponds to an assetstore in dspace.cfg
     * @param bitstreamPath the path and filename relative to the assetstore
     * @return the newly registered bitstream
     * @throws IOException        if IO error
     * @throws SQLException       if database error
     * @throws AuthorizeException if authorization error
     */
    @Override
    public Bitstream register(Context context,
                              int assetstore, String bitstreamPath)
        throws IOException, SQLException, AuthorizeException {
        // Store the bits
        Bitstream bitstream = bitstreamDAO.create(context, new Bitstream());
        bitstreamStorageService.register(
            context, bitstream, assetstore, bitstreamPath);

        log.info(LogHelper.getHeader(context,
                                      "create_bitstream",
                                      "bitstream_id=" + bitstream.getID()));

        // Set the format to "unknown"
        setFormat(context, bitstream, null);

        context.addEvent(new Event(Event.CREATE, Constants.BITSTREAM,
                bitstream.getID(), bitstream.getChecksum(), DetailType.BITSTREAM_CHECKSUM,
                getIdentifiers(context, bitstream)));

        return bitstream;
    }

    @Override
    public void setUserFormatDescription(Context context, Bitstream bitstream, String desc) throws SQLException {
        setFormat(context, bitstream, null);
        setMetadataSingleValue(context, bitstream, MetadataSchemaEnum.DC.getName(), "format", null, null, desc);
    }

    @Override
    public String getFormatDescription(Context context, Bitstream bitstream) throws SQLException {
        if (bitstream.getFormat(context).getShortDescription().equals("Unknown")) {
            // Get user description if there is one
            String desc = bitstream.getUserFormatDescription();

            if (desc == null) {
                return "Unknown";
            }

            return desc;
        }

        // not null or Unknown
        return bitstream.getFormat(context).getShortDescription();
    }

    @Override
    public void setFormat(Context context, Bitstream bitstream, BitstreamFormat bitstreamFormat) throws SQLException {
        // FIXME: Would be better if this didn't throw an SQLException,
        // but we need to find the unknown format!
        if (bitstreamFormat == null) {
            // Use "Unknown" format
            bitstreamFormat = bitstreamFormatService.findUnknown(context);
        }

        // Remove user type description
        clearMetadata(context, bitstream, MetadataSchemaEnum.DC.getName(), "format", null, Item.ANY);

        // Update the ID in the table row
        bitstream.setFormat(bitstreamFormat);
    }

    @Override
    public void update(Context context, Bitstream bitstream) throws SQLException, AuthorizeException {
        // Check authorisation
        authorizeService.authorizeAction(context, bitstream, Constants.WRITE);

        log.info(LogHelper.getHeader(context, "update_bitstream",
                                      "bitstream_id=" + bitstream.getID()));
        super.update(context, bitstream);
        if (bitstream.isModified()) {
            context.addEvent(new Event(Event.MODIFY, Constants.BITSTREAM, bitstream.getID(), null,
                                       getIdentifiers(context, bitstream)));
            bitstream.setModified();
        }
        if (bitstream.isMetadataModified()) {
            UUID itemUUID = getItem(bitstream).stream().findFirst().map(Item::getID).orElse(null);
            context.addEvent(
                    new Event(Event.MODIFY_METADATA, Constants.BITSTREAM, bitstream.getID(),
                            Constants.ITEM, itemUUID,
                            bitstream.getMetadataEventDetails(), DetailType.DSO_SUMMARY,
                            getIdentifiers(context, bitstream)));
            bitstream.clearModified();
            bitstream.clearDetails();
            bitstream.clearMetadataEventDetails();
        }

        bitstreamDAO.save(context, bitstream);
    }

    @Override
    public void delete(Context context, Bitstream bitstream) throws SQLException, AuthorizeException {

        // changed to a check on delete
        // Check authorisation
        authorizeService.authorizeAction(context, bitstream, Constants.DELETE);
        log.info(LogHelper.getHeader(context, "delete_bitstream",
                                      "bitstream_id=" + bitstream.getID()));

        ArrayList<EventDetail> detailList = new ArrayList<>();
        detailList.add(new EventDetail(DetailType.BITSTREAM_SEQUENCE_ID, String.valueOf(bitstream.getSequenceID())));
        detailList.add(new EventDetail(DetailType.BITSTREAM_CHECKSUM, bitstream.getChecksum()));

        UUID itemUUID = getItem(bitstream).stream().findFirst().map(Item::getID).orElse(null);

        context.addEvent(new Event(Event.DELETE, Constants.BITSTREAM, bitstream.getID(), Constants.ITEM, itemUUID,
            detailList, getIdentifiers(context, bitstream)));

        // Remove bitstream itself
        bitstream.setDeleted(true);
        update(context, bitstream);

        //Remove our bitstream from all our bundles
        final List<Bundle> bundles = bitstream.getBundles();
        for (Bundle bundle : bundles) {
            authorizeService.authorizeAction(context, bundle, Constants.REMOVE);
            //We also need to remove the bitstream id when it's set as bundle's primary bitstream
            if (bitstream.equals(bundle.getPrimaryBitstream())) {
                bundle.unsetPrimaryBitstreamID();
            }
            bundle.removeBitstream(bitstream);
        }

        //Remove all bundles from the bitstream object, clearing the connection in 2 ways
        bundles.clear();

        // Remove any RequestItem entities associated with this bitstream ensuring there are no requests referencing
        // a deleted bitstream
        Iterator<RequestItem> requestItems = requestItemService.findByBitstreamId(context, bitstream.getID());
        while (requestItems.hasNext()) {
            requestItemService.delete(context, requestItems.next());
        }

        // Remove policies only after the bitstream has been updated (otherwise the current user has not WRITE rights)
        authorizeService.removeAllPolicies(context, bitstream);
    }

    @Override
    public int getSupportsTypeConstant() {
        return Constants.BITSTREAM;
    }

    @Override
    public InputStream retrieve(Context context, Bitstream bitstream)
        throws IOException, SQLException, AuthorizeException {
        // Maybe should return AuthorizeException??
        authorizeService.authorizeAction(context, bitstream, Constants.READ);

        return bitstreamStorageService.retrieve(context, bitstream);
    }

    @Override
    public boolean isRegisteredBitstream(Bitstream bitstream) {
        return bitstreamStorageService.isRegisteredBitstream(bitstream.getInternalId());
    }

    @Override
    public DSpaceObject getParentObject(Context context, Bitstream bitstream) throws SQLException {
        List<Bundle> bundles = bitstream.getBundles();
        if (CollectionUtils.isNotEmpty(bundles)) {
            // the ADMIN action is not allowed on Bundle object so skip to the item
            Item item = (Item) bundleService.getParentObject(context, bundles.iterator().next());
            if (item != null) {
                return item;
            } else {
                return null;
            }
        } else if (bitstream.getCommunity() != null) {
            return bitstream.getCommunity();
        } else if (bitstream.getCollection() != null) {
            return bitstream.getCollection();
        }
        return null;
    }

    @Override
    public void updateLastModified(Context context, Bitstream bitstream) {
        //Also fire a modified event since the bitstream HAS been modified
        context.addEvent(
            new Event(Event.MODIFY, Constants.BITSTREAM, bitstream.getID(), null, getIdentifiers(context, bitstream)));
    }

    @Override
    public List<Bitstream> findDeletedBitstreams(Context context, int limit, int offset) throws SQLException {
        return bitstreamDAO.findDeletedBitstreams(context, limit, offset);
    }

    @Override
    public void expunge(Context context, Bitstream bitstream) throws SQLException, AuthorizeException {
        authorizeService.authorizeAction(context, bitstream, Constants.DELETE);
        if (!bitstream.isDeleted()) {
            throw new IllegalStateException("Bitstream " + bitstream.getID().toString()
                    + " must be deleted before it can be removed from the database.");
        }

        // Defensively remove any remaining bundle2bitstream references.
        // Normally delete() already cleans these up, but orphaned rows from
        // historical bugs can cause FK constraint violations on hard-delete.
        final List<Bundle> bundles = bitstream.getBundles();
        for (Bundle bundle : bundles) {
            if (bitstream.equals(bundle.getPrimaryBitstream())) {
                bundle.unsetPrimaryBitstreamID();
            }
            bundle.removeBitstream(bitstream);
        }
        bundles.clear();

        // Remove any orphaned request items referencing this bitstream
        Iterator<RequestItem> requestItems = requestItemService.findByBitstreamId(context, bitstream.getID());
        while (requestItems.hasNext()) {
            requestItemService.delete(context, requestItems.next());
        }

        // Remove any remaining authorization policies
        authorizeService.removeAllPolicies(context, bitstream);

        bitstreamDAO.delete(context, bitstream);
    }

    @Override
    public List<Bitstream> findDuplicateInternalIdentifier(Context context, Bitstream bitstream) throws SQLException {
        return bitstreamDAO.findDuplicateInternalIdentifier(context, bitstream);
    }

    @Override
    public Iterator<Bitstream> getItemBitstreams(Context context, Item item) throws SQLException {
        return bitstreamDAO.findByItem(context, item);
    }


    @Override
    public Iterator<Bitstream> getCollectionBitstreams(Context context, Collection collection) throws SQLException {
        return bitstreamDAO.findByCollection(context, collection);

    }

    @Override
    public Iterator<Bitstream> getCommunityBitstreams(Context context, Community community) throws SQLException {
        return bitstreamDAO.findByCommunity(context, community);
    }

    @Override
    public List<Bitstream> findBitstreamsWithNoRecentChecksum(Context context) throws SQLException {
        return bitstreamDAO.findBitstreamsWithNoRecentChecksum(context);
    }

    @Override
    public Bitstream getBitstreamByName(Item item, String bundleName, String bitstreamName) throws SQLException {
        List<Bundle> bundles = itemService.getBundles(item, bundleName);
        for (int i = 0; i < bundles.size(); i++) {
            Bundle bundle = bundles.get(i);
            List<Bitstream> bitstreams = bundle.getBitstreams();
            for (int j = 0; j < bitstreams.size(); j++) {
                Bitstream bitstream = bitstreams.get(j);
                if (Strings.CS.equals(bitstream.getName(), bitstreamName)) {
                    return bitstream;
                }
            }
        }
        return null;
    }

    @Override
    public Bitstream getFirstBitstream(Item item, String bundleName) throws SQLException {
        List<Bundle> bundles = itemService.getBundles(item, bundleName);
        if (CollectionUtils.isNotEmpty(bundles)) {
            List<Bitstream> bitstreams = bundles.get(0).getBitstreams();
            if (CollectionUtils.isNotEmpty(bitstreams)) {
                return bitstreams.get(0);
            }
        }
        return null;
    }

    /**
     * Find the bitstream to show as thumbnail for the given bitstream. Candidates are looked up in this order, and
     * the first one passing {@link #isValidThumbnail} is returned:
     * <ol>
     *   <li>a bitstream in the item's THUMBNAIL bundle named after the given bitstream plus an extension
     *       (e.g. {@code file.pdf.jpg});</li>
     *   <li>the same lookup in the item's PREVIEW bundle, used when there is no usable THUMBNAIL;</li>
     *   <li>the given bitstream itself, if it is a valid thumbnail (e.g. a small image).</li>
     * </ol>
     *
     * @param context   the DSpace context
     * @param bitstream the bitstream to find a thumbnail for
     * @return the thumbnail bitstream, or null if none is found
     * @throws SQLException if a database error occurs
     */
    @Override
    public Bitstream getThumbnail(Context context, Bitstream bitstream) throws SQLException {
        Pattern pattern = getBitstreamNamePattern(bitstream);

        for (Bundle bundle : bitstream.getBundles()) {
            for (Item item : bundle.getItems()) {
                for (Bundle thumbnails : itemService.getBundles(item, "THUMBNAIL")) {
                    for (Bitstream thumbnail : thumbnails.getBitstreams()) {
                        if (pattern.matcher(thumbnail.getName()).matches() &&
                            isValidThumbnail(context, thumbnail)) {
                            return thumbnail;
                        }
                    }
                }

                for (Bundle thumbnails : itemService.getBundles(item, "PREVIEW")) {
                    for (Bitstream thumbnail : thumbnails.getBitstreams()) {
                        if (pattern.matcher(thumbnail.getName()).matches() &&
                            isValidThumbnail(context, thumbnail)) {
                            return thumbnail;
                        }
                    }
                }

                if (isValidThumbnail(context, bitstream)) {
                    return bitstream;
                }
            }
        }

        return null;
    }

    protected Pattern getBitstreamNamePattern(Bitstream bitstream) {
        if (bitstream.getName() != null) {
            return Pattern.compile("^" + Pattern.quote(bitstream.getName()) + ".([^.]+)$");
        }
        return Pattern.compile("^" + bitstream.getName() + ".([^.]+)$");
    }

    /**
     * Check whether a bitstream can be shown as a thumbnail. It must have an image/* MIME type and its size must
     * not exceed {@code dynamic.layout.thumbnail.maxsize} (in bytes, default 250000). The size is an upper limit,
     * small files are always accepted.
     *
     * @param context   the DSpace context
     * @param thumbnail the candidate bitstream, may be null
     * @return true if the bitstream is usable as a thumbnail
     * @throws SQLException if a database error occurs
     */
    @Override
    public boolean isValidThumbnail(Context context, Bitstream thumbnail) throws SQLException {
        if (thumbnail == null) {
            return false;
        }
        int maxSize = configurationService.getIntProperty("dynamic.layout.thumbnail.maxsize", 250000);
        if (thumbnail.getSizeBytes() > maxSize) {
            log.debug("Bitstream {} is not a valid thumbnail: size {} exceeds dynamic.layout.thumbnail.maxsize ({})",
                      thumbnail.getID(), thumbnail.getSizeBytes(), maxSize);
            return false;
        }
        String mimeType = thumbnail.getFormat(context).getMIMEType();
        if (!Strings.CI.contains(mimeType, "image/")) {
            log.debug("Bitstream {} is not a valid thumbnail: MIME type {} is not an image",
                      thumbnail.getID(), mimeType);
            return false;
        }
        return true;
    }

    @Override
    public BitstreamFormat getFormat(Context context, Bitstream bitstream) throws SQLException {
        if (bitstream.getBitstreamFormat() == null) {
            return bitstreamFormatService.findUnknown(context);
        } else {
            return bitstream.getBitstreamFormat();
        }
    }

    @Override
    public Iterator<Bitstream> findByStoreNumber(Context context, Integer storeNumber) throws SQLException {
        return bitstreamDAO.findByStoreNumber(context, storeNumber);
    }

    @Override
    public Long countByStoreNumber(Context context, Integer storeNumber) throws SQLException {
        return bitstreamDAO.countByStoreNumber(context, storeNumber);
    }

    @Override
    public int countTotal(Context context) throws SQLException {
        return bitstreamDAO.countRows(context);
    }

    @Override
    public Bitstream findByIdOrLegacyId(Context context, String id) throws SQLException {
        try {
            if (StringUtils.isNumeric(id)) {
                return findByLegacyId(context, Integer.parseInt(id));
            } else {
                return find(context, UUID.fromString(id));
            }
        } catch (IllegalArgumentException e) {
            // Not a valid legacy ID or valid UUID
            return null;
        }
    }

    @Override
    public Bitstream findByLegacyId(Context context, int id) throws SQLException {
        return bitstreamDAO.findByLegacyId(context, id, Bitstream.class);

    }

    @Override
    public int countDeletedBitstreams(Context context) throws SQLException {
        return bitstreamDAO.countDeleted(context);
    }

    @Override
    public int countBitstreamsWithoutPolicy(Context context) throws SQLException {
        return bitstreamDAO.countWithNoPolicy(context);
    }

    @Override
    public List<Bitstream> getNotReferencedBitstreams(Context context) throws SQLException {
        return bitstreamDAO.getNotReferencedBitstreams(context);
    }

    @Nullable
    @Override
    public Long getLastModified(Bitstream bitstream) throws IOException {
        return bitstreamStorageService.getLastModified(bitstream);
    }

    @Override
    public List<Bitstream> findShowableByItem(Context context, UUID itemId, String bundleName,
                                              Map<String, String> filterMetadata) throws SQLException {

        return streamOf(bitstreamDAO.findShowableByItem(context, itemId, bundleName))
            .filter(bitstream -> hasAllMetadataValues(bitstream, filterMetadata))
            .collect(Collectors.toList());

    }

    @Override
    public List<Bitstream> findByItemAndBundleAndMetadata(Context context, Item item, String bundleName,
                                                          Map<String, String> filterMetadata) {

        try {

            return streamOf(bitstreamDAO.findByItemAndBundle(context, item.getID(), bundleName))
                .filter(bitstream -> hasAllMetadataValues(bitstream, filterMetadata))
                .collect(Collectors.toList());

        } catch (SQLException ex) {
            throw new SQLRuntimeException(ex);
        }

    }

    private boolean hasAllMetadataValues(Bitstream bitstream, Map<String, String> filterMetadata) {
        return filterMetadata.keySet().stream()
                             .allMatch(metadataField -> hasMetadataValue(bitstream, metadataField,
                                                                         filterMetadata.get(metadataField)));
    }

    private boolean hasMetadataValue(Bitstream bitstream, String metadataField, String value) {
        if (StringUtils.isEmpty(metadataField) || StringUtils.isEmpty(value)) {
            return true;
        }
        List<MetadataValue> metadata = bitstream.getMetadata().stream()
                                                .filter(metadataValue -> metadataValue.getMetadataField().toString('.')
                                                                                      .equals(metadataField))
                                                .collect(Collectors.toList());
        if (isNegativeMatch(value) && metadata.size() == 0) {
            return true;
        }
        if (isNegativeMatch(value)) {
            return metadata.stream().allMatch(metadataValue -> matchesMetadataValue(metadataValue, value));
        }
        return metadata.stream().anyMatch(metadataValue -> matchesMetadataValue(metadataValue, value));
    }

    private boolean isNegativeMatch(String value) {
        return startsWith(value, "!");
    }

    private boolean isRegexMatch(String value) {
        String tmpValue = value;
        if (isNegativeMatch(value)) {
            tmpValue = value.substring(1);
        }
        return startsWith(tmpValue, "(") && StringUtils.endsWith(tmpValue, ")");
    }

    private String getMatchValue(String value) {
        String tmpValue = value;
        if (isNegativeMatch(value)) {
            tmpValue = value.substring(1);
        }
        if (isRegexMatch(tmpValue)) {
            return tmpValue.substring(1, tmpValue.length() - 1);
        }
        return tmpValue;
    }

    private boolean matchesMetadataValue(MetadataValue metadataValue, String value) {
        boolean isNegative = isNegativeMatch(value);
        boolean matchResult = false;
        if (isRegexMatch(value)) {
            matchResult = metadataValue.getValue().matches(getMatchValue(value));
        } else {
            matchResult = StringUtils.equals(metadataValue.getValue(), getMatchValue(value));
        }
        if (isNegative) {
            return !matchResult;
        } else {
            return matchResult;
        }
    }

    private Stream<Bitstream> streamOf(Iterator<Bitstream> iterator) {
        return StreamSupport.stream(Spliterators.spliteratorUnknownSize(iterator, 0), false);
    }

    @Override
    public boolean isInBundle(Bitstream bitstream, java.util.Collection<String> bundleNames) throws SQLException {
        Set<String> bundles =
            bitstream.getBundles()
                     .stream()
                     .map(Bundle::getName)
                     .collect(Collectors.toSet());
        return bundleNames.stream().anyMatch(bundles::contains);
    }

    private Optional<Item> getItem(Bitstream bitstream) throws SQLException {
        return bitstream.getBundles().stream()
            .flatMap(bundle -> bundle.getItems().stream())
            .findFirst();
    }

    @Override
    public boolean exists(Context context, UUID id) throws SQLException {
        return this.bitstreamDAO.exists(context, Bitstream.class, id);
    }
}
