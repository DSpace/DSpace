/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.crosswalk;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.dspace.AbstractDSpaceTest;
import org.dspace.content.Bitstream;
import org.dspace.content.service.BitstreamFormatService;
import org.dspace.content.service.BitstreamService;
import org.dspace.core.Constants;
import org.dspace.core.Context;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.Test;

/**
 * Unit tests for {@link PREMISCrosswalk}.
 */
public class PREMISCrosswalkTest extends AbstractDSpaceTest {

    private static final Namespace PREMIS_NS =
        Namespace.getNamespace("premis", "http://www.loc.gov/standards/premis");

    @Test
    public void testIngestBitstreamLargerThan2GiB() throws Exception {
        long size = 3_000_000_000L;
        Context context = mock(Context.class);
        Bitstream bitstream = mock(Bitstream.class);
        when(bitstream.getType()).thenReturn(Constants.BITSTREAM);
        when(bitstream.getSizeBytes()).thenReturn(size);

        PREMISCrosswalk crosswalk = new PREMISCrosswalk();
        crosswalk.bitstreamService = mock(BitstreamService.class);
        crosswalk.bitstreamFormatService = mock(BitstreamFormatService.class);

        Element object = new Element("object", PREMIS_NS)
            .addContent(new Element("objectCharacteristics", PREMIS_NS)
                .addContent(new Element("size", PREMIS_NS).setText(String.valueOf(size))));

        crosswalk.ingest(context, bitstream, List.of(object), false);

        verify(crosswalk.bitstreamService).update(context, bitstream);
    }
}
