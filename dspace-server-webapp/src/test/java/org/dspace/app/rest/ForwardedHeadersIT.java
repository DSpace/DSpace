/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;

import java.net.URI;

import com.jayway.jsonpath.JsonPath;
import org.dspace.app.rest.test.AbstractWebClientIntegrationTest;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.GroupBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.Item;
import org.dspace.eperson.Group;
import org.dspace.services.ConfigurationService;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;

/**
 * Integration test (against a running web server, so the full servlet filter chain applies) of how the
 * X-Forwarded-* headers sent by a reverse proxy are resolved. The test client connects from loopback, which is
 * a trusted proxy address by default.
 */
public class ForwardedHeadersIT extends AbstractWebClientIntegrationTest {

    @Autowired
    private ConfigurationService configurationService;

    private Item staffItem;

    @Before
    public void setup() throws Exception {
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("Community").build();
        Collection collection = CollectionBuilder.createCollection(context, community).withName("Collection").build();
        // The test local.cfg maps IP 5.5.5.5 to the "Staff" group (authentication-ip.Staff)
        Group staff = GroupBuilder.createGroup(context).withName("Staff").build();
        staffItem = ItemBuilder.createItem(context, collection).withTitle("Staff item").withReaderGroup(staff)
                               .build();
        context.restoreAuthSystemState();
        // Make the test data visible to the web server
        context.commit();

        configurationService.setProperty("plugin.sequence.org.dspace.authenticate.AuthenticationMethod",
                                         new String[] {"org.dspace.authenticate.IPAuthentication"});
    }

    @Test
    public void clientAddressFromTrustedProxy() throws Exception {
        // Proxies on the same host may connect from any loopback address: their entries are skipped
        ResponseEntity<String> response = getItem("5.5.5.5, 127.0.0.2");
        assertThat(response.getStatusCode(), is(HttpStatus.OK));
    }

    @Test
    public void clientAddressIsTheEntryAddedByTheTrustedProxy() throws Exception {
        // A proxy that appends to an incoming X-Forwarded-For header: the right-most entry, added by the proxy,
        // is the client address. The entries before it were sent by the client and are not used.
        ResponseEntity<String> response = getItem("5.5.5.5, 198.51.100.7");
        assertThat(response.getStatusCode(), is(HttpStatus.UNAUTHORIZED));
    }

    @Test
    public void schemeAndHostFromTrustedProxy() throws Exception {
        RequestEntity<Void> request = RequestEntity.get(URI.create(getURL("/api/core/communities")))
                                                   .header("X-Forwarded-Proto", "https")
                                                   .header("X-Forwarded-Host", "repository.example.org")
                                                   .build();
        ResponseEntity<String> response = responseAsString(request);

        assertThat(response.getStatusCode(), is(HttpStatus.OK));
        // Links are built for the public URL of the proxy
        String selfLink = JsonPath.read(response.getBody(), "$._links.self.href");
        assertThat(selfLink, startsWith("https://repository.example.org/"));
        // The request is seen as secure by every filter, including Spring Security which sets the CSRF cookie
        assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE),
                   hasItem(allOf(startsWith("DSPACE-XSRF-COOKIE="), containsString("Secure"),
                                 containsString("SameSite=None"))));
    }

    private ResponseEntity<String> getItem(String xForwardedFor) {
        RequestEntity<Void> request = RequestEntity.get(URI.create(getURL("/api/core/items/" + staffItem.getID())))
                                                   .header("X-Forwarded-For", xForwardedFor)
                                                   .build();
        return responseAsString(request);
    }
}
