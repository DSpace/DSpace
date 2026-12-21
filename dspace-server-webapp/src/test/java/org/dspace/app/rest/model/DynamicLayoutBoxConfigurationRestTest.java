/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;

public class DynamicLayoutBoxConfigurationRestTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void relationConfigurationSerializesTypeOnce() throws Exception {
        String json = mapper.writeValueAsString(new DynamicLayoutBoxRelationConfigurationRest());
        assertEquals(1, countTypeProperties(json));
        assertTrue(json.contains("\"type\":\"" + DynamicLayoutBoxRelationConfigurationRest.NAME + "\""));
    }

    @Test
    public void metadataConfigurationSerializesTypeOnce() throws Exception {
        String json = mapper.writeValueAsString(new DynamicLayoutMetadataConfigurationRest());
        assertEquals(1, countTypeProperties(json));
        assertTrue(json.contains("\"type\":\"" + DynamicLayoutMetadataConfigurationRest.NAME + "\""));
    }

    @Test
    public void configurationDeserializesByType() throws Exception {
        String json = "{\"type\":\"" + DynamicLayoutMetadataConfigurationRest.NAME + "\",\"rows\":[]}";
        DynamicLayoutBoxConfigurationRest rest = mapper.readValue(json, DynamicLayoutBoxConfigurationRest.class);
        assertTrue(rest instanceof DynamicLayoutMetadataConfigurationRest);
        assertEquals(DynamicLayoutMetadataConfigurationRest.NAME,
                ((DynamicLayoutMetadataConfigurationRest) rest).getType());
    }

    private int countTypeProperties(String json) {
        Matcher matcher = Pattern.compile("\"type\":").matcher(json);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }
}
