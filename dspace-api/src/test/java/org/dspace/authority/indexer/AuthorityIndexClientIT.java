/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.authority.indexer;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;

import org.dspace.AbstractIntegrationTestWithDatabase;
import org.junit.Test;

/**
 * Integration tests for {@link AuthorityIndexClient}.
 */
public class AuthorityIndexClientIT extends AbstractIntegrationTestWithDatabase {

    @Test
    public void testHelpPrintsUsageAndDoesNotIndex() throws Exception {
        ByteArrayOutputStream capturedOutput = new ByteArrayOutputStream();
        PrintStream originalOut = System.out;
        System.setOut(new PrintStream(capturedOutput));
        try {
            AuthorityIndexClient.main(new String[] {"-h"});
        } finally {
            System.setOut(originalOut);
        }

        String output = capturedOutput.toString();
        assertThat(output, containsString("usage: dspace index-authority"));
        assertThat(output, not(containsString("Retrieving all data")));
    }
}
