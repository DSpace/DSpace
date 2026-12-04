/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.license;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

import java.util.List;
import java.util.Map;

import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.junit.Before;
import org.junit.Test;

/**
 * Integration tests for {@link CCLicenseConnectorServiceImpl}, based on the configured CC license CSV.
 */
public class CCLicenseConnectorServiceImplIT extends AbstractIntegrationTestWithDatabase {

    private static final String CC_30 = "license1";
    private static final String CC_40 = "license265";
    private static final String CC_ZERO = "license271";
    private static final String MARK = "license272";
    private static final String CERTIFICATION = "license273";
    private static final String SAMPLING = "license274";
    private static final String PICKER = CCLicenseConnectorServiceImpl.PICKER_ID;

    private CCLicenseConnectorService ccLicenseConnectorService;
    private ConfigurationService configurationService;

    @Before
    public void init() {
        ccLicenseConnectorService = DSpaceServicesFactory.getInstance().getServiceManager()
                .getServicesByType(CCLicenseConnectorService.class).get(0);
        configurationService = DSpaceServicesFactory.getInstance().getConfigurationService();
    }

    @Test
    public void retrieveLicensesDefaultClassFilterTest() {
        // Default cc.license.classfilter = recombo, mark, certification
        Map<String, CCLicense> licenses = ccLicenseConnectorService.retrieveLicenses("en");

        assertThat(licenses.keySet(), containsInAnyOrder(PICKER, CC_30, CC_40, CC_ZERO));
    }

    @Test
    public void retrieveLicensesWithoutClassFilterTest() {
        configurationService.setProperty("cc.license.classfilter", null);

        Map<String, CCLicense> licenses = ccLicenseConnectorService.retrieveLicenses("en");

        assertThat(licenses.keySet(), containsInAnyOrder(PICKER, CC_30, CC_40, CC_ZERO, MARK, CERTIFICATION,
                SAMPLING));
    }

    @Test
    public void retrieveLicensesExcludeByCCVersionAndUnitTest() {
        configurationService.setProperty("cc.license.classfilter", new String[] {"CC3.0", "zero"});

        Map<String, CCLicense> licenses = ccLicenseConnectorService.retrieveLicenses("en");

        assertThat(licenses.keySet(), containsInAnyOrder(PICKER, CC_40, MARK, CERTIFICATION, SAMPLING));
    }

    @Test
    public void retrieveLicensesExcludeStandardTest() {
        configurationService.setProperty("cc.license.classfilter", new String[] {"standard"});

        Map<String, CCLicense> licenses = ccLicenseConnectorService.retrieveLicenses("en");

        assertThat(licenses.keySet(), containsInAnyOrder(PICKER, CC_ZERO, MARK, CERTIFICATION, SAMPLING));
    }

    @Test
    public void retrieveLicensesExcludePickerTest() {
        configurationService.setProperty("cc.license.classfilter", new String[] {"picker"});

        Map<String, CCLicense> licenses = ccLicenseConnectorService.retrieveLicenses("en");

        assertThat(licenses.keySet(), containsInAnyOrder(CC_30, CC_40, CC_ZERO, MARK, CERTIFICATION, SAMPLING));
    }

    @Test
    public void retrievePickerTest() {
        Map<String, CCLicense> licenses = ccLicenseConnectorService.retrieveLicenses("en");

        // the picker comes first, followed by the CC versions (newest first) as a sensible default
        assertThat(List.copyOf(licenses.keySet()), contains(PICKER, CC_40, CC_30, CC_ZERO));
        CCLicense picker = licenses.get(PICKER);
        assertThat(picker.getCcLicenseFieldList(), hasSize(1));
        CCLicenseField field = picker.getCcLicenseFieldList().get(0);
        assertThat(field.getId(), is("license"));
        // CC 4.0, then CC 3.0 with the configured jurisdiction (us), then the public domain tools that are not
        // excluded by the default cc.license.classfilter
        assertThat(field.getFieldEnum().stream().map(CCLicenseFieldEnum::getId).toList(), contains(
                "by-4.0", "by-sa-4.0", "by-nc-4.0", "by-nc-sa-4.0", "by-nd-4.0", "by-nc-nd-4.0",
                "by-3.0-us", "by-sa-3.0-us", "by-nc-3.0-us", "by-nc-sa-3.0-us", "by-nd-3.0-us", "by-nc-nd-3.0-us",
                "zero-1.0"));
        CCLicenseFieldEnum byNc = field.getFieldEnum().get(2);
        assertThat(byNc.getLabel(), is("CC BY-NC 4.0 (Attribution-NonCommercial 4.0 International)"));
        assertThat(byNc.getDescription(), is("cc-license.picker.option.by-nc.hint"));
        assertThat(field.getFieldEnum().get(12).getLabel(), is("CC0 1.0 Universal"));
        assertThat(field.getFieldEnum().get(12).getDescription(), is("cc-license.picker.option.zero.hint"));
    }

    @Test
    public void retrievePickerFollowsClassFilterAndJurisdictionTest() {
        configurationService.setProperty("cc.license.classfilter", new String[] {"CC4.0", "zero"});
        configurationService.setProperty("cc.license.jurisdiction", "none");

        CCLicense picker = ccLicenseConnectorService.retrieveLicenses("en").get(PICKER);

        // without a fixed jurisdiction, the generic (unported) 3.0 licenses are offered
        assertThat(picker.getCcLicenseFieldList().get(0).getFieldEnum().stream()
                        .map(CCLicenseFieldEnum::getId).toList(), contains(
                "by-3.0", "by-sa-3.0", "by-nc-3.0", "by-nc-sa-3.0", "by-nd-3.0", "by-nc-nd-3.0",
                "mark-1.0", "certification-1.0-us"));
    }

    @Test
    public void retrieveRightsByPickerTest() {
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(PICKER, "en", Map.of("license", "by-4.0")),
                is("https://creativecommons.org/licenses/by/4.0/"));
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(PICKER, "en",
                        Map.of("license", "by-nc-sa-4.0")),
                is("https://creativecommons.org/licenses/by-nc-sa/4.0/"));
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(PICKER, "en",
                        Map.of("license", "by-nd-3.0-us")),
                is("https://creativecommons.org/licenses/by-nd/3.0/us/"));
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(PICKER, "en", Map.of("license", "zero-1.0")),
                is("https://creativecommons.org/publicdomain/zero/1.0/"));
    }

    @Test
    public void retrieveRightsByPickerInvalidTest() {
        // unknown option
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(PICKER, "en", Map.of("license", "by-xx-4.0")),
                nullValue());
        // missing answer
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(PICKER, "en", Map.of()), nullValue());
        // option excluded by the default cc.license.classfilter
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(PICKER, "en", Map.of("license", "mark-1.0")),
                nullValue());
    }

    @Test
    public void retrieveLicensesConfiguredJurisdictionTest() {
        configurationService.setProperty("cc.license.jurisdiction", "de");

        List<CCLicenseFieldEnum> enums = getJurisdictionEnums();

        assertThat(enums.stream().map(CCLicenseFieldEnum::getId).toList(), contains("de"));
    }

    @Test
    public void retrieveLicensesUnportedJurisdictionTest() {
        configurationService.setProperty("cc.license.jurisdiction", null);

        List<CCLicenseFieldEnum> enums = getJurisdictionEnums();

        assertThat(enums.stream().map(CCLicenseFieldEnum::getId).toList(), contains(""));
    }

    @Test
    public void retrieveLicensesUserSelectedJurisdictionTest() {
        configurationService.setProperty("cc.license.jurisdiction", "none");

        List<String> ids = getJurisdictionEnums().stream().map(CCLicenseFieldEnum::getId).toList();

        // generic/unported option first, followed by all 3.0 jurisdictions of the CSV
        assertThat(ids, hasSize(44));
        assertThat(ids.get(0), is(""));
        assertThat(ids, hasItems("us", "de", "nz"));
    }

    @Test
    public void retrieveRightsByQuestionTest() {
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(CC_40, "en",
                        Map.of("commercial", "n", "derivatives", "sa")),
                is("https://creativecommons.org/licenses/by-nc-sa/4.0/"));
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(CC_30, "en",
                        Map.of("commercial", "y", "derivatives", "n", "jurisdiction", "us")),
                is("https://creativecommons.org/licenses/by-nd/3.0/us/"));
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(CC_ZERO, "en", Map.of()),
                is("https://creativecommons.org/publicdomain/zero/1.0/"));
    }

    @Test
    public void retrieveSamplingLicenseTest() {
        configurationService.setProperty("cc.license.classfilter", null);

        CCLicense sampling = ccLicenseConnectorService.retrieveLicenses("en").get(SAMPLING);

        assertThat(sampling.getCcLicenseFieldList(), hasSize(1));
        assertThat(sampling.getCcLicenseFieldList().get(0).getFieldEnum().stream()
                        .map(CCLicenseFieldEnum::getId).toList(),
                contains("sampling", "samplingplus", "ncsamplingplus"));
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(SAMPLING, "en", Map.of("sampling", "sampling")),
                is("https://creativecommons.org/licenses/sampling/1.0/"));
        assertThat(ccLicenseConnectorService.retrieveRightsByQuestion(SAMPLING, "en",
                        Map.of("sampling", "ncsamplingplus")),
                is("https://creativecommons.org/licenses/nc-sampling+/1.0/"));
        assertThat(ccLicenseConnectorService.retrieveLicenseName("https://creativecommons.org/licenses/sampling+/1.0/"),
                is("Sampling Plus 1.0 Generic"));
    }

    @Test
    public void retrieveLicenseNameTest() {
        assertThat(ccLicenseConnectorService.retrieveLicenseName("https://creativecommons.org/licenses/by/4.0/"),
                is("Attribution 4.0 International"));
        assertThat(ccLicenseConnectorService.retrieveLicenseName("https://example.org/unknown-license"),
                nullValue());
    }

    private List<CCLicenseFieldEnum> getJurisdictionEnums() {
        CCLicense cc30 = ccLicenseConnectorService.retrieveLicenses("en").get(CC_30);
        return cc30.getCcLicenseFieldList().stream()
                .filter(field -> "jurisdiction".equals(field.getId()))
                .findFirst()
                .orElseThrow()
                .getFieldEnum();
    }
}
