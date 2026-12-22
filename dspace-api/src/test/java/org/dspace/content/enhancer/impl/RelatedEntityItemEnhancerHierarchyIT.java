/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.enhancer.impl;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.administer.MetadataImporter;
import org.dspace.authorize.factory.AuthorizeServiceFactory;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.authority.AuthorityBackedRelationshipServiceImpl;
import org.dspace.content.authority.Choices;
import org.dspace.content.authority.factory.ContentAuthorityServiceFactory;
import org.dspace.content.authority.service.AuthorityBackedRelationshipService;
import org.dspace.content.enhancer.service.ItemEnhancerService;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.MetadataValueService;
import org.dspace.core.Constants;
import org.dspace.services.ConfigurationService;
import org.dspace.utils.DSpace;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Characterization tests for the Journal -> Volume -> Issue -> Publication hierarchy flattening described in
 * {@code wiki/sources/ds11-hierarchy-flattening-example.md}.
 *
 * <p>The rule under test: the primary value already carries the direct parent; additional values copy, one
 * hop at a time, the ancestors two or more hops up. Each additional is keyed by the relationship of the hop
 * it was copied across, while its {@code authority} must point at the real ancestor item, because that
 * authority is what lets a parent find all its descendants.</p>
 *
 * <p>The relationship configuration used here lives in {@code relationship-configuration-for-test.xml}.</p>
 */
public class RelatedEntityItemEnhancerHierarchyIT extends AbstractIntegrationTestWithDatabase {

    private static final String PRIMARY_JOURNAL = "ds-rel-test.ispartof.journal";
    private static final String PRIMARY_VOLUME = "ds-rel-test.ispartof.volume";
    private static final String PRIMARY_ISSUE = "ds-rel-test.ispartof.issue";
    private static final String ADDITIONAL_JOURNAL_TITLE = "ds-rel-test.additional.journaltitle";
    private static final String ADDITIONAL_VOLUME_TITLE = "ds-rel-test.additional.volumetitle";

    private static final String JOURNAL_TITLE = "Journal of Tests";
    private static final String VOLUME_TITLE = "Volume 1";
    private static final String ISSUE_TITLE = "Issue 2";

    private ItemService itemService;
    private MetadataValueService metadataValueService;
    private ItemEnhancerService itemEnhancerService;
    private AuthorityBackedRelationshipService authorityBackedRelationshipService;
    private ConfigurationService configurationService;
    private final Map<String, Object> originalProperties = new HashMap<>();

    private Collection collection;

    /**
     * Initializes the services, loads the test metadata registry, and creates the community and collection
     * used by the tests.
     */
    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();

        DSpace dspace = new DSpace();
        itemService = ContentServiceFactory.getInstance().getItemService();
        metadataValueService = ContentServiceFactory.getInstance().getMetadataValueService();
        itemEnhancerService = dspace.getServiceManager().getServiceByName(
            "org.dspace.content.enhancer.service.ItemEnhancerService", ItemEnhancerService.class);
        authorityBackedRelationshipService = dspace.getServiceManager().getServiceByName(
            AuthorityBackedRelationshipServiceImpl.class.getCanonicalName(),
            AuthorityBackedRelationshipService.class);
        configurationService = dspace.getSingletonService(ConfigurationService.class);

        MetadataImporter.loadRegistry(configurationService.getProperty("dspace.dir")
            + "/config/registries/test-types.xml", false);

        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("community").build();
        collection = CollectionBuilder.createCollection(context, community).withName("collection").build();
        context.restoreAuthSystemState();
    }

    /**
     * Happy path with every field authority controlled: the authority of each additional must be the UUID of
     * the real ancestor, not the UUID of the direct parent.
     */
    @Test
    public void testAdditionalsCarryTheAuthorityOfTheRealAncestor() throws Exception {
        configureAuthorityControl(true);

        Hierarchy h = buildHierarchy();
        enhanceDownTheChain(h);

        // Volume: Journal is the direct parent, covered by the primary -> no additional at all
        assertThat(itemService.getMetadataByMetadataString(h.volume, ADDITIONAL_JOURNAL_TITLE), hasSize(0));

        // Issue: 1 additional (journal title, grandparent), authority = Journal
        MetadataValue issueJournal = single(h.issue, ADDITIONAL_JOURNAL_TITLE);
        assertThat(issueJournal.getValue(), equalTo(JOURNAL_TITLE));
        assertThat(issueJournal.getAuthority(), equalTo(h.journal.getID().toString()));

        // Publication: 2 additionals (volume title + journal title)
        MetadataValue pubVolume = single(h.publication, ADDITIONAL_VOLUME_TITLE);
        assertThat(pubVolume.getValue(), equalTo(VOLUME_TITLE));
        assertThat(pubVolume.getAuthority(), equalTo(h.volume.getID().toString()));

        MetadataValue pubJournal = single(h.publication, ADDITIONAL_JOURNAL_TITLE);
        assertThat(pubJournal.getValue(), equalTo(JOURNAL_TITLE));
        // This is the hierarchy requirement: the authority must be the ultimate ancestor (Journal)
        assertThat(pubJournal.getAuthority(), equalTo(h.journal.getID().toString()));
    }

    /**
     * The Volume stores its direct parent (Journal) only as the primary relationship metadata: no additional
     * duplicate of it may be created, not even after repeated enhancement.
     */
    @Test
    public void testVolumeDoesNotReceiveDuplicateAdditional() throws Exception {
        configureAuthorityControl(true);

        Hierarchy h = buildHierarchy();
        enhanceDownTheChain(h);
        enhanceDownTheChain(h);

        assertThat(itemService.getMetadataByMetadataString(h.volume, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
        assertThat(itemService.getMetadataByMetadataString(h.volume, ADDITIONAL_VOLUME_TITLE), hasSize(0));
        assertThat(single(h.volume, PRIMARY_JOURNAL).getAuthority(), equalTo(h.journal.getID().toString()));
    }

    /**
     * A change high in the tree must reach the descendants hop by hop. Here the Volume primary changes and
     * only the Publication is re-enhanced: enhancing an item first refreshes its ancestors, so the Issue is
     * refreshed too and the Publication does not keep a stale value.
     */
    @Test
    public void testAncestorChangeCascadesToDescendants() throws Exception {
        configureAuthorityControl(true);

        Hierarchy h = buildHierarchy();
        enhanceDownTheChain(h);

        context.turnOffAuthorisationSystem();
        itemService.clearMetadata(context, h.volume, "ds-rel-test", "ispartof", "journal", Item.ANY);
        itemService.addMetadata(context, h.volume, "ds-rel-test", "ispartof", "journal", null,
            "Renamed Journal", h.journal.getID().toString(), Choices.CF_ACCEPTED);
        itemService.update(context, h.volume);
        context.restoreAuthSystemState();
        context.commit();

        // Only the leaf is re-enhanced: enhancement refreshes the ancestors (Issue) before the item itself
        h.issue = context.reloadEntity(h.issue);
        h.publication = context.reloadEntity(h.publication);
        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, h.publication, false);
        context.restoreAuthSystemState();
        context.commit();

        h.issue = context.reloadEntity(h.issue);
        h.publication = context.reloadEntity(h.publication);
        assertThat(single(h.issue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo("Renamed Journal"));
        assertThat(single(h.issue, ADDITIONAL_JOURNAL_TITLE).getAuthority(),
            equalTo(h.journal.getID().toString()));
        assertThat(single(h.publication, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo("Renamed Journal"));
        assertThat(single(h.publication, ADDITIONAL_JOURNAL_TITLE).getAuthority(),
            equalTo(h.journal.getID().toString()));
    }

    /**
     * Deep mode cascades down through the hierarchy: moving the Issue to a Volume under another Journal
     * refreshes the Issue and its Publication descendants and removes the now-obsolete additionals.
     */
    @Test
    public void testDeepCascadeRefreshesDescendantsAndRemovesObsoleteAdditionals() throws Exception {
        configureAuthorityControl(true);

        Hierarchy h = buildHierarchy();
        enhanceDownTheChain(h);

        context.turnOffAuthorisationSystem();
        Item secondJournal = ItemBuilder.createItem(context, collection)
            .withTitle("Second Journal").withEntityType("Journal").inArchive().build();
        Item secondVolume = createChild("JournalVolume", "Second Volume", "ispartof", "journal",
            secondJournal, "Second Journal");
        promote(secondVolume, PRIMARY_JOURNAL, secondJournal);
        context.restoreAuthSystemState();
        context.commit();

        // Move the Issue to the second Volume, replacing its primary relationship.
        context.turnOffAuthorisationSystem();
        h.issue = context.reloadEntity(h.issue);
        itemService.clearMetadata(context, h.issue, "ds-rel-test", "ispartof", "volume", Item.ANY);
        itemService.update(context, h.issue);
        context.restoreAuthSystemState();
        context.commit();

        context.turnOffAuthorisationSystem();
        h.issue = context.reloadEntity(h.issue);
        MetadataValue newPrimary = itemService.addMetadata(context, h.issue, "ds-rel-test", "ispartof", "volume",
            null, "Second Volume", secondVolume.getID().toString(), Choices.CF_ACCEPTED);
        itemService.update(context, h.issue);
        authorityBackedRelationshipService.promoteResolvedAuthority(context, h.issue, newPrimary, secondVolume);
        context.restoreAuthSystemState();
        context.commit();

        // Deep-enhancing the changed ancestor cascades to its descendants.
        h.issue = context.reloadEntity(h.issue);
        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, h.issue, true);
        context.restoreAuthSystemState();
        context.commit();

        h.issue = context.reloadEntity(h.issue);
        h.publication = context.reloadEntity(h.publication);

        MetadataValue issueJournal = single(h.issue, ADDITIONAL_JOURNAL_TITLE);
        assertThat(issueJournal.getValue(), equalTo("Second Journal"));
        assertThat(issueJournal.getAuthority(), equalTo(secondJournal.getID().toString()));

        List<MetadataValue> pubVolume =
            itemService.getMetadataByMetadataString(h.publication, ADDITIONAL_VOLUME_TITLE);
        assertThat(pubVolume, hasSize(1));
        assertThat(pubVolume.get(0).getValue(), equalTo("Second Volume"));
        assertThat(pubVolume.get(0).getAuthority(), equalTo(secondVolume.getID().toString()));

        MetadataValue pubJournal = single(h.publication, ADDITIONAL_JOURNAL_TITLE);
        assertThat(pubJournal.getValue(), equalTo("Second Journal"));
        assertThat(pubJournal.getAuthority(), equalTo(secondJournal.getID().toString()));
    }

    /**
     * The cascade must not depend on the WRITE permission of the current user on the refreshed ancestors and
     * descendants: a non-admin user enhancing the leaf (incremental) and the root (deep) still refreshes them.
     */
    @Test
    public void testCascadeWorksForNonAdminUserWithoutWriteOnCascadedItems() throws Exception {
        configureAuthorityControl(true);

        Hierarchy h = buildHierarchy();
        enhanceDownTheChain(h);

        context.turnOffAuthorisationSystem();
        MetadataValue volumeJournal = single(h.volume, PRIMARY_JOURNAL);
        volumeJournal.setValue("Renamed Journal");
        metadataValueService.update(context, volumeJournal);
        itemService.update(context, h.volume);
        context.restoreAuthSystemState();
        context.commit();

        // The user may write only the item being enhanced, never the cascaded ones.
        context.turnOffAuthorisationSystem();
        grantWrite(h.publication);
        grantWrite(h.journal);
        context.restoreAuthSystemState();
        context.commit();

        try {
            // Ancestor cascade: the non-admin user enhances the Publication, the Issue is refreshed on the way.
            context.setCurrentUser(eperson);
            itemEnhancerService.enhance(context, context.reloadEntity(h.publication), false);
            context.commit();

            h.issue = context.reloadEntity(h.issue);
            h.publication = context.reloadEntity(h.publication);
            assertThat(single(h.issue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo("Renamed Journal"));
            assertThat(single(h.publication, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo("Renamed Journal"));

            // Descendant cascade: the non-admin user deep-enhances the Journal.
            context.turnOffAuthorisationSystem();
            volumeJournal = single(context.reloadEntity(h.volume), PRIMARY_JOURNAL);
            volumeJournal.setValue("Renamed Again");
            metadataValueService.update(context, volumeJournal);
            context.restoreAuthSystemState();
            context.commit();

            itemEnhancerService.enhance(context, context.reloadEntity(h.journal), true);
            context.commit();

            h.issue = context.reloadEntity(h.issue);
            h.publication = context.reloadEntity(h.publication);
            assertThat(single(h.issue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo("Renamed Again"));
            assertThat(single(h.publication, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo("Renamed Again"));
        } finally {
            context.setCurrentUser(admin);
        }
    }

    /**
     * Deep-enhancing the root Journal must cascade through every intermediate level (including the
     * Volume, which declares no additions of its own) so that the rename reaches the Issue and
     * Publication descendants.
     */
    @Test
    public void testDeepEnhanceOfJournalCascadesThroughVolumesToIssueAndPublication() throws Exception {
        configureAuthorityControl(true);

        Hierarchy h = buildHierarchy();
        enhanceDownTheChain(h);

        context.turnOffAuthorisationSystem();
        // Update the existing primary value in place so its relationship link to the Journal is kept.
        MetadataValue volumeJournal = single(h.volume, PRIMARY_JOURNAL);
        volumeJournal.setValue("Renamed Journal");
        volumeJournal.setAuthority(h.journal.getID().toString());
        metadataValueService.update(context, volumeJournal);
        itemService.update(context, h.volume);
        context.restoreAuthSystemState();
        context.commit();

        // Only the root Journal is deep-enhanced.
        h.journal = context.reloadEntity(h.journal);
        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, h.journal, true);
        context.restoreAuthSystemState();
        context.commit();

        h.issue = context.reloadEntity(h.issue);
        h.publication = context.reloadEntity(h.publication);

        MetadataValue issueJournal = single(h.issue, ADDITIONAL_JOURNAL_TITLE);
        assertThat(issueJournal.getValue(), equalTo("Renamed Journal"));
        assertThat(issueJournal.getAuthority(), equalTo(h.journal.getID().toString()));

        MetadataValue pubJournal = single(h.publication, ADDITIONAL_JOURNAL_TITLE);
        assertThat(pubJournal.getValue(), equalTo("Renamed Journal"));
        assertThat(pubJournal.getAuthority(), equalTo(h.journal.getID().toString()));
    }

    /**
     * Deep-enhancing a Volume must only cascade down to its own descendants: it must not climb to the parent
     * Journal and from there descend on the sibling Volumes. The sibling Volume primary is changed without
     * re-enhancing; if the cascade reached the sibling's Issue, the Issue would pick up the new value.
     */
    @Test
    public void testDeepEnhanceOfVolumeDoesNotTouchSiblingVolumes() throws Exception {
        configureAuthorityControl(true);

        Hierarchy h = buildHierarchy();
        enhanceDownTheChain(h);

        context.turnOffAuthorisationSystem();
        Item siblingVolume = createChild("JournalVolume", "Volume 2", "ispartof", "journal",
            h.journal, JOURNAL_TITLE);
        Item siblingIssue = createChild("JournalIssue", "Sibling Issue", "ispartof", "volume",
            siblingVolume, "Volume 2");
        promote(siblingVolume, PRIMARY_JOURNAL, h.journal);
        promote(siblingIssue, PRIMARY_VOLUME, siblingVolume);
        context.restoreAuthSystemState();
        context.commit();

        for (Item item : new Item[] {siblingVolume, siblingIssue}) {
            context.turnOffAuthorisationSystem();
            itemEnhancerService.enhance(context, context.reloadEntity(item), false);
            context.restoreAuthSystemState();
            context.commit();
        }
        siblingIssue = context.reloadEntity(siblingIssue);
        assertThat(single(siblingIssue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));

        // Make the sibling Issue stale without enhancing anything.
        context.turnOffAuthorisationSystem();
        siblingVolume = context.reloadEntity(siblingVolume);
        MetadataValue siblingPrimary = single(siblingVolume, PRIMARY_JOURNAL);
        siblingPrimary.setValue("Sibling Renamed Journal");
        metadataValueService.update(context, siblingPrimary);
        itemService.update(context, siblingVolume);
        context.restoreAuthSystemState();
        context.commit();

        // Deep-enhance only the first Volume.
        context.turnOffAuthorisationSystem();
        itemEnhancerService.enhance(context, context.reloadEntity(h.volume), true);
        context.restoreAuthSystemState();
        context.commit();

        // The own descendants are correct...
        h.issue = context.reloadEntity(h.issue);
        h.publication = context.reloadEntity(h.publication);
        assertThat(single(h.issue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));
        assertThat(single(h.publication, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));

        // ...while the sibling branch has not been re-enhanced.
        siblingIssue = context.reloadEntity(siblingIssue);
        assertThat(single(siblingIssue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));
    }

    /**
     * Deep-enhancing an already consistent hierarchy must not rewrite the derived values: the persisted
     * metadata keep the same ids.
     */
    @Test
    public void testDeepReEnhancementOfUnchangedHierarchyKeepsMetadataValueIds() throws Exception {
        configureAuthorityControl(true);

        Hierarchy h = buildHierarchy();
        enhanceDownTheChain(h);

        h.issue = context.reloadEntity(h.issue);
        h.publication = context.reloadEntity(h.publication);
        Integer issueJournalId = single(h.issue, ADDITIONAL_JOURNAL_TITLE).getID();
        Integer pubJournalId = single(h.publication, ADDITIONAL_JOURNAL_TITLE).getID();
        Integer pubVolumeId = single(h.publication, ADDITIONAL_VOLUME_TITLE).getID();

        context.turnOffAuthorisationSystem();
        h.journal = context.reloadEntity(h.journal);
        itemEnhancerService.enhance(context, h.journal, true);
        context.restoreAuthSystemState();
        context.commit();

        h.issue = context.reloadEntity(h.issue);
        h.publication = context.reloadEntity(h.publication);
        assertThat(single(h.issue, ADDITIONAL_JOURNAL_TITLE).getID(), equalTo(issueJournalId));
        assertThat(single(h.publication, ADDITIONAL_JOURNAL_TITLE).getID(), equalTo(pubJournalId));
        assertThat(single(h.publication, ADDITIONAL_VOLUME_TITLE).getID(), equalTo(pubVolumeId));
    }

    /**
     * Multilingual values placed on the primary fields are copied per language and authority, and survive
     * re-enhancement without duplicating or losing the pairing with the real ancestor authority.
     */
    @Test
    public void testMultilingualValuesSurviveEnhancementAndReEnhancement() throws Exception {
        configureAuthorityControl(true);

        Hierarchy h = buildHierarchy();

        context.turnOffAuthorisationSystem();
        h.volume = context.reloadEntity(h.volume);
        itemService.addMetadata(context, h.volume, "ds-rel-test", "ispartof", "journal", "it",
            "Journal of Tests IT", h.journal.getID().toString(), Choices.CF_ACCEPTED);
        itemService.update(context, h.volume);

        h.issue = context.reloadEntity(h.issue);
        itemService.addMetadata(context, h.issue, "ds-rel-test", "ispartof", "volume", "it",
            "Volume 1 IT", h.volume.getID().toString(), Choices.CF_ACCEPTED);
        itemService.update(context, h.issue);
        context.restoreAuthSystemState();
        context.commit();

        enhanceDownTheChain(h);

        assertMultilingualAdditionals(h);

        // Re-enhance the leaf incrementally: no duplicates, no lost languages and authorities stay paired.
        context.turnOffAuthorisationSystem();
        h.publication = context.reloadEntity(h.publication);
        itemEnhancerService.enhance(context, h.publication, false);
        context.restoreAuthSystemState();
        context.commit();

        h.issue = context.reloadEntity(h.issue);
        h.publication = context.reloadEntity(h.publication);
        assertMultilingualAdditionals(h);
    }

    private void grantWrite(Item item) throws Exception {
        AuthorizeServiceFactory.getInstance().getAuthorizeService()
            .addPolicy(context, context.reloadEntity(item), Constants.WRITE, eperson);
    }

    private void assertMultilingualAdditionals(Hierarchy h) {
        List<MetadataValue> issueJournal =
            itemService.getMetadataByMetadataString(h.issue, ADDITIONAL_JOURNAL_TITLE);
        assertThat(issueJournal, hasSize(2));
        assertValueWithLanguageAndAuthority(issueJournal, "Journal of Tests", null,
            h.journal.getID().toString());
        assertValueWithLanguageAndAuthority(issueJournal, "Journal of Tests IT", "it",
            h.journal.getID().toString());

        List<MetadataValue> publicationVolume =
            itemService.getMetadataByMetadataString(h.publication, ADDITIONAL_VOLUME_TITLE);
        assertThat(publicationVolume, hasSize(2));
        assertValueWithLanguageAndAuthority(publicationVolume, "Volume 1", null,
            h.volume.getID().toString());
        assertValueWithLanguageAndAuthority(publicationVolume, "Volume 1 IT", "it",
            h.volume.getID().toString());

        List<MetadataValue> publicationJournal =
            itemService.getMetadataByMetadataString(h.publication, ADDITIONAL_JOURNAL_TITLE);
        assertThat(publicationJournal, hasSize(2));
        assertValueWithLanguageAndAuthority(publicationJournal, "Journal of Tests", null,
            h.journal.getID().toString());
        assertValueWithLanguageAndAuthority(publicationJournal, "Journal of Tests IT", "it",
            h.journal.getID().toString());
    }

    private void assertValueWithLanguageAndAuthority(List<MetadataValue> values, String value,
                                                     String language, String authority) {
        long matches = values.stream()
            .filter(v -> Objects.equals(value, v.getValue())
                && Objects.equals(language, v.getLanguage())
                && Objects.equals(authority, v.getAuthority()))
            .count();
        assertThat(String.format("Expected exactly one value %s (%s) with authority %s",
                value, language, authority),
            matches, equalTo(1L));
    }

    /** A non-discoverable ancestor (the Volume feeds the Issue's journal title) must not be used as a source of derived values. */
    @Test
    public void testNonDiscoverableAncestorIsNotACopySource() throws Exception {
        configureAuthorityControl(true);
        Hierarchy h = buildHierarchy();
        setState(h.volume, false, true, false);

        enhanceDownTheChain(h);

        assertThat(itemService.getMetadataByMetadataString(h.issue, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
        assertThat(itemService.getMetadataByMetadataString(h.publication, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
        // the Volume title comes from the Issue primary, and the Issue is still public
        assertThat(single(h.publication, ADDITIONAL_VOLUME_TITLE).getValue(), equalTo(VOLUME_TITLE));
    }

    /** A withdrawn ancestor must not be used as a source of derived values. */
    @Test
    public void testWithdrawnAncestorIsNotACopySource() throws Exception {
        configureAuthorityControl(true);
        Hierarchy h = buildHierarchy();
        setState(h.volume, true, false, true);

        enhanceDownTheChain(h);

        assertThat(itemService.getMetadataByMetadataString(h.issue, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
        assertThat(itemService.getMetadataByMetadataString(h.publication, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
    }

    /** A not archived ancestor must not be used as a source of derived values. */
    @Test
    public void testNotArchivedAncestorIsNotACopySource() throws Exception {
        configureAuthorityControl(true);
        Hierarchy h = buildHierarchy();
        setState(h.volume, true, false, false);

        enhanceDownTheChain(h);

        assertThat(itemService.getMetadataByMetadataString(h.issue, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
        assertThat(itemService.getMetadataByMetadataString(h.publication, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
    }

    /** A hidden intermediate item must not leak its metadata (or what it copied) to its descendants. */
    @Test
    public void testNonDiscoverableIntermediateItemDoesNotFeedDescendants() throws Exception {
        configureAuthorityControl(true);
        Hierarchy h = buildHierarchy();
        setState(h.issue, false, true, false);

        enhanceDownTheChain(h);

        // the hidden item still derives from its own public ancestors
        assertThat(single(h.issue, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));
        // its descendant gets nothing through it
        assertThat(itemService.getMetadataByMetadataString(h.publication, ADDITIONAL_JOURNAL_TITLE), hasSize(0));
        assertThat(itemService.getMetadataByMetadataString(h.publication, ADDITIONAL_VOLUME_TITLE), hasSize(0));
    }

    /** Hiding a descendant does not stop it from receiving values from its public ancestors. */
    @Test
    public void testNonDiscoverableDescendantStillReceivesPublicAncestorValues() throws Exception {
        configureAuthorityControl(true);
        Hierarchy h = buildHierarchy();
        setState(h.publication, false, true, false);

        enhanceDownTheChain(h);

        assertThat(single(h.publication, ADDITIONAL_VOLUME_TITLE).getValue(), equalTo(VOLUME_TITLE));
        assertThat(single(h.publication, ADDITIONAL_JOURNAL_TITLE).getValue(), equalTo(JOURNAL_TITLE));
    }

    private void setState(Item item, boolean discoverable, boolean archived, boolean withdrawn)
        throws Exception {
        context.turnOffAuthorisationSystem();
        Item reloaded = context.reloadEntity(item);
        reloaded.setDiscoverable(discoverable);
        reloaded.setArchived(archived);
        if (withdrawn) {
            context.setCurrentUser(admin);
            itemService.withdraw(context, reloaded);
        }
        itemService.update(context, reloaded);
        context.restoreAuthSystemState();
        context.commit();
    }

    private Hierarchy buildHierarchy() throws Exception {
        context.turnOffAuthorisationSystem();
        Hierarchy h = new Hierarchy();
        h.journal = ItemBuilder.createItem(context, collection)
            .withTitle(JOURNAL_TITLE).withEntityType("Journal").inArchive().build();
        h.volume = createChild("JournalVolume", VOLUME_TITLE, "ispartof", "journal", h.journal, JOURNAL_TITLE);
        h.issue = createChild("JournalIssue", ISSUE_TITLE, "ispartof", "volume", h.volume, VOLUME_TITLE);
        h.publication = createChild("Publication", "publication", "ispartof", "issue", h.issue, ISSUE_TITLE);

        promote(h.volume, PRIMARY_JOURNAL, h.journal);
        promote(h.issue, PRIMARY_VOLUME, h.volume);
        promote(h.publication, PRIMARY_ISSUE, h.issue);
        context.restoreAuthSystemState();
        context.commit();
        return h;
    }

    private Item createChild(String entityType, String title, String element, String qualifier, Item parent,
                             String parentTitle) {
        return ItemBuilder.createItem(context, collection)
            .withTitle(title)
            .withEntityType(entityType)
            .withMetadata("ds-rel-test", element, qualifier, null, parentTitle,
                parent.getID().toString(), Choices.CF_ACCEPTED)
            .inArchive()
            .build();
    }

    private void promote(Item child, String field, Item parent) throws Exception {
        String[] f = field.split("\\.");
        MetadataValue primary = itemService.getMetadata(child, f[0], f[1], f[2], Item.ANY).get(0);
        authorityBackedRelationshipService.promoteResolvedAuthority(context, child, primary, parent);
    }

    /** Cascade performed by hand, top-down, the way the hop-by-hop refresh is meant to work. */
    private void enhanceDownTheChain(Hierarchy h) throws Exception {
        for (Item item : new Item[] {h.volume, h.issue, h.publication}) {
            context.turnOffAuthorisationSystem();
            itemEnhancerService.enhance(context, context.reloadEntity(item), false);
            context.restoreAuthSystemState();
            context.commit();
        }
        h.volume = context.reloadEntity(h.volume);
        h.issue = context.reloadEntity(h.issue);
        h.publication = context.reloadEntity(h.publication);
    }

    /**
     * Restores the authority configuration changed by the tests and drops the authority cache.
     */
    @After
    public void restoreAuthorityControl() {
        originalProperties.forEach((key, value) -> {
            configurationService.setProperty(key, value);
        });
        originalProperties.clear();
        ContentAuthorityServiceFactory.getInstance().getMetadataAuthorityService().clearCache();
    }

    private void setTestProperty(String key, String value) {
        originalProperties.putIfAbsent(key, configurationService.getPropertyValue(key));
        configurationService.setProperty(key, value);
    }

    private void configureAuthorityControl(boolean additionalsControlled) {
        String controlled = Boolean.toString(additionalsControlled);
        // primaries must always be authority controlled to be promoted to a relationship
        setTestProperty("authority.controlled." + PRIMARY_JOURNAL, "true");
        setTestProperty("authority.controlled." + PRIMARY_VOLUME, "true");
        setTestProperty("authority.controlled." + PRIMARY_ISSUE, "true");
        setTestProperty("authority.controlled." + ADDITIONAL_JOURNAL_TITLE, controlled);
        setTestProperty("authority.controlled." + ADDITIONAL_VOLUME_TITLE, controlled);
        ContentAuthorityServiceFactory.getInstance().getMetadataAuthorityService().clearCache();
    }

    private MetadataValue single(Item item, String field) {
        List<MetadataValue> values = itemService.getMetadataByMetadataString(item, field);
        assertThat(values, hasSize(1));
        return values.get(0);
    }

    private static final class Hierarchy {
        private Item journal;
        private Item volume;
        private Item issue;
        private Item publication;
    }
}
