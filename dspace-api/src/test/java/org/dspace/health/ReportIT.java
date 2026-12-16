/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.health;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.dspace.AbstractIntegrationTestWithDatabase;
import org.junit.Test;

/**
 * Integration tests for {@link Report}.
 */
public class ReportIT extends AbstractIntegrationTestWithDatabase {

    @Test
    public void testForOptionSetsTheNumberOfDays() throws Exception {
        ByteArrayOutputStream capturedOutput = new ByteArrayOutputStream();
        PrintStream originalOut = System.out;
        System.setOut(new PrintStream(capturedOutput));
        try {
            // Check 0 is "General Information", which prints the report period
            Report.main(new String[] {"-c", "0", "-f", "3"});
        } finally {
            System.setOut(originalOut);
        }

        LocalDate till = LocalDate.now(ZoneOffset.UTC);
        assertThat(capturedOutput.toString(),
                   containsString("From - Till: " + till.minusDays(3) + " - " + till));
    }
}
