/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.util;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLInputFactory;
import javax.xml.transform.Source;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.URIResolver;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.SchemaFactory;

import org.apache.commons.lang3.StringUtils;
import org.jdom2.input.SAXBuilder;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.EntityResolver;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/**
 * Simple class to read information from small XML using DOM manipulation
 *
 * @author Andrea Bollini
 */
public class XMLUtils {

    /**
     * Default constructor
     */
    private XMLUtils() { }

    /**
     * @param dataRoot the starting node
     * @param name     the tag name of the child element to find.
     * @return the list of all DOM Element with the provided name direct child
     * of the starting node
     */
    public static List<Element> getElementList(Element dataRoot, String name) {
        NodeList list = dataRoot.getElementsByTagName(name);
        List<Element> listElements = new ArrayList<>();
        for (int i = 0; i < list.getLength(); i++) {
            Element item = (Element) list.item(i);
            if (item.getParentNode().equals(dataRoot)) {
                listElements.add(item);
            }
        }
        return listElements;
    }

    /**
     * @param dataRoot the starting node
     * @param name     the name of the sub element
     * @param attr     the attribute to get
     * @return the value of the attribute for the sub element with the specified
     * name in the starting node
     */
    public static String getElementAttribute(Element dataRoot, String name,
                                             String attr) {
        Element element = getSingleElement(dataRoot, name);
        String attrValue = null;
        if (element != null) {
            attrValue = element.getAttribute(attr);
            if (StringUtils.isNotBlank(attrValue)) {
                attrValue = attrValue.trim();
            } else {
                attrValue = null;
            }
        }
        return attrValue;
    }

    /**
     * @param dataRoot the starting node
     * @param name     the name of the sub element
     * @return the text content of the sub element with the specified name in
     * the starting node
     */
    public static String getElementValue(Element dataRoot, String name) {
        Element element = getSingleElement(dataRoot, name);
        String elementValue = null;
        if (element != null) {
            elementValue = element.getTextContent();
            if (StringUtils.isNotBlank(elementValue)) {
                elementValue = elementValue.trim();
            } else {
                elementValue = null;
            }
        }
        return elementValue;
    }

    /**
     * Return the first element child with the specified name
     *
     * @param dataRoot the starting node
     * @param name     the name of sub element to look for
     * @return the first child element or null if no present
     */
    public static Element getSingleElement(Element dataRoot, String name) {
        List<Element> nodeList = getElementList(dataRoot, name);
        Element element = null;
        if (nodeList != null && nodeList.size() > 0) {
            element = (Element) nodeList.get(0);
        }
        return element;
    }

    /**
     * @param rootElement    the starting node
     * @param subElementName the tag name of the child element to find.
     * @return a list of string including all the text contents of the sub
     * element with the specified name. If there are not sub element
     * with the supplied name the method will return null
     */
    public static List<String> getElementValueList(Element rootElement,
                                                   String subElementName) {
        if (rootElement == null) {
            return null;
        }

        List<Element> subElements = getElementList(rootElement, subElementName);
        if (subElements == null) {
            return null;
        }

        List<String> result = new ArrayList<>();
        for (Element el : subElements) {
            if (StringUtils.isNotBlank(el.getTextContent())) {
                result.add(el.getTextContent().trim());
            }
        }
        return result;
    }

    /**
     * root/subElement[]/field1, field2, fieldN
     *
     * @param rootElement    the starting node
     * @param subElementName the name of the sub element to work on
     * @param fieldsName     the names of the sub-sub-elements from which get the text
     *                       content
     * @return a list of array strings. The length of the array is equals to the
     * number of fields required. For any fields the first textual value
     * found in the sub element is used, null if no value is present
     */
    public static List<String[]> getElementValueArrayList(Element rootElement,
                                                          String subElementName, String... fieldsName) {
        if (rootElement == null) {
            return null;
        }

        List<Element> subElements = getElementList(rootElement, subElementName);
        if (subElements == null) {
            return null;
        }

        List<String[]> result = new ArrayList<>();
        for (Element el : subElements) {
            String[] tmp = new String[fieldsName.length];
            for (int idx = 0; idx < fieldsName.length; idx++) {
                tmp[idx] = XMLUtils.getElementValue(el, fieldsName[idx]);
            }
            result.add(tmp);
        }
        return result;
    }

    /**
     * Initialize and return a javax DocumentBuilderFactory with NO security
     * applied. This is intended only for internal, administrative/configuration
     * use where external entities and other dangerous features are actually
     * purposefully included.
     * The method here is tiny, but may be expanded with other features like
     * whitespace handling, and calling this method name helps to document
     * the fact that the caller knows it is trusting the XML source / factory.
     *
     * @return document builder factory to generate new builders
     * @throws ParserConfigurationException
     */
    @SuppressWarnings("checkstyle:Regexp")
    public static DocumentBuilderFactory getTrustedDocumentBuilderFactory()
            throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        return factory;
    }

    /**
     * Initialize and return the javax DocumentBuilderFactory with some basic security
     * applied to avoid XXE attacks and other unwanted content inclusion
     * @return document builder factory to generate new builders
     * @throws ParserConfigurationException
     */
    @SuppressWarnings("checkstyle:Regexp")
    public static DocumentBuilderFactory getDocumentBuilderFactory()
            throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        // No DOCTYPE / DTDs
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        // No external general entities
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        // No external parameter entities
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        // No external DTDs
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        // Even if entities somehow get defined, they will not be expanded
        factory.setExpandEntityReferences(false);
        // Disable "XInclude" markup processing
        factory.setXIncludeAware(false);

        return factory;
    }

    /**
     * Initialize and return a javax DocumentBuilder with less security
     * applied. This is intended only for internal, administrative/configuration
     * use where external entities and other dangerous features are actually
     * purposefully included, but are only allowed from specified paths, e.g.
     * dspace.dir or some other path specified by the java caller.
     * The method here is tiny, but may be expanded with other features like
     * whitespace handling, and calling this method name helps to document
     * the fact that the caller knows it is trusting the XML source / builder
     * <p>
     * If no allowedPaths are passed, then all external entities are rejected
     *
     * @return document builder with no security features set
     * @throws ParserConfigurationException if the builder can not be configured
     */
    public static DocumentBuilder getTrustedDocumentBuilder(String... allowedPaths)
            throws ParserConfigurationException {
        DocumentBuilderFactory factory = getTrustedDocumentBuilderFactory();
        factory.setValidating(false);
        factory.setIgnoringComments(true);
        factory.setIgnoringElementContentWhitespace(true);
        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setEntityResolver(new PathRestrictedEntityResolver(allowedPaths));
        return builder;
    }

    /**
     * Initialize and return the javax DocumentBuilder with some basic security applied
     * to avoid XXE attacks and other unwanted content inclusion
     * @return document builder for use in XML parsing
     * @throws ParserConfigurationException if the builder can not be configured
     */
    public static DocumentBuilder getDocumentBuilder()
            throws ParserConfigurationException {
        return getDocumentBuilderFactory().newDocumentBuilder();
    }

    /**
     * Initialize and return the SAX document builder with some basic security applied
     * to avoid XXE attacks and other unwanted content inclusion
     * @return SAX document builder for use in XML parsing
     */
    public static SAXBuilder getSAXBuilder() {
        return getSAXBuilder(false);
    }

    /**
     * Initialize and return the SAX document builder with some basic security applied
     * to avoid XXE attacks and other unwanted content inclusion
     * @param validate whether to use JDOM XSD validation
     * @return SAX document builder for use in XML parsing
     */
    @SuppressWarnings("checkstyle:Regexp")
    public static SAXBuilder getSAXBuilder(boolean validate) {
        SAXBuilder saxBuilder = new SAXBuilder();
        if (validate) {
            saxBuilder.setValidation(true);
        }
        // No DOCTYPE / DTDs
        saxBuilder.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        // No external general entities
        saxBuilder.setFeature("http://xml.org/sax/features/external-general-entities", false);
        // No external parameter entities
        saxBuilder.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        // No external DTDs
        saxBuilder.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        // Don't expand entities
        saxBuilder.setExpandEntities(false);

        return saxBuilder;
    }

    /**
     * Initialize and return the Java XML Input Factory with some basic security applied
     * to avoid XXE attacks and other unwanted content inclusion
     * @return XML input factory for use in XML parsing
     */
    @SuppressWarnings("checkstyle:Regexp")
    public static XMLInputFactory getXMLInputFactory() {
        XMLInputFactory xmlInputFactory = XMLInputFactory.newFactory();
        xmlInputFactory.setProperty(XMLInputFactory.SUPPORT_DTD, false);

        return xmlInputFactory;
    }

    /**
     * This entity resolver accepts one or more path strings in its
     * constructor and throws a SAXException if the entity systemID
     * is not within the allowed path (or a subdirectory).
     * If no parameters are passed, then this effectively disallows
     * any external entity resolution.
     */
    public static class PathRestrictedEntityResolver implements EntityResolver {
        private final List<String> allowedBasePaths;

        public PathRestrictedEntityResolver(String... allowedBasePaths) {
            this.allowedBasePaths = Arrays.asList(allowedBasePaths);
        }

        @Override
        public InputSource resolveEntity(String publicId, String systemId)
                throws SAXException, IOException {

            if (systemId == null) {
                return null;
            }

            URI fileUri;
            try {
                // First, try to parse this string as a URI.
                fileUri = new URI(systemId);
            } catch (Exception e) {
                try {
                    // Could not be parsed as a URI.
                    // Second, try to parse it as a Path and convert to URI.
                    fileUri = Paths.get(systemId).toUri();
                } catch (Exception e2) {
                    // Doesn't appear to be a valid URI or a Path, so we'll have to throw an error.
                    throw new SAXException("Invalid URI or path: " + systemId, e2);
                }
            }

            String scheme = fileUri.getScheme();

            // If our URI has a null scheme, that means it's a relative URI or missing its scheme (e.g. /tmp/path)
            // Because we only accept file URIs, we'll attempt to recreate it as a file URI.
            if (scheme == null) {
                try {
                    fileUri = new URI("file", fileUri.getSchemeSpecificPart(), fileUri.getFragment());
                    scheme = fileUri.getScheme();
                } catch (URISyntaxException e) {
                    throw new SAXException("Cannot convert to absolute file URI:" + systemId, e);
                }
            }

            // Only allow for "file" scheme
            if (!"file".equalsIgnoreCase(scheme)) {
                throw new SAXException("External resources not allowed: " + systemId +
                        ". Only local file paths are permitted.");
            }

            Path resolvedPath;
            try {
                resolvedPath = Paths.get(fileUri).toAbsolutePath().normalize();
            } catch (Exception e) {
                throw new SAXException("Invalid path: " + systemId, e);
            }

            boolean isAllowed = false;
            for (String basePath : allowedBasePaths) {
                Path allowedPath = Paths.get(basePath).toAbsolutePath().normalize();
                if (resolvedPath.startsWith(allowedPath)) {
                    isAllowed = true;
                    break;
                }
            }

            if (!isAllowed) {
                throw new SAXException("Access denied to path: " + resolvedPath);
            }

            File file = resolvedPath.toFile();
            if (!file.exists() || !file.canRead()) {
                throw new SAXException("File not found or not readable: " + resolvedPath);
            }

            return new InputSource(new FileInputStream(file));
        }
    }

    /**
     * Initialize and return the javax TransformerFactory with some basic security
     * applied to avoid XXE attacks and other unwanted content inclusion
     * @return transformer factory to generate new transformers
     * @throws TransformerConfigurationException
     */
    @SuppressWarnings("checkstyle:Regexp")
    public static TransformerFactory getTransformerFactory() throws TransformerConfigurationException {
        TransformerFactory factory = TransformerFactory.newInstance();

        // Process XML securely
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);

        // No external DTDs or Stylesheets
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");

        return factory;
    }

    /**
     * Initialize and return the javax TransformerFactory with less security applied.  This is intended only for
     * internal or configuration use where external stylesheets and other dangerous features are purposefully
     * included, but are only allowed from specific paths, e.g. ${dspace.dir}/config or some other path specified
     * by the java caller.
     * <p>
     * If no allowedPaths are passed, then all external stylesheets are rejected.
     * @param allowedBasePaths path(s) where all stylesheets should be located. Only these path will be "trusted"
     *                         for externally referenced stylesheets.
     * @return TransformerFactory that allows references to external stylesheets but only for the given base Paths.
     * @throws TransformerConfigurationException
     */
    public static TransformerFactory getTrustedTransformerFactory(String... allowedBasePaths)
        throws TransformerConfigurationException {
        // Initialize a default trusted TransformerFactory by specifying "null" as the factoryClassName
        return getTrustedTransformerFactory(null, allowedBasePaths);
    }

    /**
     * Initialize and return the javax TransformerFactory with less security applied.  This is intended only for
     * internal or configuration use where external stylesheets and other dangerous features are purposefully
     * included, but are only allowed from specific paths, e.g. ${dspace.dir}/config or some other path specified
     * by the java caller.
     * <p>
     * If no allowedPaths are passed, then all external stylesheets are rejected.
     * @param factoryClassName optional factory class to use to initialize TransformerFactory. If `null` a default
     *                         TransformerFactory will be initialized
     * @param allowedBasePaths path(s) where all stylesheets should be located. Only these path will be "trusted"
     *                         for externally referenced stylesheets.
     * @return TransformerFactory that allows references to external stylesheets but only for the given base Paths.
     * @throws TransformerConfigurationException
     */
    @SuppressWarnings("checkstyle:Regexp")
    public static TransformerFactory getTrustedTransformerFactory(String factoryClassName, String... allowedBasePaths)
        throws TransformerConfigurationException {
        // If not null, use the passed in factoryClassName. Otherwise, initialize a default TransformerFactory
        TransformerFactory factory = factoryClassName != null ?
            TransformerFactory.newInstance(factoryClassName, null) : TransformerFactory.newInstance();

        // Process XML securely
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);

        // No external DTDs
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");

        // NOTE: We cannot disable XMLConstants.ACCESS_EXTERNAL_STYLESHEETS because OAI-PMH references some external
        // stylesheets during XOAI transformations. Therefore, we set a custom URIResolver to ensure all external
        // stylesheets come from trusted directories.
        factory.setURIResolver(new PathRestrictedURIResolver(allowedBasePaths));

        return factory;
    }


    /**
     * This URIResolver accepts one or more path strings in its
     * constructor and throws a TransformerException if the entity systemID
     * is not within the allowed path (or a subdirectory).
     * If no parameters are passed, then this effectively disallows
     * any external entity resolution.
     */
    public static class PathRestrictedURIResolver implements URIResolver {

        private final List<String> allowedBasePaths;

        public PathRestrictedURIResolver(String... allowedBasePaths) {
            this.allowedBasePaths = Arrays.asList(allowedBasePaths);
        }

        @Override
        public Source resolve(String href, String base) throws TransformerException {
            URI uri;
            // Base path is optional, as the "href" might already be an absolute path
            if (base == null || base.isEmpty()) {
                uri = URI.create(href);
            } else {
                uri = URI.create(base).resolve(href);
            }

            String scheme = uri.getScheme();

            // If our URI has a null scheme, that means it's a relative URI or missing its scheme (e.g. /tmp/path)
            // Because we only accept file URIs, we'll attempt to recreate it as a file URI.
            if (scheme == null) {
                try {
                    uri = new URI("file", uri.getSchemeSpecificPart(), uri.getFragment());
                    scheme = uri.getScheme();
                } catch (URISyntaxException e) {
                    throw new TransformerException("Cannot convert to absolute file URI:" + uri, e);
                }
            }

            // Only allow for "file" scheme
            if (!"file".equalsIgnoreCase(scheme)) {
                throw new TransformerException("External resources not allowed: " + uri +
                                           ". Only local file paths are permitted.");
            }

            Path resolvedPath;
            try {
                // Resolve to an absolute path
                resolvedPath = Paths.get(uri).toAbsolutePath().normalize();
            } catch (Exception e) {
                throw new TransformerException("Invalid path: " + uri, e);
            }

            boolean isAllowed = false;
            for (String basePath : allowedBasePaths) {
                Path allowedPath = Paths.get(basePath).toAbsolutePath().normalize();
                if (resolvedPath.startsWith(allowedPath)) {
                    isAllowed = true;
                    break;
                }
            }

            if (!isAllowed) {
                throw new TransformerException("Access denied to path: " + resolvedPath);
            }

            File file = resolvedPath.toFile();
            if (!file.exists() || !file.canRead()) {
                throw new TransformerException("File not found or not readable: " + resolvedPath);
            }

            try {
                // Set the system ID so that relative references inside the resolved stylesheet
                // (e.g. a nested xsl:include) are resolved against this file's location.
                return new StreamSource(new FileInputStream(file), resolvedPath.toUri().toString());
            } catch (FileNotFoundException e) {
                throw new TransformerException("Unable to stream file at: " + resolvedPath);
            }
        }
    }

    /**
     * Initialize and return the javax SchemaFactory with some basic security
     * applied to avoid XXE attacks and other unwanted content inclusion
     * @param schemaLanguage locates an implementation of SchemaFactory that supports the specified schema language
     * @return schema factory to generate new schema
     * @throws SAXException
     */
    @SuppressWarnings("checkstyle:Regexp")
    public static SchemaFactory getSchemaFactory(String schemaLanguage) throws SAXException {
        SchemaFactory factory = SchemaFactory.newInstance(schemaLanguage);

        // No external DTDs or Schema
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

        return factory;
    }
}
