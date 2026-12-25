/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.harvest;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.sql.SQLException;

import org.junit.Test;

/**
 * Tests for harvest configuration and scheduling after a failed attempt.
 */
public class HarvestedCollectionServiceImplTest {

    private final HarvestedCollectionServiceImpl service = new HarvestedCollectionServiceImpl();

    @Test
    public void unknownErrorAllowsManualRetryButNotScheduledHarvest() throws SQLException {
        HarvestedCollection harvest = new HarvestedCollection();
        harvest.setHarvestParams(HarvestedCollection.TYPE_DMD, "https://example.org/oai", "set", "oai_dc");
        harvest.setHarvestStatus(HarvestedCollection.STATUS_UNKNOWN_ERROR);

        assertTrue(service.isHarvestable(harvest));
        assertFalse(service.isReady(harvest));
    }

    @Test
    public void unknownErrorDoesNotMakeIncompleteConfigurationHarvestable() throws SQLException {
        HarvestedCollection harvest = new HarvestedCollection();
        harvest.setHarvestParams(HarvestedCollection.TYPE_DMD, null, "set", "oai_dc");
        harvest.setHarvestStatus(HarvestedCollection.STATUS_UNKNOWN_ERROR);

        assertFalse(service.isHarvestable(harvest));
    }
}
