/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.core;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.app.ldn.LDNMessageEntity;
import org.dspace.app.ldn.NotifyPatternToTrigger;
import org.dspace.app.ldn.NotifyServiceEntity;
import org.dspace.app.ldn.factory.LDNMessageServiceFactory;
import org.dspace.app.ldn.factory.NotifyServiceFactory;
import org.dspace.app.ldn.service.LDNMessageService;
import org.dspace.app.ldn.service.NotifyPatternToTriggerService;
import org.dspace.app.ldn.service.NotifyService;
import org.dspace.app.ldn.service.NotifyServiceInboundPatternService;
import org.dspace.authorize.ResourcePolicy;
import org.dspace.authorize.factory.AuthorizeServiceFactory;
import org.dspace.authorize.service.AuthorizeService;
import org.dspace.builder.BitstreamBuilder;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.EPersonBuilder;
import org.dspace.builder.GroupBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.builder.NotifyServiceBuilder;
import org.dspace.builder.NotifyServiceInboundPatternBuilder;
import org.dspace.checker.MostRecentChecksum;
import org.dspace.checker.factory.CheckerServiceFactory;
import org.dspace.checker.service.ChecksumHistoryService;
import org.dspace.checker.service.MostRecentChecksumService;
import org.dspace.content.Bitstream;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.Item;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.BitstreamService;
import org.dspace.content.service.CollectionService;
import org.dspace.content.service.CommunityService;
import org.dspace.content.service.ItemService;
import org.dspace.eperson.EPerson;
import org.dspace.eperson.Group;
import org.dspace.eperson.Subscription;
import org.dspace.eperson.factory.EPersonServiceFactory;
import org.dspace.eperson.service.EPersonService;
import org.dspace.eperson.service.GroupService;
import org.dspace.eperson.service.SubscribeService;
import org.dspace.supervision.factory.SupervisionOrderServiceFactory;
import org.dspace.supervision.service.SupervisionOrderService;
import org.dspace.xmlworkflow.factory.XmlWorkflowServiceFactory;
import org.dspace.xmlworkflow.storedcomponents.CollectionRole;
import org.dspace.xmlworkflow.storedcomponents.service.CollectionRoleService;
import org.junit.Before;
import org.junit.Test;

/**
 * Verifies that objects can be deleted while other objects which reference them are loaded in the same
 * {@link Context}. The referencing objects are removed or updated by the database or by bulk deletes, so the
 * session must not flush them afterwards with a reference to the deleted object.
 */
public class DeleteWithLoadedReferencesIT extends AbstractIntegrationTestWithDatabase {

    private final ItemService itemService = ContentServiceFactory.getInstance().getItemService();
    private final CollectionService collectionService = ContentServiceFactory.getInstance().getCollectionService();
    private final CommunityService communityService = ContentServiceFactory.getInstance().getCommunityService();
    private final EPersonService ePersonService = EPersonServiceFactory.getInstance().getEPersonService();
    private final SubscribeService subscribeService = ContentServiceFactory.getInstance().getSubscribeService();
    private final AuthorizeService authorizeService = AuthorizeServiceFactory.getInstance().getAuthorizeService();
    private final CollectionRoleService collectionRoleService =
        XmlWorkflowServiceFactory.getInstance().getCollectionRoleService();
    private final LDNMessageService ldnMessageService =
        LDNMessageServiceFactory.getInstance().getLDNMessageService();

    private final BitstreamService bitstreamService = ContentServiceFactory.getInstance().getBitstreamService();
    private final MostRecentChecksumService checksumService =
        CheckerServiceFactory.getInstance().getMostRecentChecksumService();
    private final ChecksumHistoryService checksumHistoryService =
        CheckerServiceFactory.getInstance().getChecksumHistoryService();

    private final GroupService groupService = EPersonServiceFactory.getInstance().getGroupService();
    private final SupervisionOrderService supervisionOrderService =
        SupervisionOrderServiceFactory.getInstance().getSupervisionOrderService();
    private final NotifyService notifyService = NotifyServiceFactory.getInstance().getNotifyService();
    private final NotifyPatternToTriggerService notifyPatternToTriggerService =
        NotifyServiceFactory.getInstance().getNotifyPatternToTriggerService();
    private final NotifyServiceInboundPatternService inboundPatternService =
        NotifyServiceFactory.getInstance().getNotifyServiceInboundPatternService();

    private Community community;
    private Collection collection;

    @Before
    public void init() throws Exception {
        context.turnOffAuthorisationSystem();
        community = CommunityBuilder.createCommunity(context).build();
        collection = CollectionBuilder.createCollection(context, community).build();
        context.restoreAuthSystemState();
    }

    @Test
    public void deleteEPersonWithLoadedSubscription() throws Exception {
        context.turnOffAuthorisationSystem();
        EPerson subscriber = EPersonBuilder.createEPerson(context).withEmail("subscriber@example.com").build();
        subscribeService.subscribe(context, subscriber, collection, List.of(), "content");
        context.commit();

        subscriber = context.reloadEntity(subscriber);
        List<Subscription> loaded = subscribeService.findSubscriptionsByEPerson(context, subscriber, -1, -1);
        assertThat(loaded.size(), is(1));

        ePersonService.delete(context, subscriber);
        context.commit();
        context.restoreAuthSystemState();

        assertThat(subscribeService.findAll(context, null, -1, -1), empty());
    }

    @Test
    public void unsubscribeWithLoadedSubscriptionThenDeleteEPerson() throws Exception {
        context.turnOffAuthorisationSystem();
        EPerson subscriber = EPersonBuilder.createEPerson(context).withEmail("subscriber@example.com").build();
        subscribeService.subscribe(context, subscriber, collection, List.of(), "content");
        context.commit();

        subscriber = context.reloadEntity(subscriber);
        collection = context.reloadEntity(collection);
        context.setCurrentUser(subscriber);
        assertThat(subscribeService.findSubscriptionsByEPerson(context, subscriber, -1, -1).size(),
            is(1));

        subscribeService.unsubscribe(context, subscriber, collection);
        context.setCurrentUser(null);
        ePersonService.delete(context, subscriber);
        context.commit();
        context.restoreAuthSystemState();

        assertThat(subscribeService.findAll(context, null, -1, -1), empty());
    }

    @Test
    public void deleteCollectionWithLoadedCollectionRole() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection withWorkflow = CollectionBuilder.createCollection(context, community)
            .withWorkflowGroup("reviewer", eperson).build();
        context.commit();

        withWorkflow = context.reloadEntity(withWorkflow);
        List<CollectionRole> roles = collectionRoleService.findByCollection(context, withWorkflow);
        assertThat(roles.size(), is(1));
        UUID id = withWorkflow.getID();

        collectionService.delete(context, withWorkflow);
        context.commit();
        context.restoreAuthSystemState();

        assertThat(collectionService.find(context, id), nullValue());
    }

    @Test
    public void deleteItemAfterRemovingLoadedGroupPolicies() throws Exception {
        context.turnOffAuthorisationSystem();
        Group group = GroupBuilder.createGroup(context).withName("Policy group").build();
        Item item = ItemBuilder.createItem(context, collection).build();
        authorizeService.addPolicy(context, item, Constants.WRITE, group);
        context.commit();

        item = context.reloadEntity(item);
        group = context.reloadEntity(group);
        // initialise the item's policies, so they are loaded when the bulk delete removes some of them
        assertThat(item.getResourcePolicies().stream().map(ResourcePolicy::getGroup).toList()
            .contains(group), is(true));
        UUID id = item.getID();

        authorizeService.removeGroupPolicies(context, item, group);
        itemService.delete(context, item);
        context.commit();
        context.restoreAuthSystemState();

        assertThat(itemService.find(context, id), nullValue());
    }

    @Test
    public void deleteItemAfterRemovingLoadedPoliciesByAction() throws Exception {
        context.turnOffAuthorisationSystem();
        Item item = ItemBuilder.createItem(context, collection).build();
        context.commit();

        item = context.reloadEntity(item);
        assertThat(item.getResourcePolicies().isEmpty(), is(false));
        UUID id = item.getID();

        authorizeService.removePoliciesActionFilter(context, item, Constants.READ);
        itemService.delete(context, item);
        context.commit();
        context.restoreAuthSystemState();

        assertThat(itemService.find(context, id), nullValue());
    }

    @Test
    public void expungeBitstreamWithLoadedChecksumResults() throws Exception {
        context.turnOffAuthorisationSystem();
        Item item = ItemBuilder.createItem(context, collection).build();
        Bitstream bitstream = BitstreamBuilder
            .createBitstream(context, item, new ByteArrayInputStream("checked".getBytes(StandardCharsets.UTF_8)))
            .build();
        context.commit();

        bitstream = context.reloadEntity(bitstream);
        MostRecentChecksum checksum = checksumService.findByBitstream(context, bitstream);
        if (checksum == null) {
            checksumService.updateMissingBitstreams(context);
            checksum = checksumService.findByBitstream(context, bitstream);
        }
        checksumHistoryService.addHistory(context, checksum);
        context.commit();

        bitstream = context.reloadEntity(bitstream);
        assertThat(checksumService.findByBitstream(context, bitstream), notNullValue());
        UUID id = bitstream.getID();

        // the same steps as the cleanup of deleted bitstreams
        bitstreamService.delete(context, bitstream);
        checksumHistoryService.deleteByBitstream(context, bitstream);
        bitstreamService.expunge(context, bitstream);
        context.commit();
        context.restoreAuthSystemState();

        assertThat(bitstreamService.find(context, id), nullValue());
    }

    @Test
    public void expungeBitstreamWithChecksumHistoryAddedInSameSession() throws Exception {
        context.turnOffAuthorisationSystem();
        Item item = ItemBuilder.createItem(context, collection).build();
        Bitstream bitstream = BitstreamBuilder
            .createBitstream(context, item, new ByteArrayInputStream("checked".getBytes(StandardCharsets.UTF_8)))
            .build();
        context.commit();

        bitstream = context.reloadEntity(bitstream);
        MostRecentChecksum checksum = checksumService.findByBitstream(context, bitstream);
        if (checksum == null) {
            checksumService.updateMissingBitstreams(context);
            checksum = checksumService.findByBitstream(context, bitstream);
        }
        // no commit: the new history entry stays loaded in this session
        checksumHistoryService.addHistory(context, checksum);
        UUID id = bitstream.getID();

        bitstreamService.delete(context, bitstream);
        checksumHistoryService.deleteByBitstream(context, bitstream);
        bitstreamService.expunge(context, bitstream);
        context.commit();
        context.restoreAuthSystemState();

        assertThat(bitstreamService.find(context, id), nullValue());
    }

    @Test
    public void deleteGroupWithLoadedSupervisionOrder() throws Exception {
        context.turnOffAuthorisationSystem();
        Item item = ItemBuilder.createItem(context, collection).build();
        Group supervisors = GroupBuilder.createGroup(context).withName("Supervisors").build();
        supervisionOrderService.create(context, item, supervisors);
        context.commit();

        item = context.reloadEntity(item);
        supervisors = context.reloadEntity(supervisors);
        assertThat(supervisionOrderService.findByItem(context, item).size(), is(1));
        UUID id = supervisors.getID();

        groupService.delete(context, supervisors);
        context.commit();
        context.restoreAuthSystemState();

        assertThat(groupService.find(context, id), nullValue());
        assertThat(supervisionOrderService.findByItem(context, context.reloadEntity(item)), empty());
    }

    @Test
    public void deleteNotifyServiceWithLoadedPatternToTrigger() throws Exception {
        context.turnOffAuthorisationSystem();
        Item item = ItemBuilder.createItem(context, collection).build();
        NotifyServiceEntity service = NotifyServiceBuilder.createNotifyServiceBuilder(context, "Review service")
            .withLdnUrl("https://review.example.org/inbox").build();
        NotifyPatternToTrigger patternToTrigger = notifyPatternToTriggerService.create(context);
        patternToTrigger.setItem(item);
        patternToTrigger.setNotifyService(service);
        patternToTrigger.setPattern("request-review");
        notifyPatternToTriggerService.update(context, patternToTrigger);
        NotifyServiceInboundPatternBuilder.createNotifyServiceInboundPatternBuilder(context, service)
            .withPattern("request-review").isAutomatic(false).build();
        context.commit();

        item = context.reloadEntity(item);
        service = notifyService.find(context, service.getID());
        assertThat(notifyPatternToTriggerService.findByItem(context, item).size(), is(1));
        assertThat(inboundPatternService.findByServiceAndPattern(context, service, "request-review"),
            notNullValue());
        Integer id = service.getID();

        notifyService.delete(context, service);
        context.commit();
        context.restoreAuthSystemState();

        assertThat(notifyService.find(context, id), nullValue());
        assertThat(notifyPatternToTriggerService.findByItem(context, context.reloadEntity(item)), empty());
    }

    @Test
    public void deleteCollectionReferencedByLoadedLDNMessage() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection referenced = CollectionBuilder.createCollection(context, community).build();
        String messageId = "urn:uuid:" + UUID.randomUUID();
        LDNMessageEntity message = ldnMessageService.create(context, messageId);
        message.setObject(referenced);
        message.setContext(referenced);
        ldnMessageService.update(context, message);
        context.commit();

        try {
            referenced = context.reloadEntity(referenced);
            message = ldnMessageService.find(context, messageId);
            assertThat(message.getObject(), is(referenced));

            collectionService.delete(context, referenced);
            context.commit();

            message = ldnMessageService.find(context, messageId);
            assertThat(message.getObject(), nullValue());
            assertThat(message.getContext(), nullValue());
        } finally {
            ldnMessageService.delete(context, ldnMessageService.find(context, messageId));
            context.commit();
            context.restoreAuthSystemState();
        }
    }

    @Test
    public void deleteCommunityReferencedByLoadedLDNMessage() throws Exception {
        context.turnOffAuthorisationSystem();
        Community referenced = CommunityBuilder.createSubCommunity(context, community).build();
        String messageId = "urn:uuid:" + UUID.randomUUID();
        LDNMessageEntity message = ldnMessageService.create(context, messageId);
        message.setObject(referenced);
        ldnMessageService.update(context, message);
        context.commit();

        try {
            referenced = context.reloadEntity(referenced);
            message = ldnMessageService.find(context, messageId);
            assertThat(message.getObject(), is(referenced));

            communityService.delete(context, referenced);
            context.commit();

            message = ldnMessageService.find(context, messageId);
            assertThat(message.getObject(), nullValue());
        } finally {
            ldnMessageService.delete(context, ldnMessageService.find(context, messageId));
            context.commit();
            context.restoreAuthSystemState();
        }
    }
}
