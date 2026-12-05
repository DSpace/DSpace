/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.license;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.dspace.services.ConfigurationService;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Implementation for the Creative Commons license connector service.
 *
 * <p>This service builds Creative Commons license definitions from a local CSV
 * configuration and resolves license URIs based on user-selected field values.</p>
 *
 * <p>It does not perform any outbound HTTP calls. All license metadata is derived
 * from local configuration files:</p>
 * <ul>
 *   <li>{@code dspace.cc-license.csv} — license definitions and URL mappings</li>
 * </ul>
 *
 * <p>The service also applies business rules for mapping user selections
 * (commercial use, derivatives, jurisdiction) into CC license units.</p>
 */
public class CCLicenseConnectorServiceImpl implements CCLicenseConnectorService {

    private Logger log = org.apache.logging.log4j.LogManager.getLogger(CCLicenseConnectorServiceImpl.class);

    @Autowired
    private CCLicenseCSVRepository csvRepo;

    // Answer map keys
    private static final String FIELD_COMMERCIAL  = "commercial";
    private static final String FIELD_DERIVATIVES = "derivatives";
    private static final String FIELD_JURISDICTION = "jurisdiction";
    private static final String FIELD_SAMPLING = "sampling";
    private static final String FIELD_LICENSE = "license";

    /**
     * ID of the license picker: a single list of all licenses that can be selected without answering questions.
     * The same value excludes the picker in {@code cc.license.classfilter}.
     */
    public static final String PICKER_ID = "picker";

    // The CC license units offered in the license picker, from least to most restrictive.
    // These are the same units the questions of the CC_GROUP licenses resolve to (see resolveUnit).
    private static final List<String> CC_UNITS = List.of("by", "by-sa", "by-nc", "by-nc-sa", "by-nd", "by-nc-nd");

    /**
     * An option of the license picker.
     *
     * @param label the label of the option
     * @param description the description of the option (an i18n key, or empty)
     * @param url the canonical URL of the license
     */
    private record PickerOption(String label, String description, String url) {
    }

    // Sampling (recombo) answers mapped to their CC unit. The answers don't contain a '+' as it would be
    // decoded to a space in the query parameters of the REST API.
    private static final Map<String, String> SAMPLING_UNITS = Map.of(
            "sampling", "sampling",
            "samplingplus", "sampling+",
            "ncsamplingplus", "nc-sampling+"
    );

    @Autowired
    private ConfigurationService configurationService;

    /**
     * Builds the list of available license options for the UI.
     *
     * <p>Licenses are grouped based on the CSV {@code ENTRY_POINT} column:</p>
     * <ul>
     *   <li>{@code CC_GROUP} — grouped Creative Commons license families (e.g. CC 3.0, 4.0)</li>
     *   <li>{@code RECOMBO_GROUP} — the retired Creative Commons Sampling licenses (version 1.0)</li>
     *   <li>{@code DIRECT} — standalone licenses (e.g. public domain tools)</li>
     * </ul>
     *
     * <p>CC_GROUP entries share a common license structure but differ in version and optional jurisdiction support.</p>
     *
     * <p>CC_GROUP entries are returned first, newest version first, so the first of them is a sensible default.</p>
     *
     * <p>Before these, a license picker (ID {@value #PICKER_ID}) lists every available CC_GROUP and DIRECT license
     * as a single option, for users who already know which license they need.</p>
     *
     * @param language the current language in the ui
     *
     * @return A map of licenseId's to CCLicense
     */
    @Override
    public Map<String, CCLicense> retrieveLicenses(String language) {
        List<String> excluded = Arrays.asList(configurationService.getArrayProperty("cc.license.classfilter"));
        Map<String, CCLicense> licenses = new LinkedHashMap<>();

        if (!excluded.contains(PICKER_ID)) {
            List<CCLicenseFieldEnum> options = new ArrayList<>();
            buildPickerOptions(excluded).forEach((id, option) ->
                    options.add(new CCLicenseFieldEnum(id, option.label(), option.description())));
            if (!options.isEmpty()) {
                licenses.put(PICKER_ID, new CCLicense(PICKER_ID, "Select a license", List.of(
                        new CCLicenseField(FIELD_LICENSE, "cc-license.picker.label", "cc-license.picker.hint",
                                options))));
            }
        }

        for (CCLicenseCSVRow row : getEntryPointsNewestCCFirst()) {

            if ("CC_GROUP".equals(row.getEntryPoint())) {
                if (isExcludedCCGroup(row, excluded)) {
                    continue;
                }
                boolean includeJurisdiction = "3.0".equals(row.getVersion());

                // The row ID is used as license ID because the IDENTIFIER column contains spaces,
                // which the REST repository does not accept
                licenses.put(row.getId(),
                        buildCCLicense(
                                row.getId(),
                                "Creative Commons License (" + row.getVersion() + ")",
                                includeJurisdiction
                        )
                );
            } else if ("RECOMBO_GROUP".equals(row.getEntryPoint())) {
                if (excluded.contains("recombo")) {
                    continue;
                }
                licenses.put(row.getId(), buildSamplingLicense(row.getId(),
                        "Creative Commons Sampling License (" + row.getVersion() + ")"));
            } else if ("DIRECT".equals(row.getEntryPoint())) {
                if (isExcludedDirect(row, excluded)) {
                    continue;
                }
                licenses.put(
                        row.getId(),
                        new CCLicense(
                                row.getId(),
                                row.getTitle(),
                                Collections.emptyList()
                        )
                );
            }
        }

        return licenses;
    }

    /**
     * Returns the CSV entry points with the CC_GROUP entries first, newest version first, so clients can offer the
     * first license as a sensible default. The other entry points keep their CSV order.
     *
     * @return the ordered entry points
     */
    private List<CCLicenseCSVRow> getEntryPointsNewestCCFirst() {
        List<CCLicenseCSVRow> entryPoints = new ArrayList<>(csvRepo.getEntryPoints());
        entryPoints.sort(Comparator.comparing((CCLicenseCSVRow row) -> !"CC_GROUP".equals(row.getEntryPoint()))
                .thenComparing(row -> "CC_GROUP".equals(row.getEntryPoint()) ? row.getVersion() : "",
                        Comparator.reverseOrder()));
        return entryPoints;
    }

    /**
     * Whether a CC_GROUP license is excluded: "standard" excludes every CC version, "CC&lt;version&gt;"
     * (e.g. CC3.0) excludes a single one.
     */
    private boolean isExcludedCCGroup(CCLicenseCSVRow row, List<String> excluded) {
        return excluded.contains("standard") || excluded.contains("CC" + row.getVersion());
    }

    /**
     * Whether a DIRECT license is excluded, by its unit (e.g. zero, mark, certification).
     */
    private boolean isExcludedDirect(CCLicenseCSVRow row, List<String> excluded) {
        return excluded.contains(row.getUnit());
    }

    /**
     * Builds the options of the license picker, keyed by option ID ({@code <unit>-<version>[-<jurisdiction>]},
     * e.g. {@code by-nc-4.0}), in display order: the CC licenses of every available version (newest first, from
     * least to most restrictive), followed by the available DIRECT licenses (e.g. CC0).
     *
     * <p>For CC 3.0 the configured {@code cc.license.jurisdiction} is used. When it is not set or set to
     * {@code none}, the generic (unported) licenses are offered: choosing another jurisdiction is only possible
     * through the questions of the CC 3.0 license.</p>
     *
     * @param excluded the values of {@code cc.license.classfilter}
     * @return the picker options by ID
     */
    private Map<String, PickerOption> buildPickerOptions(List<String> excluded) {
        Map<String, PickerOption> options = new LinkedHashMap<>();
        List<CCLicenseCSVRow> entryPoints = getEntryPointsNewestCCFirst();

        List<CCLicenseCSVRow> ccGroups = entryPoints.stream()
                .filter(row -> "CC_GROUP".equals(row.getEntryPoint()) && !isExcludedCCGroup(row, excluded))
                .toList();
        for (CCLicenseCSVRow group : ccGroups) {
            String version = group.getVersion();
            String jurisdiction = "3.0".equals(version) ? getPickerJurisdiction() : "";
            for (String unit : CC_UNITS) {
                String url = csvRepo.findUri(version, unit, jurisdiction);
                CCLicenseCSVRow row = url == null ? null : csvRepo.getByURI(url);
                if (row == null) {
                    continue;
                }
                String code = "CC " + unit.toUpperCase() + " " + version
                        + (jurisdiction.isEmpty() ? "" : " " + jurisdiction.toUpperCase());
                options.put(pickerOptionId(unit, version, jurisdiction),
                        new PickerOption(code + " (" + row.getTitle() + ")",
                                "cc-license.picker.option." + unit + ".hint", url));
            }
        }

        for (CCLicenseCSVRow row : entryPoints) {
            if ("DIRECT".equals(row.getEntryPoint()) && !isExcludedDirect(row, excluded)) {
                options.put(pickerOptionId(row.getUnit(), row.getVersion(), row.getJurisdiction()),
                        new PickerOption(row.getTitle(), "cc-license.picker.option." + row.getUnit() + ".hint",
                                row.getUrl()));
            }
        }
        return options;
    }

    /**
     * Returns the jurisdiction of the CC 3.0 licenses in the license picker: the configured
     * {@code cc.license.jurisdiction}, or an empty string (unported) when it is not set or set to {@code none}.
     */
    private String getPickerJurisdiction() {
        String configured = StringUtils.trimToEmpty(configurationService.getProperty("cc.license.jurisdiction"));
        return "none".equals(configured) ? "" : configured;
    }

    private String pickerOptionId(String unit, String version, String jurisdiction) {
        return unit + "-" + version + (StringUtils.isBlank(jurisdiction) ? "" : "-" + jurisdiction);
    }

    /**
     * Builds a CC license with the standard commercial/derivatives fields,
     * and optionally a jurisdiction field for 3.0.
     *
     * @param id The ID of the CC License
     * @param label The Label to user for the License
     * @param includeJurisdiction   If Jurisdiction information should be included only used for 3.0
     *
     * @return Created CCLicense
     */
    private CCLicense buildCCLicense(String id, String label, boolean includeJurisdiction) {
        CCLicenseField commercial = new CCLicenseField(
                FIELD_COMMERCIAL,
                "cc-license.commercial.label",
                "cc-license.commercial.hint",
                List.of(
                    new CCLicenseFieldEnum("y", "cc-license.commercial.option.yes.label",
                            "cc-license.commercial.option.yes.hint"),
                    new CCLicenseFieldEnum("n", "cc-license.commercial.option.no.label",
                            "cc-license.commercial.option.no.hint")
                )
        );

        CCLicenseField derivatives = new CCLicenseField(
                FIELD_DERIVATIVES,
                "cc-license.derivatives.label",
                "cc-license.derivatives.hint",
                List.of(
                    new CCLicenseFieldEnum("y", "cc-license.derivatives.option.yes.label",
                            "cc-license.derivatives.option.yes.hint"),
                    new CCLicenseFieldEnum("sa", "cc-license.derivatives.option.sharealike.label",
                            "cc-license.derivatives.option.sharealike.hint"),
                    new CCLicenseFieldEnum("n", "cc-license.derivatives.option.no.label",
                            "cc-license.derivatives.option.no.hint")
                )
        );

        if (!includeJurisdiction) {
            return new CCLicense(id, label, List.of(commercial, derivatives));
        }

        // Build jurisdiction enum from the CSV — all distinct non-blank jurisdiction
        // codes that appear under version 3.0 in the CSV.
        CCLicenseField jurisdiction = new CCLicenseField(
                FIELD_JURISDICTION,
                "cc-license.jurisdiction.label",
                "cc-license.jurisdiction.hint",
                buildJurisdictionEnums()
        );

        return new CCLicense(id, label, List.of(commercial, derivatives, jurisdiction));
    }

    /**
     * Builds the CC Sampling (recombo) license, which has a single field to choose the sampling variant.
     *
     * @param id The ID of the CC License
     * @param label The Label to use for the License
     *
     * @return Created CCLicense
     */
    private CCLicense buildSamplingLicense(String id, String label) {
        CCLicenseField sampling = new CCLicenseField(
                FIELD_SAMPLING,
                "cc-license.sampling.label",
                "cc-license.sampling.hint",
                List.of(
                    new CCLicenseFieldEnum("sampling", "cc-license.sampling.option.sampling.label",
                            "cc-license.sampling.option.sampling.hint"),
                    new CCLicenseFieldEnum("samplingplus", "cc-license.sampling.option.samplingplus.label",
                            "cc-license.sampling.option.samplingplus.hint"),
                    new CCLicenseFieldEnum("ncsamplingplus", "cc-license.sampling.option.ncsamplingplus.label",
                            "cc-license.sampling.option.ncsamplingplus.hint")
                )
        );
        return new CCLicense(id, label, List.of(sampling));
    }

    /**
     * Builds the list of jurisdiction options for the CC 3.0 license, based on {@code cc.license.jurisdiction}.
     *
     * <p>The options are aligned with {@link CreativeCommonsServiceImpl#retrieveFullAnswerMap}, which replaces the
     * submitted jurisdiction with the configured one unless it is set to {@code none}:</p>
     * <ul>
     *   <li>not set or blank — only the generic (unported) option</li>
     *   <li>{@code none} — the generic option followed by all 3.0 jurisdictions from the CSV</li>
     *   <li>any other value — only the configured jurisdiction</li>
     * </ul>
     *
     * @return Valid CCLicenseFieldEnum's
     */
    private List<CCLicenseFieldEnum> buildJurisdictionEnums() {
        String configured = StringUtils.trimToEmpty(configurationService.getProperty("cc.license.jurisdiction"));
        CCLicenseFieldEnum unported = new CCLicenseFieldEnum("", "cc-license.jurisdiction.option.unported.label", "");

        if (configured.isEmpty()) {
            return List.of(unported);
        }
        if (!"none".equals(configured)) {
            return List.of(new CCLicenseFieldEnum(configured, configured.toUpperCase(), ""));
        }

        List<CCLicenseFieldEnum> enums = new ArrayList<>();
        enums.add(unported);
        for (String code : csvRepo.getJurisdictionsByVersion("3.0")) {
            enums.add(new CCLicenseFieldEnum(code, code.toUpperCase(), ""));
        }
        return enums;
    }

    /**
     * Resolves the canonical URL for a license selection.
     *
     * For CC0, PDM, and PDUS the URL is looked up directly by IDENTIFIER in the CSV.
     *
     * For CC 4.0 and CC 3.0, the {@code commercial} and {@code derivatives}
     * answers are mapped to a CC unit string (e.g. {@code by-nc-sa}), then the
     * CSV is searched for a row matching version + unit + jurisdiction.
     *
     * For the license picker, the {@code license} answer is the ID of one of its options.
     *
     * @param licenseId The id of the given license
     * @param language The current language
     * @param answerMap The current answers
     *
     * @return The canonical URL for a license selection
     */
    @Override
    public String retrieveRightsByQuestion(String licenseId, String language,
                                           Map<String, String> answerMap) {

        if (PICKER_ID.equals(licenseId)) {
            List<String> excluded = Arrays.asList(configurationService.getArrayProperty("cc.license.classfilter"));
            PickerOption option = buildPickerOptions(excluded).get(answerMap.get(FIELD_LICENSE));
            return option == null ? null : option.url();
        }

        CCLicenseCSVRow entry = csvRepo.getByIdentifier(licenseId);

        if (entry == null) {
            log.warn("Unknown licenseId: {}", licenseId);
            return null;
        }

        // Direct lookup licenses (CC0, PDM, PDUS, etc.)
        if (isDirectLicense(entry)) {
            return entry.getUrl();
        }

        // CC Sampling licenses (recombo)
        if ("RECOMBO_GROUP".equals(entry.getEntryPoint())) {
            String unit = SAMPLING_UNITS.get(answerMap.get(FIELD_SAMPLING));
            return unit == null ? null : csvRepo.findUri(entry.getVersion(), unit, "");
        }

        // CC licenses (3.0 / 4.0)
        if (isCreativeCommons(entry)) {
            String version = entry.getVersion();
            String commercial = answerMap.get(FIELD_COMMERCIAL);
            String derivatives = answerMap.get(FIELD_DERIVATIVES);

            String unit = resolveUnit(commercial, derivatives);

            String jurisdiction = "";
            if ("3.0".equals(version)) {
                jurisdiction = answerMap.get(FIELD_JURISDICTION);
            }

            return csvRepo.findUri(version, unit, jurisdiction);
        }

        log.warn("Unhandled license type: {}", licenseId);
        return null;
    }

    /**
     * Maps user answers for commercial use and derivative permissions into a
     * Creative Commons license unit identifier.
     *
     * <p>This method encodes the Creative Commons license decision matrix and
     * determines the correct license component string (e.g. {@code by-nc-sa}).</p>
     *
     * <p>Valid combinations correspond to standard CC license variants.</p>
     * @param commercial the commercial license
     * @param derivatives the derivative answers of that license
     * @return The license usage string
     */
    private String resolveUnit(String commercial, String derivatives) {
        boolean allowCommercial = "y".equals(commercial);
        boolean allowDerivatives = "y".equals(derivatives);
        boolean shareAlike = "sa".equals(derivatives);

        if (allowCommercial && allowDerivatives) {
            return "by";
        }
        if (allowCommercial && shareAlike) {
            return "by-sa";
        }
        if (allowCommercial) {
            return "by-nd";
        }
        if (allowDerivatives) {
            return "by-nc";
        }
        if (shareAlike) {
            return "by-nc-sa";
        }
        return "by-nc-nd";
    }

    @Override
    public String retrieveLicenseName(final String licenseURI) {
        CCLicenseCSVRow row = csvRepo.getByURI(licenseURI);
        if (row == null) {
            log.warn("Unknown license URI: {}", licenseURI);
            return null;
        }
        return row.getTitle();
    }

    private boolean isDirectLicense(CCLicenseCSVRow row) {
        return "publicdomain".equalsIgnoreCase(row.getCategory());
    }

    private boolean isCreativeCommons(CCLicenseCSVRow row) {
        return "licenses".equalsIgnoreCase(row.getCategory());
    }
}
