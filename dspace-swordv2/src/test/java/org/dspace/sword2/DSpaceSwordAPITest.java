/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.sword2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.Test;

/**
 * Regression tests for {@link DSpaceSwordAPI#analyseAccept(String)}.
 * The public method delegates to {@link DSpaceSwordAPI#analyseAcceptHeader}
 * because constructing {@link DSpaceSwordAPI} initializes DSpace services.
 * Expectations for headers that already parsed are the historical results.
 * Headers that used to throw are expected to return a result instead.
 */
public class DSpaceSwordAPITest {

    private static final String CHROME_ACCEPT =
        "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,"
            + "image/apng,*/*;q=0.8,application/signed-exchange;v=b3;q=0.7";

    @Test
    public void chromeSignedExchangeDoesNotThrowAndKeepsQuality() {
        TreeMap<Float, List<String>> analysed = analyse(CHROME_ACCEPT);

        assertEquals(8, analysed.size());
        assertEquals(List.of("application/signed-exchange;v=b3"),
                     analysed.get(0.7f));
        assertEquals(List.of("*/*"), analysed.get(0.8f));
        assertEquals(List.of("application/xml"), analysed.get(0.9f));
        assertTrue(qualityOf(analysed, "text/html") > 0.9f);
        assertTrue(qualityOf(analysed, "text/html")
                       < qualityOf(analysed, "application/xhtml+xml"));
        assertTrue(qualityOf(analysed, "application/xhtml+xml")
                       < qualityOf(analysed, "image/avif"));
        assertTrue(qualityOf(analysed, "image/avif")
                       < qualityOf(analysed, "image/webp"));
        assertTrue(qualityOf(analysed, "image/webp")
                       < qualityOf(analysed, "image/apng"));
    }

    @Test
    public void swordTypeParameterWithQuality() {
        TreeMap<Float, List<String>> analysed = analyse(
            "application/atom+xml;type=entry;q=1.0,application/atom+xml;type=feed;q=0.9");

        assertEquals(List.of("application/atom+xml;type=feed"), analysed.get(0.9f));
        assertEquals(List.of("application/atom+xml;type=entry"), analysed.get(1.0f));
        assertEquals(List.of(0.9f, 1.0f), new ArrayList<>(analysed.keySet()));
    }

    @Test
    public void numericParameterTailKeepsLegacyQuality() {
        TreeMap<Float, List<String>> analysed = analyse(
            "application/rdf+xml;q=0.6,application/atom+xml;v=1;q=0.5");

        assertEquals(List.of("application/rdf+xml"), analysed.get(0.6f));
        assertEquals(List.of("application/atom+xml;v=1"), analysed.get(1.0f));
        assertNull(analysed.get(0.5f));
    }

    @Test
    public void legacyZeroAndNegativeParameterTailsStayOnTheOldFormula() {
        TreeMap<Float, List<String>> zero = analyse("application/xml;v=0;q=0.4");
        TreeMap<Float, List<String>> negative = analyse("application/xml;v=-1;q=0.4");

        assertEquals(List.of("application/xml;v=0"), zero.get(0.0f));
        assertNull(zero.get(0.4f));
        assertEquals(List.of("application/xml;v=-1"), negative.get(1.0f));
        assertNull(negative.get(0.4f));
    }

    @Test
    public void negativeQualityUsesTheHistoricalFormula() {
        TreeMap<Float, List<String>> analysed = analyse("application/xml;q=-1");

        assertEquals(List.of("application/xml"), analysed.get(1.0f));
    }

    @Test
    public void nanQualityDoesNotThrow() {
        TreeMap<Float, List<String>> analysed = analyse("application/xml;q=NaN");

        assertEquals(1, analysed.size());
        assertTrue(Float.isNaN(analysed.firstKey()));
        assertEquals(List.of("application/xml"), analysed.firstEntry().getValue());
    }

    @Test
    public void infiniteQualityIsStoredAsExplicit() {
        TreeMap<Float, List<String>> analysed = analyse("application/xml;q=Infinity");

        assertEquals(Float.valueOf(Float.POSITIVE_INFINITY), analysed.firstKey());
        assertEquals(List.of("application/xml"), analysed.firstEntry().getValue());
    }

    @Test
    public void nullHeaderReturnsNull() {
        assertNull(DSpaceSwordAPI.analyseAcceptHeader(null));
    }

    @Test
    public void plainQualityAndBareType() {
        TreeMap<Float, List<String>> quality = analyse("application/xml;q=0.5");
        TreeMap<Float, List<String>> bare = analyse("application/xml");

        assertEquals(List.of("application/xml"), quality.get(0.5f));
        assertEquals(List.of("application/xml"), bare.get(1.0f));
    }

    @Test
    public void multipleExplicitQualitiesStayInAscendingKeyOrder() {
        TreeMap<Float, List<String>> analysed = analyse(
            "text/html;q=0.5,application/xml;q=0.9,*/*;q=0.1");

        assertEquals(List.of(0.1f, 0.5f, 0.9f), new ArrayList<>(analysed.keySet()));
        assertEquals(List.of("*/*"), analysed.get(0.1f));
        assertEquals(List.of("text/html"), analysed.get(0.5f));
        assertEquals(List.of("application/xml"), analysed.get(0.9f));
    }

    @Test
    public void equalQualitiesStayInHeaderOrder() {
        TreeMap<Float, List<String>> analysed = analyse(
            "text/html;q=0.5,application/xml;q=0.5");

        assertEquals(List.of("text/html", "application/xml"), analysed.get(0.5f));
    }

    @Test
    public void missingQualityKeepsHistoricalRelativeOrder() {
        TreeMap<Float, List<String>> analysed = analyse("text/html,application/xml");

        assertEquals(List.of("text/html"), analysed.get(0.5f));
        assertEquals(List.of("application/xml"), analysed.get(1.0f));
    }

    @Test
    public void missingQualityBesideExplicitQuality() {
        TreeMap<Float, List<String>> analysed = analyse(
            "text/html,application/xml;q=0.8");

        assertEquals(List.of("application/xml"), analysed.get(0.8f));
        assertEquals(List.of("text/html"), analysed.get(0.9f));
    }

    @Test
    public void qualityOfOneWithAndWithoutFraction() {
        assertEquals(List.of("application/xml"), analyse("application/xml;q=1").get(1.0f));
        assertEquals(List.of("application/xml"), analyse("application/xml;q=1.0").get(1.0f));
    }

    @Test
    public void explicitZeroQualityKeepsHistoricalPlacement() {
        TreeMap<Float, List<String>> alone = analyse("application/xml;q=0");
        TreeMap<Float, List<String>> withOther = analyse("text/html,application/xml;q=0");

        assertEquals(List.of("application/xml"), alone.get(0.0f));
        assertEquals(List.of("application/xml"), withOther.get(0.0f));
        assertEquals(List.of("text/html"), withOther.get(0.5f));
    }

    @Test
    public void whitespaceAroundQualityIsIgnored() {
        TreeMap<Float, List<String>> before = analyse("application/xml; q=0.5");
        TreeMap<Float, List<String>> inside = analyse("application/xml;q= 0.5");
        TreeMap<Float, List<String>> paddedType = analyse(" application/xml ;q=0.5");

        assertEquals(List.of("application/xml"), before.get(0.5f));
        assertEquals(List.of("application/xml"), inside.get(0.5f));
        assertEquals(List.of("application/xml"), paddedType.get(0.5f));
    }

    @Test
    public void qualityBeforeAnotherParameterKeepsHistoricalTypeString() {
        TreeMap<Float, List<String>> analysed = analyse(
            "application/atom+xml;q=0.7;type=entry");

        assertEquals(List.of("application/atom+xml;q=0.7"), analysed.get(0.7f));
        assertEquals(1, analysed.size());
    }

    @Test
    public void fourComponentsKeepBareTypeAndPositionalQuality() {
        TreeMap<Float, List<String>> analysed = analyse(
            "application/atom+xml;type=feed;charset=utf-8;q=0.2");

        assertEquals(List.of("application/atom+xml"), analysed.firstEntry().getValue());
        assertEquals(Float.valueOf(1.0f), analysed.firstKey());
    }

    @Test
    public void singleMediaParameterWithoutQualityIsKept() {
        TreeMap<Float, List<String>> analysed = analyse(
            "application/atom+xml;type=entry");

        assertEquals(List.of("application/atom+xml;type=entry"),
                     analysed.get(1.0f));
    }

    @Test
    public void malformedQualityDoesNotThrow() {
        TreeMap<Float, List<String>> analysed = analyse(
            "application/atom+xml;q=nope,application/xml;q=0.4");

        assertEquals(List.of("application/xml"), analysed.get(0.4f));
        assertTrue(qualityOf(analysed, "application/atom+xml") > 0.4f);
        assertEquals(List.of("application/atom+xml"),
                     typesAt(analysed, qualityOf(analysed, "application/atom+xml")));
    }

    @Test
    public void malformedQualityBeforeAnotherParameterStaysBare() {
        TreeMap<Float, List<String>> analysed = analyse(
            "application/atom+xml;q=nope;type=entry");

        assertEquals(List.of("application/atom+xml"), analysed.firstEntry().getValue());
        assertEquals(Float.valueOf(1.0f), analysed.firstKey());
    }

    @Test
    public void twoMediaParametersWithoutQualityKeepTheFirst() {
        TreeMap<Float, List<String>> analysed = analyse(
            "application/atom+xml;type=entry;charset=utf-8");

        assertEquals(List.of("application/atom+xml;type=entry"),
                     analysed.get(1.0f));
    }

    @Test
    public void malformedQualityAfterMediaParameterDoesNotThrow() {
        TreeMap<Float, List<String>> analysed = analyse(
            "application/signed-exchange;v=b3;q=nope");

        assertEquals(List.of("application/signed-exchange;v=b3"),
                     analysed.get(1.0f));
    }

    @Test
    public void upperCaseQualityNameStaysAMediaParameter() {
        TreeMap<Float, List<String>> analysed = analyse("application/xml;Q=0.9");

        assertEquals(List.of("application/xml;Q=0.9"), analysed.get(1.0f));
        assertNull(analysed.get(0.9f));
    }

    /**
     * A one-character parameter used to throw StringIndexOutOfBoundsException.
     * A two-character parameter produced an empty slice and NumberFormatException.
     * The real q value is used and the short parameter stays on the type.
     */
    @Test
    public void shortFirstParameterDoesNotThrow() {
        TreeMap<Float, List<String>> oneChar = analyse("application/xml;v;q=0.5");
        TreeMap<Float, List<String>> twoChar = analyse("application/xml;ab;q=0.5");
        TreeMap<Float, List<String>> equalsOnly = analyse("application/xml;=;q=0.5");
        TreeMap<Float, List<String>> twoDigits = analyse("application/xml;12;q=0.5");

        assertEquals(List.of("application/xml;v"), oneChar.get(0.5f));
        assertEquals(List.of("application/xml;ab"), twoChar.get(0.5f));
        assertEquals(List.of("application/xml;="), equalsOnly.get(0.5f));
        assertEquals(List.of("application/xml;12"), twoDigits.get(0.5f));
        assertNull(twoDigits.get(12.0f));
    }

    @Test
    public void blankParameterBeforeQualityIsNotAttached() {
        TreeMap<Float, List<String>> analysed = analyse("application/xml;;q=0.8");

        assertEquals(List.of("application/xml"), analysed.get(0.8f));
    }

    @Test
    public void emptyTwoPartParameterIsKept() {
        TreeMap<Float, List<String>> analysed = analyse("application/xml; ");

        assertEquals(List.of("application/xml;"), analysed.get(1.0f));
    }

    @Test
    public void emptyHeaderDoesNotThrow() {
        TreeMap<Float, List<String>> analysed = analyse("");

        assertEquals(List.of(""), analysed.get(1.0f));
    }

    private TreeMap<Float, List<String>> analyse(String header) {
        return DSpaceSwordAPI.analyseAcceptHeader(header);
    }

    private float qualityOf(TreeMap<Float, List<String>> analysed, String mediaType) {
        for (Map.Entry<Float, List<String>> entry : analysed.entrySet()) {
            if (entry.getValue().contains(mediaType)) {
                return entry.getKey();
            }
        }
        throw new AssertionError("Missing media type " + mediaType);
    }

    private List<String> typesAt(TreeMap<Float, List<String>> analysed, float quality) {
        return analysed.get(quality);
    }
}
