/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.discovery;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Tests for {@link SolrServiceImpl#isRangeQuery(String)}, which decides whether a filter value is
 * passed to Solr unescaped.
 *
 * @author Bram Luyten (bram at atmire.com)
 */
public class SolrServiceRangeQueryTest {

    @Test
    public void acceptsRangeQueries() {
        assertTrue(SolrServiceImpl.isRangeQuery("[2000 TO 2010]"));
        assertTrue(SolrServiceImpl.isRangeQuery("[* TO *]"));
        assertTrue(SolrServiceImpl.isRangeQuery("[2000-01-01T00:00:00Z TO NOW]"));
    }

    @Test
    public void rejectsValuesThatAreNotRangeQueries() {
        assertFalse(SolrServiceImpl.isRangeQuery(""));
        assertFalse(SolrServiceImpl.isRangeQuery("[]"));
        assertFalse(SolrServiceImpl.isRangeQuery("2000 TO 2010"));
        assertFalse(SolrServiceImpl.isRangeQuery("[2000 TO 2010"));
        assertFalse(SolrServiceImpl.isRangeQuery("2000 TO 2010]"));
    }

    /**
     * Only a single range with two non-empty bounds is passed through unescaped. A value that just
     * looks like a range - no separator, an empty bound, or more than one " TO " - is treated as an
     * ordinary value and escaped.
     */
    @Test
    public void rejectsValuesThatOnlyLookLikeASingleRange() {
        assertFalse(SolrServiceImpl.isRangeQuery("[TO]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[2000 TO ]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[ TO 2010]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[a TO b] OR [c TO d]"));
    }

    /**
     * A bound may not carry characters that the standard parser would treat as query syntax, nor a
     * backslash: the parser decodes backslash and "\\uXXXX" escapes, so an escaped bound could
     * otherwise be decoded back into syntax after this check.
     */
    @Test
    public void rejectsBoundsCarryingQuerySyntaxOrEscapes() {
        assertFalse(SolrServiceImpl.isRangeQuery("[a TO b{!join}]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[a TO \\u005d]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[a TO b\"c]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[a[ TO b]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[a TO b]c]"));
    }

    /**
     * "TO" is matched case sensitively, as it was by the pattern this replaced.
     */
    @Test
    public void rejectsLowerCaseTo() {
        assertFalse(SolrServiceImpl.isRangeQuery("[2000 to 2010]"));
    }

    /**
     * "." never matched a line terminator, so a value containing one was escaped rather than
     * passed through as a range. That is preserved: loosening it would let a value skip escaping
     * that did not skip it before. A terminator is rejected both around the separator and inside a
     * bound, including U+0085 (NEXT LINE), which {@link Character#isWhitespace(char)} does not treat
     * as whitespace.
     */
    @Test
    public void rejectsValuesContainingALineTerminator() {
        assertFalse(SolrServiceImpl.isRangeQuery("[2000 \nTO 2010]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[2000 \rTO 2010]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[2000 " + (char) 0x0085 + "TO 2010]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[2000 " + (char) 0x2028 + "TO 2010]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[2000 " + (char) 0x2029 + "TO 2010]"));
        // the terminator inside a bound must be rejected too
        assertFalse(SolrServiceImpl.isRangeQuery("[2000 TO 20" + (char) 0x0085 + "10]"));
        assertFalse(SolrServiceImpl.isRangeQuery("[2000 TO 20" + (char) 0x2028 + "10]"));
    }

    /**
     * A value that opens a range and never closes it has to be rejected promptly. The pattern
     * used previously needed time quadratic in the length of the value, where the checks that
     * replaced it are linear. The bound is therefore a very wide margin and is not sensitive to
     * a slow CI machine.
     */
    @Test(timeout = 5000)
    public void rejectsUnclosedRangeWithoutBacktracking() {
        assertFalse(SolrServiceImpl.isRangeQuery("[" + "TO".repeat(60000) + "X"));
    }
}
