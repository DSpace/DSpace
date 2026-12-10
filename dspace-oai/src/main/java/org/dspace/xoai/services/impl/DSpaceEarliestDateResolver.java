/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.xoai.services.impl;

import java.sql.SQLException;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;

import jakarta.persistence.NoResultException;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dspace.content.MetadataValue;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.MetadataValueService;
import org.dspace.core.Context;
import org.dspace.util.MultiFormatDateParser;
import org.dspace.xoai.exceptions.InvalidMetadataFieldException;
import org.dspace.xoai.services.api.EarliestDateResolver;
import org.dspace.xoai.services.api.FieldResolver;
import org.springframework.beans.factory.annotation.Autowired;

public class DSpaceEarliestDateResolver implements EarliestDateResolver {
    private static final Logger log = LogManager.getLogger(DSpaceEarliestDateResolver.class);

    @Autowired
    private FieldResolver fieldResolver;

    @Override
    public Instant getEarliestDate(Context context) throws InvalidMetadataFieldException, SQLException {
        MetadataValueService metadataValueService = ContentServiceFactory.getInstance().getMetadataValueService();
        MetadataValue minimum = null;
        try {
            minimum = metadataValueService.getMinimum(context,
                                                      fieldResolver.getFieldID(context, "dc.date.available"));
        } catch (NoResultException e) {
          // This error only occurs if no metadataFields of this type exist (i.e. no minimum exists)
          // It can be safely ignored in this scenario, as it implies the DSpace is empty.
        }

        if (null != minimum && StringUtils.isNotBlank(minimum.getValue())) {
            Instant earliest = parseDate(minimum.getValue());
            if (earliest != null) {
                return earliest;
            }
            log.warn("Unable to parse the earliest dc.date.available value '{}'. Using the current date instead.",
                     minimum.getValue());
        }

        return Instant.now();
    }

    /**
     * Parse a dc.date.available value. Full ISO-8601 instants (e.g. "2003-04-30T12:00:00Z") are parsed directly.
     * Other formats, including dates without a time (e.g. "2003-04-30"), are parsed by
     * {@link MultiFormatDateParser}, which interprets them as the start of the day (or month, or year) in UTC.
     *
     * @param value the metadata value
     * @return the parsed instant, or null if the value could not be parsed
     */
    private Instant parseDate(String value) {
        String trimmed = value.trim();
        try {
            return Instant.parse(trimmed);
        } catch (DateTimeParseException e) {
            // Not a full ISO-8601 instant. Try the other supported date formats below.
        }
        ZonedDateTime date = MultiFormatDateParser.parse(trimmed);
        return date != null ? date.toInstant() : null;
    }
}
