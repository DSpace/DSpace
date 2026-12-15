/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.eperson;

import static org.junit.Assert.assertEquals;

import org.dspace.AbstractUnitTest;
import org.dspace.eperson.factory.EPersonServiceFactory;
import org.dspace.eperson.service.RegistrationDataService;
import org.junit.Test;

/**
 * Unit tests for {@link RegistrationDataService}.
 */
public class RegistrationDataServiceTest extends AbstractUnitTest {

    private final RegistrationDataService registrationDataService =
        EPersonServiceFactory.getInstance().getRegistrationDataService();

    /**
     * The net id of a registration is copied to the netid of the EPerson, so it has to accept the same length.
     */
    @Test
    public void testCreateWithLongestNetId() throws Exception {
        String netId = "n".repeat(2306);

        context.turnOffAuthorisationSystem();
        RegistrationData registrationData =
            registrationDataService.create(context, netId, RegistrationTypeEnum.ORCID);
        String token = registrationData.getToken();

        // The query flushes the new registration to the database
        assertEquals(netId, registrationDataService.findByToken(context, token).getNetId());

        registrationDataService.deleteByToken(context, token);
        context.restoreAuthSystemState();
    }
}
