/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;

import org.apache.commons.codec.CharEncoding;
import org.apache.commons.io.IOUtils;
import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.builder.BitstreamBuilder;
import org.dspace.builder.BundleBuilder;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.BitstreamService;
import org.dspace.content.service.BundleService;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests that the bitstreams which the media filters derived from a bitstream (thumbnail, extracted text)
 * are deleted together with that bitstream.
 */
public class BitstreamDerivativesIT extends AbstractIntegrationTestWithDatabase {

    private final BitstreamService bitstreamService = ContentServiceFactory.getInstance().getBitstreamService();
    private final BundleService bundleService = ContentServiceFactory.getInstance().getBundleService();

    private Item item;
    private Bundle originalBundle;
    private Bundle thumbnailBundle;
    private Bundle textBundle;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).withName("parent community").build();
        Collection collection = CollectionBuilder.createCollection(context, community)
                                                 .withName("collection").build();
        item = ItemBuilder.createItem(context, collection).withTitle("item with derivatives").build();
        originalBundle = BundleBuilder.createBundle(context, item).withName("ORIGINAL").build();
        thumbnailBundle = BundleBuilder.createBundle(context, item).withName("THUMBNAIL").build();
        textBundle = BundleBuilder.createBundle(context, item).withName("TEXT").build();
        context.restoreAuthSystemState();
    }

    @Test
    public void deletingABitstreamDeletesItsDerivatives() throws Exception {
        context.turnOffAuthorisationSystem();
        Bitstream source = createBitstream(originalBundle, "report.pdf");
        Bitstream otherSource = createBitstream(originalBundle, "other.pdf");
        // names as given by the "JPEG Thumbnail" / "PDFBox JPEG Thumbnail" and "Text Extractor" filters
        Bitstream thumbnail = createBitstream(thumbnailBundle, "report.pdf.jpg");
        Bitstream text = createBitstream(textBundle, "report.pdf.txt");
        Bitstream otherThumbnail = createBitstream(thumbnailBundle, "other.pdf.jpg");
        context.restoreAuthSystemState();

        context.setCurrentUser(admin);
        bitstreamService.delete(context, source);
        context.commit();

        assertTrue(context.reloadEntity(source).isDeleted());
        assertTrue("thumbnail of the deleted bitstream", context.reloadEntity(thumbnail).isDeleted());
        assertTrue("extracted text of the deleted bitstream", context.reloadEntity(text).isDeleted());
        assertFalse(context.reloadEntity(otherSource).isDeleted());
        assertFalse("thumbnail of another bitstream", context.reloadEntity(otherThumbnail).isDeleted());
    }

    @Test
    public void removingABitstreamFromItsBundleDeletesItsDerivatives() throws Exception {
        context.turnOffAuthorisationSystem();
        Bitstream source = createBitstream(originalBundle, "report.pdf");
        Bitstream thumbnail = createBitstream(thumbnailBundle, "report.pdf.jpg");
        context.restoreAuthSystemState();

        context.setCurrentUser(admin);
        bundleService.removeBitstream(context, context.reloadEntity(originalBundle), source);
        context.commit();

        assertTrue(context.reloadEntity(source).isDeleted());
        assertTrue(context.reloadEntity(thumbnail).isDeleted());
    }

    @Test
    public void derivativesAreKeptWhenAnotherBitstreamHasTheSameName() throws Exception {
        context.turnOffAuthorisationSystem();
        Bitstream source = createBitstream(originalBundle, "report.pdf");
        Bitstream sameName = createBitstream(originalBundle, "report.pdf");
        Bitstream thumbnail = createBitstream(thumbnailBundle, "report.pdf.jpg");
        context.restoreAuthSystemState();

        context.setCurrentUser(admin);
        bitstreamService.delete(context, source);
        context.commit();

        assertTrue(context.reloadEntity(source).isDeleted());
        assertFalse(context.reloadEntity(sameName).isDeleted());
        assertFalse("derivative can still belong to the other bitstream",
                    context.reloadEntity(thumbnail).isDeleted());
    }

    @Test
    public void deletingADerivativeDoesNotDeleteOtherBitstreams() throws Exception {
        context.turnOffAuthorisationSystem();
        // "a.jpg" in THUMBNAIL is the thumbnail of "a"; "a.jpg.jpg" is the thumbnail of "a.jpg"
        Bitstream sourceA = createBitstream(originalBundle, "a");
        Bitstream sourceAJpg = createBitstream(originalBundle, "a.jpg");
        Bitstream thumbnailOfA = createBitstream(thumbnailBundle, "a.jpg");
        Bitstream thumbnailOfAJpg = createBitstream(thumbnailBundle, "a.jpg.jpg");
        context.restoreAuthSystemState();

        context.setCurrentUser(admin);
        bitstreamService.delete(context, thumbnailOfA);
        context.commit();

        assertTrue(context.reloadEntity(thumbnailOfA).isDeleted());
        assertFalse(context.reloadEntity(thumbnailOfAJpg).isDeleted());
        assertFalse(context.reloadEntity(sourceA).isDeleted());
        assertFalse(context.reloadEntity(sourceAJpg).isDeleted());
    }

    private Bitstream createBitstream(Bundle bundle, String name) throws Exception {
        try (InputStream is = IOUtils.toInputStream("Dummy content", CharEncoding.UTF_8)) {
            return BitstreamBuilder.createBitstream(context, bundle, is).withName(name).build();
        }
    }
}
