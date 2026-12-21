/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.oai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Period;

import com.lyncode.xoai.dataprovider.xml.xoai.Element;
import com.lyncode.xoai.dataprovider.xml.xoai.Metadata;
import org.apache.commons.io.IOUtils;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.builder.BitstreamBuilder;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.Bitstream;
import org.dspace.content.Collection;
import org.dspace.content.Item;
import org.dspace.services.ConfigurationService;
import org.dspace.xoai.util.ItemUtils;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Integration tests for the bitstream URLs which ItemUtils puts into the XOAI metadata,
 * depending on the "oai.bitstream.url.type" configuration property.
 */
public class OAIBitstreamUrlIT extends AbstractControllerIntegrationTest {

    private static final String CONTENT = "OAI bitstream URL test";

    @Autowired
    private ConfigurationService configurationService;

    private Item item;
    private Bitstream bitstream;

    @Before
    public void createItemWithBitstream() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity).build();
        item = ItemBuilder.createItem(context, collection).withTitle("Item with a bitstream").build();
        try (InputStream is = IOUtils.toInputStream(CONTENT, StandardCharsets.UTF_8)) {
            bitstream = BitstreamBuilder.createBitstream(context, item, is)
                                        .withName("test.txt")
                                        .withMimeType("text/plain")
                                        .build();
        }
        context.restoreAuthSystemState();
    }

    @Test
    public void bitstreamUrlPointsToUserInterfaceByDefault() {
        String expected = configurationService.getProperty("oai.bitstream.baseUrl")
            + "/bitstreams/" + bitstream.getID() + "/download";

        assertEquals(expected, getBitstreamUrlFromMetadata());
    }

    @Test
    public void bitstreamUrlPointsToUserInterfaceWhenTypeIsUi() {
        configurationService.setProperty("oai.bitstream.url.type", "ui");
        String expected = configurationService.getProperty("oai.bitstream.baseUrl")
            + "/bitstreams/" + bitstream.getID() + "/download";

        assertEquals(expected, getBitstreamUrlFromMetadata());
    }

    @Test
    public void bitstreamUrlPointsToRestContentWhenTypeIsRest() throws Exception {
        configurationService.setProperty("oai.bitstream.url.type", "rest");
        String serverUrl = configurationService.getProperty("dspace.server.url");
        String expected = serverUrl + "/api/core/bitstreams/" + bitstream.getID() + "/content";

        String url = getBitstreamUrlFromMetadata();
        assertEquals(expected, url);

        // The URL must stream the file to an anonymous client (no login, no UI involved)
        getClient().perform(get(url.substring(serverUrl.length())))
                   .andExpect(status().isOk())
                   .andExpect(content().string(CONTENT));
    }

    @Test
    public void restUrlOfEmbargoedBitstreamIsUnauthorizedForAnonymous() throws Exception {
        context.turnOffAuthorisationSystem();
        Bitstream embargoed;
        try (InputStream is = IOUtils.toInputStream(CONTENT, StandardCharsets.UTF_8)) {
            embargoed = BitstreamBuilder.createBitstream(context, item, is)
                                        .withName("embargoed.txt")
                                        .withMimeType("text/plain")
                                        .withEmbargoPeriod(Period.ofMonths(6))
                                        .build();
        }
        context.restoreAuthSystemState();
        configurationService.setProperty("oai.bitstream.url.type", "rest");
        String serverUrl = configurationService.getProperty("dspace.server.url");

        String url = getBitstreamUrlFromMetadata(embargoed);
        assertEquals(serverUrl + "/api/core/bitstreams/" + embargoed.getID() + "/content", url);

        getClient().perform(get(url.substring(serverUrl.length())))
                   .andExpect(status().isUnauthorized());
    }

    @Test
    public void trailingSlashesInBaseUrlAreIgnored() {
        configurationService.setProperty("oai.bitstream.baseUrl", "https://ui.example.org/");
        assertEquals("https://ui.example.org/bitstreams/" + bitstream.getID() + "/download",
                     getBitstreamUrlFromMetadata());

        configurationService.setProperty("oai.bitstream.baseUrl", "https://ui.example.org//");
        assertEquals("https://ui.example.org/bitstreams/" + bitstream.getID() + "/download",
                     getBitstreamUrlFromMetadata());

        configurationService.setProperty("oai.bitstream.url.type", "rest");
        configurationService.setProperty("dspace.server.url", "https://api.example.org/server/");
        assertEquals("https://api.example.org/server/api/core/bitstreams/" + bitstream.getID() + "/content",
                     getBitstreamUrlFromMetadata());

        configurationService.setProperty("dspace.server.url", "https://api.example.org/server//");
        assertEquals("https://api.example.org/server/api/core/bitstreams/" + bitstream.getID() + "/content",
                     getBitstreamUrlFromMetadata());
    }

    @Test
    public void unknownTypeFallsBackToUserInterface() {
        configurationService.setProperty("oai.bitstream.url.type", "something-else");
        String expected = configurationService.getProperty("oai.bitstream.baseUrl")
            + "/bitstreams/" + bitstream.getID() + "/download";

        assertEquals(expected, getBitstreamUrlFromMetadata());
    }

    /**
     * Find the "url" field of the bitstream in bundles/bundle/bitstreams/bitstream of the XOAI metadata.
     */
    private String getBitstreamUrlFromMetadata() {
        return getBitstreamUrlFromMetadata(bitstream);
    }

    private String getBitstreamUrlFromMetadata(Bitstream target) {
        Metadata metadata = ItemUtils.retrieveMetadata(context, item);
        Element bundles = ItemUtils.getElement(metadata.getElement(), "bundles");
        for (Element bundle : bundles.getElement()) {
            Element bitstreams = ItemUtils.getElement(bundle.getElement(), "bitstreams");
            for (Element bitstreamElement : bitstreams.getElement()) {
                String name = getField(bitstreamElement, "name");
                if (target.getName().equals(name)) {
                    return getField(bitstreamElement, "url");
                }
            }
        }
        fail("Bitstream " + target.getName() + " not found in XOAI metadata");
        return null;
    }

    private String getField(Element element, String fieldName) {
        for (Element.Field field : element.getField()) {
            if (fieldName.equals(field.getName())) {
                return field.getValue();
            }
        }
        return null;
    }
}
