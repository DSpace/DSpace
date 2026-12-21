/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.converter;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.dspace.app.bulkaccesscontrol.model.BulkAccessConditionConfiguration;
import org.dspace.app.rest.model.AccessConditionOptionRest;
import org.dspace.app.rest.projection.Projection;
import org.dspace.submit.model.AccessConditionOption;
import org.junit.Test;
import org.mockito.MockedStatic;

/**
 * Unit tests for {@link BulkAccessConditionConverter}.
 */
public class BulkAccessConditionConverterTest {

    private final BulkAccessConditionConverter converter = new BulkAccessConditionConverter();

    @Test
    // The stubbing lambdas call LocalDateTime.now() only to select the method to mock
    @SuppressWarnings("ReturnValueIgnored")
    public void testMaxDatesAreRelativeToTheCurrentTimeOfEachConversion() {
        BulkAccessConditionConfiguration config = configWithEmbargoLimit("+1MONTH");
        LocalDateTime firstNow = LocalDateTime.of(2026, 1, 10, 12, 0);
        LocalDateTime secondNow = LocalDateTime.of(2026, 3, 20, 12, 0);

        try (MockedStatic<LocalDateTime> clock = mockStatic(LocalDateTime.class, CALLS_REAL_METHODS)) {
            clock.when(() -> LocalDateTime.now(any(ZoneId.class))).thenReturn(firstNow);
            AccessConditionOptionRest first = convertFirstItemOption(config);

            // The converter is a singleton: a later request must not reuse the "now" of the first one
            clock.when(() -> LocalDateTime.now(any(ZoneId.class))).thenReturn(secondNow);
            AccessConditionOptionRest second = convertFirstItemOption(config);

            assertEquals(firstNow.plusMonths(1).toLocalDate(), first.getMaxStartDate());
            assertEquals(secondNow.plusMonths(1).toLocalDate(), second.getMaxStartDate());
        }
    }

    private AccessConditionOptionRest convertFirstItemOption(BulkAccessConditionConfiguration config) {
        return converter.convert(config, Projection.DEFAULT).getItemAccessConditionOptions().get(0);
    }

    private BulkAccessConditionConfiguration configWithEmbargoLimit(String startDateLimit) {
        AccessConditionOption embargo = new AccessConditionOption();
        embargo.setName("embargo");
        embargo.setHasStartDate(true);
        embargo.setHasEndDate(false);
        embargo.setStartDateLimit(startDateLimit);

        BulkAccessConditionConfiguration config = new BulkAccessConditionConfiguration();
        config.setName("default");
        config.setItemAccessConditionOptions(List.of(embargo));
        config.setBitstreamAccessConditionOptions(List.of());
        return config;
    }
}
