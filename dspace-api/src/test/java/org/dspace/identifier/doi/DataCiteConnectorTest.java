/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.identifier.doi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.List;

import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.Test;

/**
 * Unit tests for the handling of the DOI in the DataCite XML by {@link DataCiteConnector}.
 */
public class DataCiteConnectorTest {

    private static final Namespace DATACITE_NAMESPACE = Namespace.getNamespace("http://datacite.org/schema/kernel-4");
    private static final String DOI = "doi:10.5072/dspace-1";

    private final DataCiteConnector connector = new DataCiteConnector();

    private static Element createElementResource(Element... childElements) {
        Element root = new Element("resource", DATACITE_NAMESPACE);
        for (Element child : childElements) {
            root.addContent(child);
        }
        return root;
    }

    private static Element createElementIdentifier(String value) {
        return new Element("identifier", DATACITE_NAMESPACE)
            .setAttribute("identifierType", "DOI")
            .setText(value);
    }

    private static List<Element> getIdentifierElements(Element root) {
        return root.getChildren("identifier", DATACITE_NAMESPACE);
    }

    /**
     * This is the normal case where no identifier element exists in the DataCite XML that is created by the crosswalk
     * during the initial DOI registration.
     */
    @Test
    public void testAddDOIWithoutIdentifierElement() {
        Element root = createElementResource(new Element("titles", DATACITE_NAMESPACE));

        assertSame(root, connector.addDOI(DOI, root));
        assertEquals(1, getIdentifierElements(root).size());

        Element identifier = (Element) root.getContent(0);
        assertEquals("identifier", identifier.getName());
        assertEquals(DATACITE_NAMESPACE, identifier.getNamespace());
        assertEquals("DOI", identifier.getAttributeValue("identifierType"));
        assertEquals("10.5072/dspace-1", identifier.getText());
        assertEquals("10.5072/dspace-1", connector.extractDOI(root));
    }

    /**
     * This is an edge case, where the crosswalk could not strip an unknown DOI resolver URL from the DOI. and
     * The DataCiteConnector should not add a second identifier element in this case.
     */
    @Test
    public void testAddDOIFillsEmptyIdentifierElement() {
        Element root = createElementResource(createElementIdentifier(""),
            new Element("titles", DATACITE_NAMESPACE));

        connector.addDOI(DOI, root);

        assertEquals(1, getIdentifierElements(root).size());
        Element identifier = (Element) root.getContent(0);
        assertEquals("identifier", identifier.getName());
        assertEquals(DATACITE_NAMESPACE, identifier.getNamespace());
        assertEquals("DOI", identifier.getAttributeValue("identifierType"));
        assertEquals("10.5072/dspace-1", identifier.getText());
        assertEquals("10.5072/dspace-1", connector.extractDOI(root));
    }


    /**
     * If the crosswalk already created an identifier element with the correct DOI, the DataCiteConnector should not
     * add a second one.
     */
    @Test
    public void testAddDOIKeepsSingleIdentifierWithSameDOI() {
        Element root = createElementResource(createElementIdentifier("10.5072/dspace-1"));

        connector.addDOI(DOI, root);

        assertEquals(1, getIdentifierElements(root).size());
        Element identifier = (Element) root.getContent(0);
        assertEquals("identifier", identifier.getName());
        assertEquals(DATACITE_NAMESPACE, identifier.getNamespace());
        assertEquals("DOI", identifier.getAttributeValue("identifierType"));
        assertEquals("10.5072/dspace-1", identifier.getText());
        assertEquals("10.5072/dspace-1", connector.extractDOI(root));
    }
}
