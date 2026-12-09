/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.discovery;

import static org.junit.Assert.assertThrows;

import org.apache.solr.client.solrj.util.ClientUtils;
import org.junit.Test;

/**
 * Tests for {@link SolrServiceImpl#rejectSolrLocalParameters(String)}, which keeps a search query to the
 * standard query syntax.
 */
public class SolrServiceLocalParametersTest {

    @Test
    public void rejectsLocalParametersAndMagicFields() {
        assertRejected("{!lucene}*:*");
        assertRejected("test AND { !join from=a to=b}c");
        assertRejected("_query_:\"x\"");
        assertRejected("_VAL_ :x");
        assertRejected("_query_　:x");
        assertRejected("_query_ /* comment */:x");
        assertRejected("title_query_:x");
        assertRejected("_query_\t:x");
        assertRejected("_query_\n:x");
        assertRejected("_val_ /* a /* nested */ b */ :x");
        assertRejected("title:a AND _query_:\"\\{\\!join from=a to=b\\}c\"");
    }

    /**
     * The parser decodes escapes in a field name, so an escaped magic field name is still a magic field.
     */
    @Test
    public void rejectsEscapedMagicFieldNames() {
        assertRejected("\\_query\\_:x");
        assertRejected("\\u005Fquery_:x");
        assertRejected("_qu\\ery_:x");
        assertRejected("\\u005fval\\u005F:x");
        assertRejected("\\u005Fquery\\u005F /* c */:x");
    }

    /**
     * An escaped query character is literal text to the parser, so input that is already escaped (as the
     * autocomplete and duplicate detection lookups do) is accepted.
     */
    @Test
    public void acceptsEscapedQueryCharacters() {
        SolrServiceImpl.rejectSolrLocalParameters(ClientUtils.escapeQueryChars("{!x"));
        SolrServiceImpl.rejectSolrLocalParameters("(\\{\\!x OR dc.title_sort:*\\{\\!x*)");
        SolrServiceImpl.rejectSolrLocalParameters(ClientUtils.escapeQueryChars("_val_:x"));
        SolrServiceImpl.rejectSolrLocalParameters(ClientUtils.escapeQueryChars("_query_ /* c */:x"));
        SolrServiceImpl.rejectSolrLocalParameters("\\u007B!x");
        SolrServiceImpl.rejectSolrLocalParameters("_query_\\u003Ax");
        SolrServiceImpl.rejectSolrLocalParameters("_query_\\ :x");
        // an escaped backslash is a literal character of the field name, which is then not a magic field
        SolrServiceImpl.rejectSolrLocalParameters("_query\\\\_:x");
        SolrServiceImpl.rejectSolrLocalParameters("{\\!x");
    }

    @Test
    public void acceptsOrdinaryQueries() {
        SolrServiceImpl.rejectSolrLocalParameters(null);
        SolrServiceImpl.rejectSolrLocalParameters("cross_val_score");
        SolrServiceImpl.rejectSolrLocalParameters("title:test AND {a TO b}");
        SolrServiceImpl.rejectSolrLocalParameters("\\uZZZZ");
        SolrServiceImpl.rejectSolrLocalParameters("trailing\\");
    }

    private static void assertRejected(String query) {
        assertThrows(query, IllegalArgumentException.class, () -> SolrServiceImpl.rejectSolrLocalParameters(query));
    }
}
