/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.enhancer;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import java.time.LocalDate;

import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.authorize.factory.AuthorizeServiceFactory;
import org.dspace.authorize.service.ResourcePolicyService;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.EPersonBuilder;
import org.dspace.builder.GroupBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.builder.ResourcePolicyBuilder;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.Item;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.core.Constants;
import org.dspace.eperson.EPerson;
import org.dspace.eperson.Group;
import org.dspace.eperson.factory.EPersonServiceFactory;
import org.dspace.eperson.service.GroupService;
import org.junit.Before;
import org.junit.Test;

/**
 * Integration tests for the effective Anonymous READ predicate.
 */
public class PublicReadAccessIT extends AbstractIntegrationTestWithDatabase {

    private ResourcePolicyService resourcePolicyService;
    private GroupService groupService;
    private Collection collection;
    private Group anonymous;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
        resourcePolicyService = AuthorizeServiceFactory.getInstance().getResourcePolicyService();
        groupService = EPersonServiceFactory.getInstance().getGroupService();

        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("community").build();
        collection = CollectionBuilder.createCollection(context, community).withName("collection").build();
        anonymous = groupService.findByName(context, Group.ANONYMOUS);
        context.restoreAuthSystemState();
    }

    @Test
    public void testActiveAnonymousReadPolicyIsPublic() throws Exception {
        Item item = createItem();
        addPolicy(item, anonymous, Constants.READ, null, null);

        assertThat(PublicReadAccess.isPubliclyReadable(context, item), is(true));
    }

    @Test
    public void testNoReadPolicyIsNotPublic() throws Exception {
        Item item = createItem();
        removeReadPolicies(item);

        assertThat(PublicReadAccess.isPubliclyReadable(context, item), is(false));
    }

    @Test
    public void testGroupOnlyReadPolicyIsNotPublic() throws Exception {
        Item item = createItem();
        removeReadPolicies(item);
        Group readers = createGroup("readers");
        addPolicy(item, readers, Constants.READ, null, null);

        assertThat(PublicReadAccess.isPubliclyReadable(context, item), is(false));
    }

    @Test
    public void testEPersonOnlyReadPolicyIsNotPublic() throws Exception {
        Item item = createItem();
        removeReadPolicies(item);
        EPerson reader = createEPerson("reader@example.com");
        ResourcePolicyBuilder.createResourcePolicy(context, reader, null)
            .withAction(Constants.READ)
            .withDspaceObject(item)
            .build();

        assertThat(PublicReadAccess.isPubliclyReadable(context, item), is(false));
    }

    @Test
    public void testFutureAnonymousReadPolicyIsNotPublic() throws Exception {
        Item item = createItem();
        removeReadPolicies(item);
        addPolicy(item, anonymous, Constants.READ, LocalDate.now().plusDays(1), null);

        assertThat(PublicReadAccess.isPubliclyReadable(context, item), is(false));
    }

    @Test
    public void testExpiredAnonymousReadPolicyIsNotPublic() throws Exception {
        Item item = createItem();
        removeReadPolicies(item);
        addPolicy(item, anonymous, Constants.READ, null, LocalDate.now().minusDays(1));

        assertThat(PublicReadAccess.isPubliclyReadable(context, item), is(false));
    }

    @Test
    public void testAnonymousReadPolicyWithInclusiveBoundariesIsPublic() throws Exception {
        Item item = createItem();
        removeReadPolicies(item);
        addPolicy(item, anonymous, Constants.READ, LocalDate.now(), LocalDate.now());

        assertThat(PublicReadAccess.isPubliclyReadable(context, item), is(true));
    }

    @Test
    public void testOneActiveAnonymousReadPolicyAmongOthersIsPublic() throws Exception {
        Item item = createItem();
        removeReadPolicies(item);
        Group readers = createGroup("readers");
        addPolicy(item, readers, Constants.READ, null, null);
        addPolicy(item, readers, Constants.READ, null, null);
        addPolicy(item, anonymous, Constants.READ, LocalDate.now().plusDays(1), null);
        addPolicy(item, anonymous, Constants.READ, null, LocalDate.now().minusDays(1));
        addPolicy(item, anonymous, Constants.READ, null, null);

        assertThat(PublicReadAccess.isPubliclyReadable(context, item), is(true));
    }

    @Test
    public void testNonDiscoverableItemIsNotPublic() throws Exception {
        Item item = createItem();
        addPolicy(item, anonymous, Constants.READ, null, null);
        context.turnOffAuthorisationSystem();
        item.setDiscoverable(false);
        ContentServiceFactory.getInstance().getItemService().update(context, item);
        context.restoreAuthSystemState();

        assertThat(PublicReadAccess.isPubliclyReadable(context, item), is(false));
    }

    @Test
    public void testWithdrawnItemIsNotPublic() throws Exception {
        Item item = createItem();
        addPolicy(item, anonymous, Constants.READ, null, null);
        updateState(item, false, true);

        assertThat(PublicReadAccess.isPubliclyReadable(context, item), is(false));
    }

    @Test
    public void testNotArchivedItemIsNotPublic() throws Exception {
        Item item = createItem();
        addPolicy(item, anonymous, Constants.READ, null, null);
        updateState(item, false, false);

        assertThat(PublicReadAccess.isPubliclyReadable(context, item), is(false));
    }

    private void updateState(Item item, boolean archived, boolean withdrawn) throws Exception {
        context.turnOffAuthorisationSystem();
        try {
            item.setArchived(archived);
            if (withdrawn) {
                context.setCurrentUser(admin);
                ContentServiceFactory.getInstance().getItemService().withdraw(context, item);
            }
            ContentServiceFactory.getInstance().getItemService().update(context, item);
        } finally {
            context.restoreAuthSystemState();
        }
    }

    private Item createItem() throws Exception {
        context.turnOffAuthorisationSystem();
        try {
            return ItemBuilder.createItem(context, collection).withTitle("item").inArchive().build();
        } finally {
            context.restoreAuthSystemState();
        }
    }

    private Group createGroup(String name) throws Exception {
        context.turnOffAuthorisationSystem();
        try {
            return GroupBuilder.createGroup(context).withName(name).build();
        } finally {
            context.restoreAuthSystemState();
        }
    }

    private EPerson createEPerson(String email) throws Exception {
        context.turnOffAuthorisationSystem();
        try {
            return EPersonBuilder.createEPerson(context).withEmail(email).build();
        } finally {
            context.restoreAuthSystemState();
        }
    }

    private void removeReadPolicies(Item item) throws Exception {
        context.turnOffAuthorisationSystem();
        try {
            resourcePolicyService.removePolicies(context, item, Constants.READ);
        } finally {
            context.restoreAuthSystemState();
        }
    }

    private void addPolicy(Item item, Group group, int action, LocalDate start, LocalDate end) throws Exception {
        context.turnOffAuthorisationSystem();
        try {
            ResourcePolicyBuilder builder = ResourcePolicyBuilder
                .createResourcePolicy(context, null, group)
                .withAction(action)
                .withDspaceObject(item);
            if (start != null) {
                builder.withStartDate(start);
            }
            if (end != null) {
                builder.withEndDate(end);
            }
            builder.build();
        } finally {
            context.restoreAuthSystemState();
        }
    }
}
