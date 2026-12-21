/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout.service.impl;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.dspace.app.metrics.CrisMetrics;
import org.dspace.authorize.AuthorizeException;
import org.dspace.authorize.service.AuthorizeService;
import org.dspace.content.Bitstream;
import org.dspace.content.Item;
import org.dspace.content.MetadataField;
import org.dspace.content.MetadataFieldName;
import org.dspace.content.MetadataSchema;
import org.dspace.content.MetadataValue;
import org.dspace.content.service.BitstreamService;
import org.dspace.content.service.ItemService;
import org.dspace.core.Constants;
import org.dspace.core.Context;
import org.dspace.discovery.configuration.DiscoveryConfigurationUtilsService;
import org.dspace.eperson.EPerson;
import org.dspace.layout.DynamicLayoutBox;
import org.dspace.layout.DynamicLayoutBoxTypes;
import org.dspace.layout.DynamicLayoutFieldBitstream;
import org.dspace.layout.DynamicLayoutFieldMetadata;
import org.dspace.layout.DynamicLayoutMetric2Box;
import org.dspace.layout.dao.DynamicLayoutBoxDAO;
import org.dspace.layout.service.DynamicLayoutBoxAccessService;
import org.dspace.metrics.CrisItemMetricsService;
import org.dspace.metrics.embeddable.model.EmbeddableCrisMetrics;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

/**
 * Unit tests for DynamicLayoutBoxServiceImpl: hasContent, hasAccess and the admin checks on create, update and delete.
 *
 * @author Corrado Lombardi (corrado.lombardi at 4science.it)
 */

@RunWith(MockitoJUnitRunner.Silent.class)
public class DynamicLayoutBoxServiceImplTest {

    @InjectMocks
    private DynamicLayoutBoxServiceImpl dynamicLayoutBoxService;

    @Mock
    private Context context;

    @Mock
    private AuthorizeService authorizeService;

    @Mock
    private CrisItemMetricsService crisItemMetricsService;

    @Mock
    private DiscoveryConfigurationUtilsService searchConfigurationUtilsService;

    @Mock
    private ItemService itemService;

    @Mock
    private BitstreamService bitstreamService;

    @Mock
    private DynamicLayoutBoxAccessService dynamicLayoutBoxAccessService;

    @Mock
    private DynamicLayoutBoxDAO dao;

    @Test
    public void testHasContentWithMetadataBox() {

        MetadataField titleField = metadataField("dc", "title", null);
        MetadataField authorField = metadataField("dc", "contributor", "author");

        DynamicLayoutBox box = dynamicLayoutMetadataBox("Main Box", authorField, titleField);
        Item item = item(metadataValue(titleField, "John Smith"));

        assertThat(dynamicLayoutBoxService.hasContent(context, box, item), is(true));
    }

    @Test
    public void testRelationBoxHasContent() {

        DynamicLayoutBox box = dynamicLayoutBox("authors", DynamicLayoutBoxTypes.RELATION.name());
        Item item = item();

        when(searchConfigurationUtilsService.countByRelation(context, item, "authors")).thenReturn(2L);
        assertThat(dynamicLayoutBoxService.hasContent(context, box, item), is(true));
    }

    @Test
    public void testRelationBoxHasNoContent() {

        DynamicLayoutBox box = dynamicLayoutBox("authors", DynamicLayoutBoxTypes.RELATION.name());
        Item item = item();

        when(searchConfigurationUtilsService.countByRelation(context, item, "authors")).thenReturn(0L);
        assertThat(dynamicLayoutBoxService.hasContent(context, box, item), is(false));
    }

    @Test
    public void testHasContentWithBoxWithoutType() {

        MetadataField titleField = metadataField("dc", "title", null);

        DynamicLayoutBox box = dynamicLayoutBox("Main Box", null, titleField);
        Item item = item(metadataValue(titleField, "John Smith"));

        assertThat(dynamicLayoutBoxService.hasContent(context, box, item), is(true));
    }

    @Test
    public void testHasContentWithItemWithoutMetadata() {

        MetadataField titleField = metadataField("dc", "title", null);
        MetadataField authorField = metadataField("dc", "contributor", "author");

        DynamicLayoutBox box = dynamicLayoutMetadataBox("Main Box", titleField, authorField);
        Item item = item();

        assertThat(dynamicLayoutBoxService.hasContent(context, box, item), is(false));
    }

    @Test
    public void testHasContentWithEmptyMetadataBox() {

        MetadataField titleField = metadataField("dc", "title", null);

        DynamicLayoutBox box = dynamicLayoutMetadataBox("Main Box");
        Item item = item(metadataValue(titleField, "John Smith"));

        assertThat(dynamicLayoutBoxService.hasContent(context, box, item), is(false));
    }

    @Test
    public void testHasContentWithBoxWithBitstream() throws SQLException {

        MetadataField titleField = metadataField("dc", "title", null);
        MetadataField typeField = metadataField("dc", "type", null);

        Item item = item();

        Bitstream bitstream = mock(Bitstream.class);

        DynamicLayoutFieldBitstream fieldBitstream = new DynamicLayoutFieldBitstream();
        fieldBitstream.setBundle("ORIGINAL");
        fieldBitstream.setMetadataValue("thumbnail");
        fieldBitstream.setMetadataField(typeField);

        DynamicLayoutBox box = new DynamicLayoutBox();
        box.addLayoutField(metadataLayoutField(titleField));
        box.addLayoutField(fieldBitstream);
        box.setShortname("Main Box");
        box.setType("METADATA");

        when(bitstreamService.findShowableByItem(context, item.getID(), "ORIGINAL", Map.of("dc.type", "thumbnail")))
            .thenReturn(List.of(bitstream));

        assertThat(dynamicLayoutBoxService.hasContent(context, box, item), is(true));

        verify(bitstreamService).findShowableByItem(context, item.getID(), "ORIGINAL", Map.of("dc.type", "thumbnail"));

    }

    @Test
    public void testHasNoContentWithBoxWithBitstream() throws SQLException {

        MetadataField titleField = metadataField("dc", "title", null);
        MetadataField typeField = metadataField("dc", "type", null);

        Item item = item();

        DynamicLayoutFieldBitstream fieldBitstream = new DynamicLayoutFieldBitstream();
        fieldBitstream.setBundle("ORIGINAL");
        fieldBitstream.setMetadataValue("thumbnail");
        fieldBitstream.setMetadataField(typeField);

        DynamicLayoutBox box = new DynamicLayoutBox();
        box.addLayoutField(metadataLayoutField(titleField));
        box.addLayoutField(fieldBitstream);
        box.setShortname("Main Box");
        box.setType("METADATA");

        when(bitstreamService.findShowableByItem(context, item.getID(), "ORIGINAL", Map.of("dc.type", "thumbnail")))
            .thenReturn(List.of());

        assertThat(dynamicLayoutBoxService.hasContent(context, box, item), is(false));

        verify(bitstreamService).findShowableByItem(context, item.getID(), "ORIGINAL", Map.of("dc.type", "thumbnail"));

    }

    @Test
    public void testHasContentWithBoxWithBitstreamWithBlankMetadataValue() throws SQLException {

        MetadataField titleField = metadataField("dc", "title", null);
        MetadataField typeField = metadataField("dc", "type", null);

        Item item = item();

        Bitstream bitstream = mock(Bitstream.class);

        DynamicLayoutFieldBitstream fieldBitstream = new DynamicLayoutFieldBitstream();
        fieldBitstream.setBundle("ORIGINAL");
        fieldBitstream.setMetadataField(typeField);
        fieldBitstream.setMetadataValue(null);

        DynamicLayoutBox box = new DynamicLayoutBox();
        box.addLayoutField(metadataLayoutField(titleField));
        box.addLayoutField(fieldBitstream);
        box.setShortname("Main Box");
        box.setType("METADATA");

        when(bitstreamService.findShowableByItem(context, item.getID(), "ORIGINAL", Map.of()))
                .thenReturn(List.of(bitstream));

        assertThat(dynamicLayoutBoxService.hasContent(context, box, item), is(true));

        verify(bitstreamService).findShowableByItem(context, item.getID(), "ORIGINAL", Map.of());

    }

    @Test
    public void testHasMetricsBoxContent() throws SQLException {

        when(authorizeService.authorizeActionBoolean(eq(context), any(), eq(Constants.READ))).thenReturn(true);

        // should return false when the box has no metrics associated
        DynamicLayoutBox boxWithoutMetrics = dynamicLayoutMetricBox();
        assertFalse(dynamicLayoutBoxService.hasContent(context, boxWithoutMetrics, item()));

        // should return true when the box has at least one embeddable associated (stored mocked to empty)
        DynamicLayoutBox boxMetric1 = dynamicLayoutMetricBox("metric1");
        storedCrisMetrics();
        embeddableCrisMetrics("metric1");
        assertTrue(dynamicLayoutBoxService.hasContent(context, boxMetric1, item()));

        // should return true when the box has at least one stored associated (embeded mocked to empty)
        storedCrisMetrics("metric1");
        embeddableCrisMetrics();
        assertTrue(dynamicLayoutBoxService.hasContent(context, boxMetric1, item()));

        // shuld return false when the box has embedded but not associated (stored mocked to empty)
        storedCrisMetrics();
        embeddableCrisMetrics("metric2");
        assertFalse(dynamicLayoutBoxService.hasContent(context, boxMetric1, item()));

        // shuld return false when the box has stored but not associated (embedded mocked to empty)
        storedCrisMetrics("metric2");
        embeddableCrisMetrics();
        assertFalse(dynamicLayoutBoxService.hasContent(context, boxMetric1, item()));

    }

    @Test
    public void testHasMetricsBoxContentNotAuthorized() throws SQLException {

        // should return false if there is content but context has not an authenticated user
        when(authorizeService.authorizeActionBoolean(eq(context), any(), eq(Constants.READ))).thenReturn(false);
        DynamicLayoutBox boxMetric1 = dynamicLayoutMetricBox("metric1");
        storedCrisMetrics();
        embeddableCrisMetrics("metric1");

        assertFalse(dynamicLayoutBoxService.hasContent(context, boxMetric1, item()));
    }

    @Test
    public void testIiifBoxHasContentWithMetadataTrue() {
        Item item = item();

        when(itemService.getMetadataFirstValue(item, new MetadataFieldName("dspace", "iiif", "enabled"),
        Item.ANY)).thenReturn("true");

        DynamicLayoutBox box = dynamicLayoutBox("Box", "IIIFVIEWER");

        assertTrue(dynamicLayoutBoxService.hasContent(context, box, item));
    }

    @Test
    public void testIiifBoxHasNoContentWithMetadataFalse() {
        Item item = item();

        when(itemService.getMetadataFirstValue(item, new MetadataFieldName("dspace", "iiif", "enabled"),
        Item.ANY)).thenReturn("false");

        DynamicLayoutBox box = dynamicLayoutBox("Box", "IIIFVIEWER");

        assertFalse(dynamicLayoutBoxService.hasContent(context, box, item));
    }

    @Test
    public void testIiifBoxHasNoContentWithMetadataUndefined() {
        Item item = item();

        DynamicLayoutBox box = dynamicLayoutBox("Box", "IIIFVIEWER");

        assertFalse(dynamicLayoutBoxService.hasContent(context, box, item));
    }

    @Test
    public void testSingleMetadataboxBitstreamWithoutField() throws SQLException {

        DynamicLayoutBox singleBitstreamBox = new DynamicLayoutBox();
        singleBitstreamBox.setShortname("File");
        singleBitstreamBox.setType(null);

        Item item = item();
        Bitstream bitstream = mock(Bitstream.class);

        DynamicLayoutFieldBitstream fieldBitstream = new DynamicLayoutFieldBitstream();
        fieldBitstream.setBundle("ORIGINAL");
        fieldBitstream.setMetadataValue(null);
        fieldBitstream.setMetadataField(null);
        fieldBitstream.setRendering("attachment");

        singleBitstreamBox.addLayoutField(fieldBitstream);

        when(bitstreamService.findShowableByItem(context, item.getID(), "ORIGINAL", Map.of()))
                .thenReturn(List.of(bitstream));

        assertThat(dynamicLayoutBoxService.hasContent(context, singleBitstreamBox, item), is(true));

    }

    @Test
    public void hasAccessDelegatesToTheBoxAccessService() {
        EPerson user = mock(EPerson.class);
        Item item = item();
        DynamicLayoutBox box = dynamicLayoutMetadataBox("Main Box");

        when(context.getCurrentUser()).thenReturn(user);
        when(dynamicLayoutBoxAccessService.hasAccess(context, user, box, item)).thenReturn(false);
        assertFalse(dynamicLayoutBoxService.hasAccess(context, box, item));

        when(dynamicLayoutBoxAccessService.hasAccess(context, user, box, item)).thenReturn(true);
        assertTrue(dynamicLayoutBoxService.hasAccess(context, box, item));
    }

    @Test(expected = AuthorizeException.class)
    public void createIsForbiddenToNonAdministrators() throws Exception {
        when(authorizeService.isAdmin(context)).thenReturn(false);

        dynamicLayoutBoxService.create(context, new DynamicLayoutBox());
    }

    @Test(expected = AuthorizeException.class)
    public void updateIsForbiddenToNonAdministrators() throws Exception {
        when(authorizeService.isAdmin(context)).thenReturn(false);

        dynamicLayoutBoxService.update(context, new DynamicLayoutBox());
    }

    @Test
    public void deleteIsForbiddenToNonAdministrators() throws Exception {
        DynamicLayoutBox box = new DynamicLayoutBox();
        when(authorizeService.isAdmin(context)).thenReturn(false);

        try {
            dynamicLayoutBoxService.delete(context, box);
            fail("A non administrator must not delete a box");
        } catch (AuthorizeException e) {
            verify(dao, never()).delete(context, box);
        }
    }

    @Test
    public void administratorsCanDeleteBoxes() throws Exception {
        DynamicLayoutBox box = new DynamicLayoutBox();
        when(authorizeService.isAdmin(context)).thenReturn(true);

        dynamicLayoutBoxService.delete(context, box);

        verify(dao).delete(context, box);
    }

    private DynamicLayoutBox dynamicLayoutMetadataBox(String shortname, MetadataField... metadataFields) {
        return dynamicLayoutBox(shortname, DynamicLayoutBoxTypes.METADATA.name(), metadataFields);
    }

    private DynamicLayoutBox dynamicLayoutBox(String shortname, String boxType, MetadataField... metadataFields) {
        DynamicLayoutBox box = new DynamicLayoutBox();
        for (MetadataField metadataField : metadataFields) {
            box.addLayoutField(metadataLayoutField(metadataField));
        }
        box.setShortname(shortname);
        box.setType(boxType);
        return box;
    }

    private Item item(MetadataValue... metadataValues) {
        Item item = mock(Item.class);
        when(item.getMetadata()).thenReturn(List.of(metadataValues));
        when(item.getID()).thenReturn(UUID.randomUUID());
        return item;
    }

    private MetadataField metadataField(String schema, String element, String qualifier) {
        MetadataField metadataField = mock(MetadataField.class);
        when(metadataField.getElement()).thenReturn(element);
        when(metadataField.getQualifier()).thenReturn(qualifier);

        MetadataSchema metadataSchema = mock(MetadataSchema.class);
        when(metadataSchema.getName()).thenReturn(schema);
        when(metadataField.getMetadataSchema()).thenReturn(metadataSchema);
        if (qualifier == null) {
            when(metadataField.toString('.')).thenReturn(schema + "." + element);
        } else {
            when(metadataField.toString('.')).thenReturn(schema + "." + element + "." + qualifier);
        }

        return metadataField;
    }

    private MetadataValue metadataValue(MetadataField field, String value) {
        return metadataValue(field, value, null);
    }

    private MetadataValue metadataValue(MetadataField field, String value, String authority) {
        MetadataValue metadataValue = mock(MetadataValue.class);
        when(metadataValue.getMetadataField()).thenReturn(field);
        when(metadataValue.getValue()).thenReturn(value);
        when(metadataValue.getAuthority()).thenReturn(authority);
        return metadataValue;
    }

    private DynamicLayoutFieldMetadata metadataLayoutField(MetadataField metadataField) {
        DynamicLayoutFieldMetadata layoutField = new DynamicLayoutFieldMetadata();
        layoutField.setMetadataField(metadataField);
        return layoutField;
    }

    private DynamicLayoutBox dynamicLayoutMetricBox(String ...metricTypes) {
        DynamicLayoutBox dynamicLayoutMetricBox = new DynamicLayoutBox();
        dynamicLayoutMetricBox.setType(DynamicLayoutBoxTypes.METRICS.name());
        int position = 0;
        for (String metricType : metricTypes) {
            DynamicLayoutMetric2Box metric2Box = new DynamicLayoutMetric2Box();
            metric2Box.setBox(dynamicLayoutMetricBox);
            metric2Box.setPosition(position++);
            metric2Box.setType(metricType);
            dynamicLayoutMetricBox.getMetric2box().add(metric2Box);
        }
        return dynamicLayoutMetricBox;
    }

    private List<EmbeddableCrisMetrics> embeddableCrisMetrics(String ...metricTypes) {
        List<EmbeddableCrisMetrics> metrics = Arrays.stream(metricTypes)
                                                    .map(this::buildEmbeddableCrisMetrics)
                                                    .collect(Collectors.toList());
        when(crisItemMetricsService.getEmbeddableMetrics(any(), any(), any())).thenReturn(metrics);
        return metrics;
    }

    private List<CrisMetrics> storedCrisMetrics(String ...metricTypes) {
        List<CrisMetrics> metrics = Arrays.stream(metricTypes)
            .map(this::buildCrisMetrics)
            .collect(Collectors.toList());
        when(crisItemMetricsService.getStoredMetrics(any(), any())).thenReturn(metrics);
        return metrics;

    }

    private CrisMetrics buildCrisMetrics(String metricType) {
        CrisMetrics crisMetrics = new CrisMetrics();
        crisMetrics.setMetricType(metricType);
        return crisMetrics;
    }

    private EmbeddableCrisMetrics buildEmbeddableCrisMetrics(String metricType) {
        EmbeddableCrisMetrics crisMetrics = new EmbeddableCrisMetrics();
        crisMetrics.setMetricType(metricType);
        return crisMetrics;
    }

}
