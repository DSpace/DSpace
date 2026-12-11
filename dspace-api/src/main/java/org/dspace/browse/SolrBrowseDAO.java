/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.browse;

import static org.dspace.discovery.SearchUtils.RESOURCE_ID_FIELD;
import static org.dspace.discovery.SearchUtils.RESOURCE_TYPE_FIELD;

import java.io.Serializable;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.apache.solr.client.solrj.util.ClientUtils;
import org.dspace.authorize.factory.AuthorizeServiceFactory;
import org.dspace.authorize.service.AuthorizeService;
import org.dspace.content.DSpaceObject;
import org.dspace.content.Item;
import org.dspace.core.Context;
import org.dspace.discovery.DiscoverQuery;
import org.dspace.discovery.DiscoverQuery.SORT_ORDER;
import org.dspace.discovery.DiscoverResult;
import org.dspace.discovery.DiscoverResult.FacetResult;
import org.dspace.discovery.DiscoverResult.SearchDocument;
import org.dspace.discovery.IndexableObject;
import org.dspace.discovery.SearchService;
import org.dspace.discovery.SearchServiceException;
import org.dspace.discovery.SearchUtils;
import org.dspace.discovery.configuration.DiscoveryConfiguration;
import org.dspace.discovery.indexobject.IndexableItem;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;

/**
 * @author Andrea Bollini (CILEA)
 * @author Adán Román Ruiz at arvo.es (bugfix)
 * @author Panagiotis Koutsourakis (National Documentation Centre) (bugfix)
 * @author Kostas Stamatis (National Documentation Centre) (bugfix)
 */
public class SolrBrowseDAO implements BrowseDAO {
    public SolrBrowseDAO(Context context) {
        this.context = context;
    }

    static private class FacetValueComparator
        implements Comparator, Serializable {
        @Override
        public int compare(Object o1, Object o2) {
            String s1 = "";
            String s2 = "";
            if (o1 instanceof FacetResult && o2 instanceof String) {
                FacetResult c = (FacetResult) o1;
                s1 = c.getSortValue();
                s2 = (String) o2;
            } else if (o2 instanceof FacetResult && o1 instanceof String) {
                FacetResult c = (FacetResult) o2;
                s1 = (String) o1;
                s2 = c.getSortValue();
            }
            // both object are FacetResult so they are already sorted
            return s1.compareTo(s2);
        }
    }

    /**
     * Log4j log
     */
    private static final Logger log = org.apache.logging.log4j.LogManager.getLogger(SolrBrowseDAO.class);

    /**
     * The DSpace context
     */
    private final Context context;

    // SQL query related attributes for this class

    /**
     * table(s) to select from
     */
    private String table = null;

    /**
     * field to look for focus value in
     */
    private String focusField = null;

    /**
     * value to start browse from in focus field
     */
    private String focusValue = null;

    private String startsWith = null;

    private String dateStartsWith = null;

    /**
     * field to look for value in
     */
    private String valueField = null;

    /**
     * value to restrict browse to (e.g. author name)
     */
    private String value = null;

    private String authority = null;

    /**
     * exact or partial matching of the value
     */
    private boolean valuePartial = false;

    /**
     * the table that defines the mapping for the relevant container
     */
    private String containerTable = null;

    /**
     * the name of the field which contains the container id (e.g.
     * collection_id)
     */
    private String containerIDField = null;

    /**
     * the container we are constraining to
     */
    private DSpaceObject container = null;

    /**
     * the column that we are sorting results by
     */
    private String orderField = null;

    /**
     * whether to sort results ascending or descending
     */
    private boolean ascending = true;

    /**
     * the limit of number of results to return
     */
    private int limit = -1;

    /**
     * the offset of the start point
     */
    private int offset = 0;

    /**
     * whether to use the equals comparator in value comparisons
     */
    private boolean equalsComparator = true;

    /**
     * whether this is a distinct browse or not
     */
    private boolean distinct = false;

    private String facetField;

    protected AuthorizeService authorizeService = AuthorizeServiceFactory.getInstance().getAuthorizeService();

    protected ConfigurationService configurationService =
        DSpaceServicesFactory.getInstance().getConfigurationService();

    // administrative attributes for this class


    SearchService searcher = DSpaceServicesFactory.getInstance().getServiceManager().getServiceByName(
        SearchService.class.getName(), SearchService.class);

    private DiscoverResult sResponse = null;

    private boolean showFrequencies;

    private DiscoverResult getSolrResponse() throws BrowseException {
        if (sResponse == null) {
            DiscoverQuery query = new DiscoverQuery();
            addLocationScopeFilter(query);
            addExtraFilter(query);
            addDefaultFilterQueries(query);
            if (distinct) {
                // We use a json.facet query for metadata browsing because it allows us to limit the results
                // while obtaining the total number of facet values with numBuckets:true and sort in reverse order
                // Example of json.facet query:
                // {"<fieldName>": {"type":"terms","field": "<fieldName>_filter", "limit":0, "offset":0,
                // "sort":"index desc", "numBuckets":true, "prefix":"<startsWith>"}}
                ObjectNode jsonFacet = JsonNodeFactory.instance.objectNode();
                ObjectNode entriesFacet = JsonNodeFactory.instance.objectNode();
                entriesFacet.put("type", "terms");
                entriesFacet.put("field", facetField + "_filter");
                entriesFacet.put("limit", limit);
                entriesFacet.put("offset", offset);
                entriesFacet.put("numBuckets", true);
                if (ascending) {
                    entriesFacet.put("sort", "index");
                } else {
                    entriesFacet.put("sort", "index desc");
                }
                if (StringUtils.isNotBlank(startsWith)) {
                    // Add the prefix to the json facet query
                    entriesFacet.put("prefix", startsWith);
                }
                jsonFacet.set(facetField, entriesFacet);
                query.setMaxResults(0);
                query.addProperty("json.facet", jsonFacet.toString());
            } else {
                query.setMaxResults(limit/* > 0 ? limit : 20*/);
                if (offset > 0) {
                    query.setStart(offset);
                }

                // caution check first authority, value is always present!
                if (authority != null) {
                    query.addFilterQueries("{!field f=" + facetField + "_authority_filter}"
                                               + authority);
                } else if (value != null && !valuePartial) {
                    query.addFilterQueries("{!field f=" + facetField + "_value_filter}" + value);
                } else if (valuePartial) {
                    query.addFilterQueries("{!field f=" + facetField + "_partial}" + value);
                }

                if (StringUtils.isNotBlank(startsWith) && orderField != null) {
                    query.addFilterQueries(
                        "bi_" + orderField + "_sort:" + ClientUtils.escapeQueryChars(startsWith) + "*");
                }
                if (StringUtils.isNotBlank(dateStartsWith)) {
                    if (!ascending) {
                        String raw = dateStartsWith.trim();
                        String upperBound;
                        if (raw.length() == 4) {              // YYYY
                            upperBound = raw + "-12-31";
                        } else if (raw.length() == 7) {       // YYYY-MM
                            YearMonth ym = YearMonth.parse(raw);
                            upperBound = ym.atEndOfMonth().toString();
                        } else {                              // YYYY-MM-DD
                            upperBound = raw;
                        }
                        // escape the user-supplied bound so it cannot close the quoted range and add query syntax
                        query.addFilterQueries("bi_" + orderField + "_sort" + ": [* TO \""
                            + ClientUtils.escapeQueryChars(upperBound) + "\"]");
                    } else {
                        query.addFilterQueries("bi_" + orderField + "_sort" + ": [\""
                            + ClientUtils.escapeQueryChars(dateStartsWith) + "\" TO *]");
                    }
                }
                if (StringUtils.isNotBlank(startsWith) && StringUtils.isNotBlank(dateStartsWith)) {
                    log.warn(String.format("dateStartsWith %s and startsWith %s both given, only one should " +
                            "be given since different type of sort filterquery applied depending on which is not blank",
                            dateStartsWith, startsWith));
                }
                // filter on item to be sure to don't include any other object
                // indexed in the Discovery Search core
                query.addFilterQueries("search.resourcetype:" + IndexableItem.TYPE);
                if (orderField != null) {
                    query.setSortField("bi_" + orderField + "_sort",
                                       ascending ? SORT_ORDER.asc : SORT_ORDER.desc);
                }
            }
            try {
                sResponse = searcher.search(context, query);
            } catch (SearchServiceException e) {
                throw new BrowseException(e);
            }
        }
        return sResponse;
    }

    private void addExtraFilter(DiscoverQuery query) {
        String filter = configurationService.getProperty("browse.solr." + facetField + ".filter");
        if (StringUtils.isNotBlank(filter)) {
            query.addFilterQueries(filter);
        }
    }

    private void addLocationScopeFilter(DiscoverQuery query) {
        if (container != null) {
            if (containerIDField.startsWith("collection")) {
                query.addFilterQueries("location.coll:" + container.getID());
            } else if (containerIDField.startsWith("community")) {
                query.addFilterQueries("location.comm:" + container.getID());
            }
        }
    }

    private void addDefaultFilterQueries(DiscoverQuery query) {
        DiscoveryConfiguration discoveryConfiguration = SearchUtils.getDiscoveryConfiguration(context, container);
        discoveryConfiguration.getDefaultFilterQueries().forEach(query::addFilterQueries);
    }

    @Override
    public int doCountQuery() throws BrowseException {
        DiscoverResult resp = getSolrResponse();
        int count = 0;
        if (distinct) {
            count = (int) resp.getTotalEntries();
        } else {
            // we need to cast to int to respect the BrowseDAO contract...
            count = (int) resp.getTotalSearchResults();
            // FIXME null the response cache
            // the BrowseEngine send fake argument to the BrowseDAO for the
            // count...
            sResponse = null;
        }
        return count;
    }

    @Override
    public List doValueQuery() throws BrowseException {
        DiscoverResult resp = getSolrResponse();
        List<FacetResult> facet = resp.getFacetResult(facetField);
        int count = doCountQuery();
        int max = facet.size();
        List<String[]> result = new ArrayList<>();

        for (int i = 0; i < max && i < count; i++) {
            FacetResult c = facet.get(i);
            String freq = showFrequencies ? String.valueOf(c.getCount())
                : "";
            result.add(new String[] {c.getDisplayedValue(),
                c.getAuthorityKey(), freq});
        }

        return result;
    }

    @Override
    public List<Item> doQuery() throws BrowseException {
        DiscoverResult resp = getSolrResponse();

        List<Item> bitems = new ArrayList<>();
        for (IndexableObject solrDoc : resp.getIndexableObjects()) {
            // FIXME introduce project, don't retrieve Item immediately when
            // processing the query...
            Item item = ((IndexableItem) solrDoc).getIndexedObject();
            bitems.add(item);
        }
        return bitems;
    }

    @Override
    public String doMaxQuery(String column, String table, int itemID)
        throws BrowseException {
        DiscoverQuery query = new DiscoverQuery();
        query.setQuery("*:*");
        query.addFilterQueries(
                RESOURCE_ID_FIELD + ":" + itemID,
                RESOURCE_TYPE_FIELD + ":" + IndexableItem.TYPE);
        query.setMaxResults(1);
        DiscoverResult resp = null;
        try {
            resp = searcher.search(context, query);
        } catch (SearchServiceException e) {
            throw new BrowseException(e);
        }
        if (resp.getTotalSearchResults() > 0) {
            SearchDocument doc = resp.getSearchDocument(
                resp.getIndexableObjects().get(0)).get(0);
            return (String) doc.getSearchFieldValues(column).get(0);
        }
        return null;
    }

    @Override
    public int doOffsetQuery(String column, String value, boolean isAscending)
        throws BrowseException {
        DiscoverQuery query = new DiscoverQuery();
        addLocationScopeFilter(query);
        addExtraFilter(query);
        addDefaultFilterQueries(query);
        query.setMaxResults(0);
        query.addFilterQueries("search.resourcetype:" + IndexableItem.TYPE);

        // We need to take into account the fact that we may be in a subset of the items
        if (authority != null) {
            query.addFilterQueries("{!field f=" + facetField + "_authority_filter}"
                                       + authority);
        } else if (this.value != null && !valuePartial) {
            query.addFilterQueries("{!field f=" + facetField + "_value_filter}" + this.value);
        } else if (valuePartial) {
            query.addFilterQueries("{!field f=" + facetField + "_partial}" + this.value);
        }

        if (isAscending) {
            query.setQuery("bi_" + column + "_sort" + ":[* TO \"" + value + "\"}");
        } else {
            query.setQuery("bi_" + column + "_sort" + ":{\"" + value + "\" TO *]");
            query.addFilterQueries("-(bi_" + column + "_sort" + ":" + value + "*)");
        }
        DiscoverResult resp = null;
        try {
            resp = searcher.search(context, query);
        } catch (SearchServiceException e) {
            throw new BrowseException(e);
        }
        return (int) resp.getTotalSearchResults();
    }

    @Override
    public int doDistinctOffsetQuery(String column, String value,
                                     boolean isAscending) throws BrowseException {
        DiscoverResult resp = getSolrResponse();
        List<FacetResult> facets = resp.getFacetResult(facetField);
        Comparator comparator = new SolrBrowseDAO.FacetValueComparator();
        Collections.sort(facets, comparator);
        int x = Collections.binarySearch(facets, value, comparator);
        int ascValue = (x >= 0) ? x : -(x + 1);
        if (isAscending) {
            return ascValue;
        } else {
            return doCountQuery() - ascValue;
        }
    }

    @Override
    public boolean isEnableBrowseFrequencies() {
        return showFrequencies;
    }

    @Override
    public void setEnableBrowseFrequencies(boolean enableBrowseFrequencies) {
        showFrequencies = enableBrowseFrequencies;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#getContainerID()
     */
    @Override
    public DSpaceObject getContainer() {
        return container;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#getContainerIDField()
     */
    @Override
    public String getContainerIDField() {
        return containerIDField;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#getContainerTable()
     */
    @Override
    public String getContainerTable() {
        return containerTable;
    }

    // FIXME is this in use?
    @Override
    public String[] getCountValues() {
        return null;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#getFocusField()
     */
    @Override
    public String getJumpToField() {
        return focusField;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#getFocusValue()
     */
    @Override
    public String getJumpToValue() {
        return focusValue;
    }

    @Override
    public void setStartsWith(String startsWith) {
        this.startsWith = startsWith;
    }

    @Override
    public String getStartsWith() {
        return startsWith;
    }

     /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#getLimit()
     */
    @Override
    public int getLimit() {
        return limit;
    }

    @Override
    public void setDateStartsWith(String dateStartsWith) {
        this.dateStartsWith = dateStartsWith;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#getOffset()
     */
    @Override
    public int getOffset() {
        return offset;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#getOrderField()
     */
    @Override
    public String getOrderField() {
        return orderField;
    }

    // is this in use?
    @Override
    public String[] getSelectValues() {
        return null;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#getTable()
     */
    @Override
    public String getTable() {
        return table;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#getValue()
     */
    @Override
    public String getFilterValue() {
        return value;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#getValueField()
     */
    @Override
    public String getFilterValueField() {
        return valueField;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#isAscending()
     */
    @Override
    public boolean isAscending() {
        return ascending;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#isDistinct()
     */
    @Override
    public boolean isDistinct() {
        return this.distinct;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setAscending(boolean)
     */
    @Override
    public void setAscending(boolean ascending) {
        this.ascending = ascending;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setContainerID(int)
     */
    @Override
    public void setContainer(DSpaceObject container) {
        this.container = container;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setContainerIDField(java.lang.String)
     */
    @Override
    public void setContainerIDField(String containerIDField) {
        this.containerIDField = containerIDField;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setContainerTable(java.lang.String)
     */
    @Override
    public void setContainerTable(String containerTable) {
        this.containerTable = containerTable;

    }

    // is this in use?
    @Override
    public void setCountValues(String[] fields) {
        // this.countValues = fields;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setDistinct(boolean)
     */
    @Override
    public void setDistinct(boolean bool) {
        this.distinct = bool;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setEqualsComparator(boolean)
     */
    @Override
    public void setEqualsComparator(boolean equalsComparator) {
        this.equalsComparator = equalsComparator;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setFocusField(java.lang.String)
     */
    @Override
    public void setJumpToField(String focusField) {
        this.focusField = focusField;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setFocusValue(java.lang.String)
     */
    @Override
    public void setJumpToValue(String focusValue) {
        this.focusValue = focusValue;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setLimit(int)
     */
    @Override
    public void setLimit(int limit) {
        this.limit = limit;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setOffset(int)
     */
    @Override
    public void setOffset(int offset) {
        this.offset = offset;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setOrderField(java.lang.String)
     */
    @Override
    public void setOrderField(String orderField) {
        this.orderField = orderField;

    }

    // is this in use?
    @Override
    public void setSelectValues(String[] selectValues) {
        // this.selectValues = selectValues;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setTable(java.lang.String)
     */
    @Override
    public void setTable(String table) {
        facetField = table;
    }

    @Override
    public void setFilterMappingTables(String tableDis, String tableMap) {
        if (tableDis != null) {
            this.facetField = tableDis;
        }
        // this.fields = tableDis;
        // this.tableMap = tableMap;
    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setValue(java.lang.String)
     */
    @Override
    public void setFilterValue(String value) {
        this.value = value;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setFilterValuePartial(boolean)
     */
    @Override
    public void setFilterValuePartial(boolean part) {
        this.valuePartial = part;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#setValueField(java.lang.String)
     */
    @Override
    public void setFilterValueField(String valueField) {
        this.valueField = valueField;

    }

    /*
     * (non-Javadoc)
     *
     * @see org.dspace.browse.BrowseDAO#useEqualsComparator()
     */
    @Override
    public boolean useEqualsComparator() {
        return equalsComparator;
    }

    @Override
    public String getAuthorityValue() {
        return authority;
    }

    @Override
    public void setAuthorityValue(String value) {
        this.authority = value;
    }
}
