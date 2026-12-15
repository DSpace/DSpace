/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.core;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.io.File;
import java.util.Arrays;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dspace.AbstractDSpaceTest;
import org.junit.Test;

/**
 * Tests for {@link LDN}.
 */
public class LDNTest extends AbstractDSpaceTest {

    @Test
    public void testGenerateLDNMessage() {
        LDN ldn = new LDN();
        ldn.setContent("test", "/*[- A comment -]*/\n{\"id\": \"[(${params[0]})]\", \"name\": \"[(${params[1]})]\"}\n");
        ldn.addArgument("urn:uuid:1234");
        ldn.addArgument(null);

        assertEquals("{\"id\": \"urn:uuid:1234\", \"name\": \"\"}\n", ldn.generateLDNMessage());
    }

    @Test
    public void testInvalidTemplate() {
        LDN ldn = new LDN();
        ldn.setContent("test", "{\"id\": \"[(${params[1]})]\"}");
        ldn.addArgument("urn:uuid:1234");

        assertThrows(RuntimeException.class, ldn::generateLDNMessage);
    }

    /**
     * Every LDN template shipped with DSpace should render to valid JSON.
     */
    @Test
    public void testAllLDNTemplatesRender() throws Exception {
        File[] templates = new File(kernelImpl.getConfigurationService().getProperty("dspace.dir"), "config/ldn")
                .listFiles();
        assertThat("LDN templates should be found", templates.length, is(not(0)));
        Arrays.sort(templates);
        ObjectMapper mapper = new ObjectMapper();
        for (File template : templates) {
            LDN ldn = LDN.getLDNMessage(template.getName());
            for (int i = 0; i < 15; i++) {
                ldn.addArgument("https://example.org/param" + i);
            }
            // {15} is a JSON fragment, used by the endorsement resubmission template
            ldn.addArgument("\"inReplyTo\": \"urn:uuid:1234\",");

            JsonNode json = mapper.readTree(ldn.generateLDNMessage());
            assertEquals(template.getName() + " should render the message id",
                    "https://example.org/param9", json.get("id").asText());
        }
    }
}
