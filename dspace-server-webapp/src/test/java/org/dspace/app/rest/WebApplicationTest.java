/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.when;

import java.util.regex.Pattern;

import org.dspace.service.ClientInfoService;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

/**
 * Unit test of how {@link WebApplication} configures the RemoteIpFilter.
 */
@RunWith(MockitoJUnitRunner.class)
public class WebApplicationTest {

    @InjectMocks
    private WebApplication webApplication;

    @Mock
    private ClientInfoService clientInfoService;

    @Test
    public void internalProxiesWithoutUseProxies() {
        when(clientInfoService.isUseProxiesEnabled()).thenReturn(false);

        assertNull(WebApplication.internalProxies(clientInfoService));
    }

    @Test
    public void internalProxiesAlwaysIncludeLoopback() {
        when(clientInfoService.isUseProxiesEnabled()).thenReturn(true);
        // e.g. when no trusted proxy could be read from "proxies.trusted.ipranges"
        when(clientInfoService.getTrustedProxiesRegex()).thenReturn(null);

        Pattern internalProxies = Pattern.compile(WebApplication.internalProxies(clientInfoService));
        assertTrue(internalProxies.matcher("127.0.0.1").matches());
        assertTrue(internalProxies.matcher("127.255.255.255").matches());
        assertTrue(internalProxies.matcher("0:0:0:0:0:0:0:1").matches());
        assertFalse(internalProxies.matcher("127.999.0.1").matches());
        assertFalse(internalProxies.matcher("10.0.0.1").matches());
    }

    @Test
    public void internalProxiesIncludeTrustedProxies() {
        when(clientInfoService.isUseProxiesEnabled()).thenReturn(true);
        when(clientInfoService.getTrustedProxiesRegex()).thenReturn("10\\.0\\.0\\.1");

        Pattern internalProxies = Pattern.compile(WebApplication.internalProxies(clientInfoService));
        assertTrue(internalProxies.matcher("10.0.0.1").matches());
        assertTrue(internalProxies.matcher("127.0.0.1").matches());
        assertFalse(internalProxies.matcher("10.0.0.2").matches());
    }

    @Test
    public void remoteIpFilterOnlyWithoutSpringForwardedHeaders() {
        when(clientInfoService.isUseProxiesEnabled()).thenReturn(true);

        assertTrue(webApplication.remoteIpFilterRegistration("NONE").isEnabled());
        assertTrue(webApplication.remoteIpFilterRegistration(" none ").isEnabled());
        // Spring would apply the X-Forwarded-* headers itself, so RemoteIpFilter is not registered as well
        assertFalse(webApplication.remoteIpFilterRegistration("FRAMEWORK").isEnabled());
    }
}
