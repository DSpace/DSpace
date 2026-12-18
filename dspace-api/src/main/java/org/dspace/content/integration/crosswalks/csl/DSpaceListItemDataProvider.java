/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.integration.crosswalks.csl;

import static org.dspace.app.itemupdate.MetadataUtilities.parseCompoundForm;
import static org.dspace.content.Item.ANY;

import java.text.ParseException;
import java.util.Iterator;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import com.google.gson.GsonBuilder;
import de.undercouch.citeproc.ListItemDataProvider;
import de.undercouch.citeproc.csl.CSLDate;
import de.undercouch.citeproc.csl.CSLDateBuilder;
import de.undercouch.citeproc.csl.CSLItemData;
import de.undercouch.citeproc.csl.CSLItemDataBuilder;
import de.undercouch.citeproc.csl.CSLName;
import de.undercouch.citeproc.csl.CSLType;
import de.undercouch.citeproc.helper.json.JsonBuilder;
import de.undercouch.citeproc.helper.json.MapJsonBuilderFactory;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.dspace.content.DCDate;
import org.dspace.content.DCPersonName;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.service.ItemService;
import org.dspace.util.SimpleMapConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Implementation of {@link ListItemDataProvider} to provide {@link CSLItemData}
 * starting from a DSpace Item.
 *
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 *
 */
public class DSpaceListItemDataProvider extends ListItemDataProvider {

    public static final Logger LOGGER = LoggerFactory.getLogger(DSpaceListItemDataProvider.class);

    private final ItemService itemService;

    private String citationLanguage;

    private String id;
    private String type;
    private String categories;
    private String language;
    private String journalAbbreviation;
    private String shortTitle;
    private String author;
    private String collectionEditor;
    private String composer;
    private String containerAuthor;
    private String director;
    private String editor;
    private String editorialDirector;
    private String interviewer;
    private String illustrator;
    private String originalAuthor;
    private String recipient;
    private String reviewedAuthor;
    private String translator;
    private String accessed;
    private String container;
    private String eventDate;
    private String issued;
    private String originalDate;
    private String submitted;
    private String abstrct;
    private String annote;
    private String archive;
    private String archiveLocation;
    private String archivePlace;
    private String authority;
    private String callNumber;
    private String chapterNumber;
    private String citationNumber;
    private String citationLabel;
    private String collectionNumber;
    private String collectionTitle;
    private CascadeMetadataRule containerTitle;
    private String containerTitleShort;
    private String dimensions;
    private String DOI;
    private String edition;
    private String event;
    private String eventPlace;
    private String firstReferenceNoteNumber;
    private String genre;
    private String ISBN;
    private String ISSN;
    private String issue;
    private String jurisdiction;
    private String keyword;
    private String locator;
    private String medium;
    private String note;
    private String number;
    private String numberOfPages;
    private String numberOfVolumes;
    private String originalPublisher;
    private String originalPublisherPlace;
    private String originalTitle;
    private String page;
    private String pageFirst;
    private String PMCID;
    private String PMID;
    private String publisher;
    private String publisherPlace;
    private String references;
    private String reviewedTitle;
    private String scale;
    private String section;
    private String source;
    private String status;
    private String title;
    private String titleShort;
    private String URL;
    private String version;
    private String volume;
    private String yearSuffix;

    private SimpleMapConverter typeConverter;

    /**
     * Creates a provider that reads the CSL data from items using the given service.
     *
     * @param itemService the item service used to read item metadata
     */
    public DSpaceListItemDataProvider(ItemService itemService) {
        this.itemService = itemService;
    }

    /**
     * Converts the given item to CSL item data and adds it to this provider.
     *
     * @param item the item to process
     */
    public void processItem(Item item) {
        CSLItemDataBuilder itemBuilder = new CSLItemDataBuilder();
        itemBuilder.id(String.valueOf(item.getID()));

        handleStringFields(item, itemBuilder);
        handleCslNameFields(item, itemBuilder);
        handleCslDateFields(item, itemBuilder);

        CSLItemData cslItemData = itemBuilder.build();
        this.items.put(cslItemData.getId(), cslItemData);
    }

    /**
     * Converts all the given items to CSL item data and adds them to this provider.
     *
     * @param items the items to process
     */
    public void processItems(Iterator<Item> items) {
        while (items.hasNext()) {
            processItem(items.next());
        }
    }

    /**
     * Returns the collected CSL items serialized as a pretty-printed JSON document.
     */
    public String toJson() {
        JsonBuilder jsonBuilder = new MapJsonBuilderFactory().createJsonBuilder();
        jsonBuilder.add("items", jsonBuilder.toJson(this.items.values()));
        return prettyPrint(jsonBuilder.build());
    }

    protected CSLItemDataBuilder handleStringFields(Item item, CSLItemDataBuilder itemBuilder) {

        consumeMetadataIfNotBlank(type, item, value -> itemBuilder.type(getPublicationType(value)));
        consumeIfNotBlank(categories, value -> itemBuilder.categories(getMetadataValues(item, value)));
        consumeMetadataIfNotBlank(language, item, value -> itemBuilder.language(value));
        consumeMetadataIfNotBlank(journalAbbreviation, item, value -> itemBuilder.journalAbbreviation(value));
        consumeMetadataIfNotBlank(shortTitle, item, value -> itemBuilder.shortTitle(value));
        consumeMetadataIfNotBlank(abstrct, item, value -> itemBuilder.abstrct(value));
        consumeMetadataIfNotBlank(annote, item, value -> itemBuilder.annote(value));
        consumeMetadataIfNotBlank(archive, item, value -> itemBuilder.archive(value));
        consumeMetadataIfNotBlank(archiveLocation, item, value -> itemBuilder.archiveLocation(value));
        consumeMetadataIfNotBlank(archivePlace, item, value -> itemBuilder.archivePlace(value));
        consumeMetadataIfNotBlank(authority, item, value -> itemBuilder.authority(value));
        consumeMetadataIfNotBlank(callNumber, item, value -> itemBuilder.callNumber(value));
        consumeMetadataIfNotBlank(chapterNumber, item, value -> itemBuilder.chapterNumber(value));
        consumeMetadataIfNotBlank(citationNumber, item, value -> itemBuilder.citationNumber(value));
        consumeMetadataIfNotBlank(citationLabel, item, value -> itemBuilder.citationLabel(value));
        consumeMetadataIfNotBlank(collectionNumber, item, value -> itemBuilder.collectionNumber(value));
        consumeMetadataIfNotBlank(collectionTitle, item, value -> itemBuilder.collectionTitle(value));
        consumeMetadataValueIfNotBlank(() -> containerTitle.getValue(item), item,
            value -> itemBuilder.containerTitle(value.get()));
        consumeMetadataIfNotBlank(containerTitleShort, item, value -> itemBuilder.containerTitleShort(value));
        consumeMetadataIfNotBlank(dimensions, item, value -> itemBuilder.dimensions(value));
        consumeMetadataIfNotBlank(DOI, item, value -> itemBuilder.DOI(value));
        consumeMetadataIfNotBlank(edition, item, value -> itemBuilder.edition(value));
        consumeMetadataIfNotBlank(event, item, value -> itemBuilder.event(value));
        consumeMetadataIfNotBlank(eventPlace, item, value -> itemBuilder.eventPlace(value));
        consumeMetadataIfNotBlank(firstReferenceNoteNumber, item, value -> itemBuilder.firstReferenceNoteNumber(value));
        consumeMetadataIfNotBlank(genre, item, value -> itemBuilder.genre(value));
        consumeMetadataIfNotBlank(ISBN, item, value -> itemBuilder.ISBN(value));
        consumeMetadataIfNotBlank(ISSN, item, value -> itemBuilder.ISSN(value));
        consumeMetadataIfNotBlank(issue, item, value -> itemBuilder.issue(value));
        consumeMetadataIfNotBlank(jurisdiction, item, value -> itemBuilder.jurisdiction(value));
        consumeMetadataIfNotBlank(keyword, item, value -> itemBuilder.keyword(value));
        consumeMetadataIfNotBlank(locator, item, value -> itemBuilder.locator(value));
        consumeMetadataIfNotBlank(medium, item, value -> itemBuilder.medium(value));
        consumeMetadataIfNotBlank(note, item, value -> itemBuilder.note(value));
        consumeMetadataIfNotBlank(number, item, value -> itemBuilder.number(value));
        consumeMetadataIfNotBlank(numberOfPages, item, value -> itemBuilder.numberOfPages(value));
        consumeMetadataIfNotBlank(numberOfVolumes, item, value -> itemBuilder.numberOfVolumes(value));
        consumeMetadataIfNotBlank(originalPublisher, item, value -> itemBuilder.originalPublisher(value));
        consumeMetadataIfNotBlank(originalPublisherPlace, item, value -> itemBuilder.originalPublisherPlace(value));
        consumeMetadataIfNotBlank(originalTitle, item, value -> itemBuilder.originalTitle(value));
        setPageValues(page, item, itemBuilder);
        consumeMetadataIfNotBlank(PMCID, item, value -> itemBuilder.PMCID(value));
        consumeMetadataIfNotBlank(PMID, item, value -> itemBuilder.PMID(value));
        consumeMetadataIfNotBlank(publisher, item, value -> itemBuilder.publisher(value));
        consumeMetadataIfNotBlank(publisherPlace, item, value -> itemBuilder.publisherPlace(value));
        consumeMetadataIfNotBlank(references, item, value -> itemBuilder.references(value));
        consumeMetadataIfNotBlank(reviewedTitle, item, value -> itemBuilder.reviewedTitle(value));
        consumeMetadataIfNotBlank(scale, item, value -> itemBuilder.scale(value));
        consumeMetadataIfNotBlank(section, item, value -> itemBuilder.section(value));
        consumeMetadataIfNotBlank(source, item, value -> itemBuilder.source(value));
        consumeMetadataIfNotBlank(status, item, value -> itemBuilder.status(value));
        consumeMetadataIfNotBlank(title, item, value -> itemBuilder.title(value));
        consumeMetadataIfNotBlank(titleShort, item, value -> itemBuilder.titleShort(value));
        consumeMetadataIfNotBlank(URL, item, value -> itemBuilder.URL(value));
        consumeMetadataIfNotBlank(version, item, value -> itemBuilder.version(value));
        consumeMetadataIfNotBlank(volume, item, value -> itemBuilder.volume(value));
        consumeMetadataIfNotBlank(yearSuffix, item, value -> itemBuilder.yearSuffix(value));

        return itemBuilder;
    }

    private void setPageValues(String page, Item item, CSLItemDataBuilder itemBuilder) {
        if (StringUtils.isBlank(page)) {
            return;
        }

        String metadataFirstValue = getMetadataFirstValue(item, page);
        if (StringUtils.isNotBlank(metadataFirstValue)) {
            String[] pageParts = metadataFirstValue.split(Pattern.quote("-"));
            if (pageParts.length == 2) {
                itemBuilder.page(pageParts[0].trim(), pageParts[1].trim());
            } else {
                LOGGER.warn("Invalid page format: '{}'. Expected format is 'page' or 'pageFirst-page'.", page,
                        metadataFirstValue);
            }
        }
    }

    protected CSLItemDataBuilder handleCslNameFields(Item item, CSLItemDataBuilder itemBuilder) {

        consumeCSLNamesIfNotBlank(author, item, names -> itemBuilder.author(names));
        consumeCSLNamesIfNotBlank(collectionEditor, item, names -> itemBuilder.collectionEditor(names));
        consumeCSLNamesIfNotBlank(composer, item, names -> itemBuilder.composer(names));
        consumeCSLNamesIfNotBlank(containerAuthor, item, names -> itemBuilder.containerAuthor(names));
        consumeCSLNamesIfNotBlank(director, item, names -> itemBuilder.director(names));
        consumeCSLNamesIfNotBlank(editor, item, names -> itemBuilder.editor(names));
        consumeCSLNamesIfNotBlank(editorialDirector, item, names -> itemBuilder.editorialDirector(names));
        consumeCSLNamesIfNotBlank(interviewer, item, names -> itemBuilder.interviewer(names));
        consumeCSLNamesIfNotBlank(illustrator, item, names -> itemBuilder.illustrator(names));
        consumeCSLNamesIfNotBlank(originalAuthor, item, names -> itemBuilder.originalAuthor(names));
        consumeCSLNamesIfNotBlank(recipient, item, names -> itemBuilder.recipient(names));
        consumeCSLNamesIfNotBlank(reviewedAuthor, item, names -> itemBuilder.reviewedAuthor(names));
        consumeCSLNamesIfNotBlank(translator, item, names -> itemBuilder.translator(names));

        return itemBuilder;
    }

    protected CSLItemDataBuilder handleCslDateFields(Item item, CSLItemDataBuilder itemBuilder) {

        consumeDateIfNotBlank(accessed, item, itemBuilder::accessed);
        consumeDateIfNotBlank(container, item, itemBuilder::container);
        consumeDateIfNotBlank(eventDate, item, itemBuilder::eventDate);
        consumeDateIfNotBlank(issued, item, itemBuilder::issued);
        consumeDateIfNotBlank(originalDate, item, itemBuilder::originalDate);
        consumeDateIfNotBlank(submitted, item, itemBuilder::submitted);

        return itemBuilder;
    }

    protected DCDate getDCDateFromMetadataValue(Item item, String metadataField) {
        String[] mdf = parseMetadataField(metadataField);
        return new DCDate(itemService.getMetadataFirstValue(item, mdf[0], mdf[1], mdf.length > 2 ? mdf[2] : null, ANY));
    }

    protected String getMetadataFirstValue(Item item, String metadataField) {
        String[] mdf = parseMetadataField(metadataField);
        return itemService.getMetadataFirstValue(item, mdf[0], mdf[1], mdf.length > 2 ? mdf[2] : null, Item.ANY);
    }

    protected CSLName[] getCslNameFromMetadataValue(Item item, String metadataField) {
        String[] mdf = parseMetadataField(metadataField);
        CSLName[] names = itemService.getMetadata(item, mdf[0], mdf[1], mdf.length > 2 ? mdf[2] : null, ANY).stream()
            .map(metadata -> new DCPersonName(metadata.getValue()))
            .map(name -> toCSLName(name))
            .toArray(CSLName[]::new);
        // If no names are found, return a null value this is important for CSL processing
        if (names.length == 0) {
            return null;
        }
        return names;
    }

    private CSLName toCSLName(DCPersonName name) {
        String lastName = StringUtils.isNotBlank(name.getLastName()) ? name.getLastName() : null;
        String firstName = StringUtils.isNotBlank(name.getFirstNames()) ? name.getFirstNames() : null;
        return new CSLName(lastName, firstName, null, null, null, null, null, null, null, null, null, null);
    }

    protected String[] getMetadataValues(Item item, String metadataField) {
        String[] mdf = parseMetadataField(metadataField);
        return itemService.getMetadata(item, mdf[0], mdf[1], mdf.length > 2 ? mdf[2] : null, ANY).stream()
            .map(MetadataValue::getValue)
            .toArray(String[]::new);
    }

    private String prettyPrint(Object json) {
        return new GsonBuilder().setPrettyPrinting().create().toJson(json);
    }

    private String[] parseMetadataField(String metadataField) {
        try {
            return parseCompoundForm(metadataField);
        } catch (ParseException e) {
            throw new RuntimeException("An error occurs parsing the metadata '" + metadataField + "'", e);
        }
    }

    private void consumeIfNotBlank(String value, Consumer<String> consumer) {
        if (StringUtils.isNotBlank(value)) {
            consumer.accept(value);
        }
    }

    private void consumeMetadataIfNotBlank(String value, Item item, Consumer<String> consumer) {
        if (StringUtils.isNotBlank(value)) {
            String metadataFirstValue = getMetadataFirstValue(item, value);
            if (StringUtils.isNotBlank(metadataFirstValue)) {
                consumer.accept(metadataFirstValue);
            }
        }
    }

    private void consumeMetadataValueIfNotBlank(Supplier<String> valueSupplier, Item item,
                                                Consumer<Supplier<String>> consumer) {
        String value = valueSupplier.get();
        if (StringUtils.isNotBlank(value)) {
            consumer.accept(() -> value);
        }
    }

    private void consumeCSLNamesIfNotBlank(String value, Item item, Consumer<CSLName[]> consumer) {
        if (StringUtils.isNotBlank(value)) {
            consumer.accept(getCslNameFromMetadataValue(item, value));
        }
    }

    private void consumeDateIfNotBlank(String value, Item item, Consumer<CSLDate> consumer) {

        if (StringUtils.isBlank(value)) {
            return;
        }

        DCDate dcDate = getDCDateFromMetadataValue(item, value);

        convertToCSLDate(dcDate).ifPresent(consumer::accept);

    }

    private Optional<CSLDate> convertToCSLDate(DCDate dcDate) {

        if (dcDate.toDate() == null || dcDate.getYear() == -1) {
            return Optional.empty();
        }

        int[] dateParts = new int[] { dcDate.getYear() };

        int month = dcDate.getMonth();
        if (month != -1) {
            dateParts = ArrayUtils.add(dateParts, month);

            int day = dcDate.getDay();
            if (day != -1) {
                dateParts = ArrayUtils.add(dateParts, day);
            }

        }

        return Optional.of(new CSLDateBuilder().dateParts(dateParts).build());

    }

    private CSLType getPublicationType(String value) {
        try {
            return CSLType.fromString(typeConverter.getValue(value));
        } catch (IllegalArgumentException ex) {
            LOGGER.warn("No CSL type found by type: " + value);
            return null;
        }
    }

    /**
     * Returns the metadata field used for the CSL id variable.
     */
    public String getId() {
        return id;
    }

    /**
     * Returns the metadata field used for the CSL type variable.
     */
    public String getType() {
        return type;
    }

    /**
     * Returns the metadata field used for the CSL categories variable.
     */
    public String getCategories() {
        return categories;
    }

    /**
     * Returns the metadata field used for the CSL language variable.
     */
    public String getLanguage() {
        return language;
    }

    /**
     * Returns the metadata field used for the CSL journal abbreviation variable.
     */
    public String getJournalAbbreviation() {
        return journalAbbreviation;
    }

    /**
     * Returns the metadata field used for the CSL short title variable.
     */
    public String getShortTitle() {
        return shortTitle;
    }

    /**
     * Returns the metadata field used for the CSL author variable.
     */
    public String getAuthor() {
        return author;
    }

    /**
     * Returns the metadata field used for the CSL collection editor variable.
     */
    public String getCollectionEditor() {
        return collectionEditor;
    }

    /**
     * Returns the metadata field used for the CSL composer variable.
     */
    public String getComposer() {
        return composer;
    }

    /**
     * Returns the metadata field used for the CSL container author variable.
     */
    public String getContainerAuthor() {
        return containerAuthor;
    }

    /**
     * Returns the metadata field used for the CSL director variable.
     */
    public String getDirector() {
        return director;
    }

    /**
     * Returns the metadata field used for the CSL editor variable.
     */
    public String getEditor() {
        return editor;
    }

    /**
     * Returns the metadata field used for the CSL editorial director variable.
     */
    public String getEditorialDirector() {
        return editorialDirector;
    }

    /**
     * Returns the metadata field used for the CSL interviewer variable.
     */
    public String getInterviewer() {
        return interviewer;
    }

    /**
     * Returns the metadata field used for the CSL illustrator variable.
     */
    public String getIllustrator() {
        return illustrator;
    }

    /**
     * Returns the metadata field used for the CSL original author variable.
     */
    public String getOriginalAuthor() {
        return originalAuthor;
    }

    /**
     * Returns the metadata field used for the CSL recipient variable.
     */
    public String getRecipient() {
        return recipient;
    }

    /**
     * Returns the metadata field used for the CSL reviewed author variable.
     */
    public String getReviewedAuthor() {
        return reviewedAuthor;
    }

    /**
     * Returns the metadata field used for the CSL translator variable.
     */
    public String getTranslator() {
        return translator;
    }

    /**
     * Returns the metadata field used for the CSL accessed variable.
     */
    public String getAccessed() {
        return accessed;
    }

    /**
     * Returns the metadata field used for the CSL container variable.
     */
    public String getContainer() {
        return container;
    }

    /**
     * Returns the metadata field used for the CSL event date variable.
     */
    public String getEventDate() {
        return eventDate;
    }

    /**
     * Returns the metadata field used for the CSL issued variable.
     */
    public String getIssued() {
        return issued;
    }

    /**
     * Returns the metadata field used for the CSL original date variable.
     */
    public String getOriginalDate() {
        return originalDate;
    }

    /**
     * Returns the metadata field used for the CSL submitted variable.
     */
    public String getSubmitted() {
        return submitted;
    }

    /**
     * Returns the metadata field used for the CSL abstract variable.
     */
    public String getAbstrct() {
        return abstrct;
    }

    /**
     * Returns the metadata field used for the CSL annote variable.
     */
    public String getAnnote() {
        return annote;
    }

    /**
     * Returns the metadata field used for the CSL archive variable.
     */
    public String getArchive() {
        return archive;
    }

    /**
     * Returns the metadata field used for the CSL archive location variable.
     */
    public String getArchiveLocation() {
        return archiveLocation;
    }

    /**
     * Returns the metadata field used for the CSL archive place variable.
     */
    public String getArchivePlace() {
        return archivePlace;
    }

    /**
     * Returns the metadata field used for the CSL authority variable.
     */
    public String getAuthority() {
        return authority;
    }

    /**
     * Returns the metadata field used for the CSL call number variable.
     */
    public String getCallNumber() {
        return callNumber;
    }

    /**
     * Returns the metadata field used for the CSL chapter number variable.
     */
    public String getChapterNumber() {
        return chapterNumber;
    }

    /**
     * Returns the metadata field used for the CSL citation number variable.
     */
    public String getCitationNumber() {
        return citationNumber;
    }

    /**
     * Returns the metadata field used for the CSL citation label variable.
     */
    public String getCitationLabel() {
        return citationLabel;
    }

    /**
     * Returns the metadata field used for the CSL collection number variable.
     */
    public String getCollectionNumber() {
        return collectionNumber;
    }

    /**
     * Returns the metadata field used for the CSL collection title variable.
     */
    public String getCollectionTitle() {
        return collectionTitle;
    }

    /**
     * Returns the metadata field used for the CSL container title variable.
     */
    public CascadeMetadataRule getContainerTitle() {
        return containerTitle;
    }

    /**
     * Returns the metadata field used for the CSL container title short variable.
     */
    public String getContainerTitleShort() {
        return containerTitleShort;
    }

    /**
     * Returns the metadata field used for the CSL dimensions variable.
     */
    public String getDimensions() {
        return dimensions;
    }

    /**
     * Returns the metadata field used for the CSL DOI variable.
     */
    public String getDOI() {
        return DOI;
    }

    /**
     * Returns the metadata field used for the CSL edition variable.
     */
    public String getEdition() {
        return edition;
    }

    /**
     * Returns the metadata field used for the CSL event variable.
     */
    public String getEvent() {
        return event;
    }

    /**
     * Returns the metadata field used for the CSL event place variable.
     */
    public String getEventPlace() {
        return eventPlace;
    }

    /**
     * Returns the metadata field used for the CSL first reference note number variable.
     */
    public String getFirstReferenceNoteNumber() {
        return firstReferenceNoteNumber;
    }

    /**
     * Returns the metadata field used for the CSL genre variable.
     */
    public String getGenre() {
        return genre;
    }

    /**
     * Returns the metadata field used for the CSL ISBN variable.
     */
    public String getISBN() {
        return ISBN;
    }

    /**
     * Returns the metadata field used for the CSL ISSN variable.
     */
    public String getISSN() {
        return ISSN;
    }

    /**
     * Returns the metadata field used for the CSL issue variable.
     */
    public String getIssue() {
        return issue;
    }

    /**
     * Returns the metadata field used for the CSL jurisdiction variable.
     */
    public String getJurisdiction() {
        return jurisdiction;
    }

    /**
     * Returns the metadata field used for the CSL keyword variable.
     */
    public String getKeyword() {
        return keyword;
    }

    /**
     * Returns the metadata field used for the CSL locator variable.
     */
    public String getLocator() {
        return locator;
    }

    /**
     * Returns the metadata field used for the CSL medium variable.
     */
    public String getMedium() {
        return medium;
    }

    /**
     * Returns the metadata field used for the CSL note variable.
     */
    public String getNote() {
        return note;
    }

    /**
     * Returns the metadata field used for the CSL number variable.
     */
    public String getNumber() {
        return number;
    }

    /**
     * Returns the metadata field used for the CSL number of pages variable.
     */
    public String getNumberOfPages() {
        return numberOfPages;
    }

    /**
     * Returns the metadata field used for the CSL number of volumes variable.
     */
    public String getNumberOfVolumes() {
        return numberOfVolumes;
    }

    /**
     * Returns the metadata field used for the CSL original publisher variable.
     */
    public String getOriginalPublisher() {
        return originalPublisher;
    }

    /**
     * Returns the metadata field used for the CSL original publisher place variable.
     */
    public String getOriginalPublisherPlace() {
        return originalPublisherPlace;
    }

    /**
     * Returns the metadata field used for the CSL original title variable.
     */
    public String getOriginalTitle() {
        return originalTitle;
    }

    /**
     * Returns the metadata field used for the CSL page variable.
     */
    public String getPage() {
        return page;
    }

    /**
     * Returns the metadata field used for the CSL page first variable.
     */
    public String getPageFirst() {
        return pageFirst;
    }

    /**
     * Returns the metadata field used for the CSL PMCID variable.
     */
    public String getPMCID() {
        return PMCID;
    }

    /**
     * Returns the metadata field used for the CSL PMID variable.
     */
    public String getPMID() {
        return PMID;
    }

    /**
     * Returns the metadata field used for the CSL publisher variable.
     */
    public String getPublisher() {
        return publisher;
    }

    /**
     * Returns the metadata field used for the CSL publisher place variable.
     */
    public String getPublisherPlace() {
        return publisherPlace;
    }

    /**
     * Returns the metadata field used for the CSL references variable.
     */
    public String getReferences() {
        return references;
    }

    /**
     * Returns the metadata field used for the CSL reviewed title variable.
     */
    public String getReviewedTitle() {
        return reviewedTitle;
    }

    /**
     * Returns the metadata field used for the CSL scale variable.
     */
    public String getScale() {
        return scale;
    }

    /**
     * Returns the metadata field used for the CSL section variable.
     */
    public String getSection() {
        return section;
    }

    /**
     * Returns the metadata field used for the CSL source variable.
     */
    public String getSource() {
        return source;
    }

    /**
     * Returns the metadata field used for the CSL status variable.
     */
    public String getStatus() {
        return status;
    }

    /**
     * Returns the metadata field used for the CSL title variable.
     */
    public String getTitle() {
        return title;
    }

    /**
     * Returns the metadata field used for the CSL title short variable.
     */
    public String getTitleShort() {
        return titleShort;
    }

    /**
     * Returns the metadata field used for the CSL URL variable.
     */
    public String getURL() {
        return URL;
    }

    /**
     * Returns the metadata field used for the CSL version variable.
     */
    public String getVersion() {
        return version;
    }

    /**
     * Returns the metadata field used for the CSL volume variable.
     */
    public String getVolume() {
        return volume;
    }

    /**
     * Returns the metadata field used for the CSL year suffix variable.
     */
    public String getYearSuffix() {
        return yearSuffix;
    }

    /**
     * Sets the metadata field used for the CSL id variable.
     */
    public void setId(String id) {
        this.id = id;
    }

    /**
     * Sets the metadata field used for the CSL type variable.
     */
    public void setType(String type) {
        this.type = type;
    }

    /**
     * Sets the metadata field used for the CSL categories variable.
     */
    public void setCategories(String categories) {
        this.categories = categories;
    }

    /**
     * Sets the metadata field used for the CSL language variable.
     */
    public void setLanguage(String language) {
        this.language = language;
    }

    /**
     * Sets the metadata field used for the CSL journal abbreviation variable.
     */
    public void setJournalAbbreviation(String journalAbbreviation) {
        this.journalAbbreviation = journalAbbreviation;
    }

    /**
     * Sets the metadata field used for the CSL short title variable.
     */
    public void setShortTitle(String shortTitle) {
        this.shortTitle = shortTitle;
    }

    /**
     * Sets the metadata field used for the CSL author variable.
     */
    public void setAuthor(String author) {
        this.author = author;
    }

    /**
     * Sets the metadata field used for the CSL collection editor variable.
     */
    public void setCollectionEditor(String collectionEditor) {
        this.collectionEditor = collectionEditor;
    }

    /**
     * Sets the metadata field used for the CSL composer variable.
     */
    public void setComposer(String composer) {
        this.composer = composer;
    }

    /**
     * Sets the metadata field used for the CSL container author variable.
     */
    public void setContainerAuthor(String containerAuthor) {
        this.containerAuthor = containerAuthor;
    }

    /**
     * Sets the metadata field used for the CSL director variable.
     */
    public void setDirector(String director) {
        this.director = director;
    }

    /**
     * Sets the metadata field used for the CSL editor variable.
     */
    public void setEditor(String editor) {
        this.editor = editor;
    }

    /**
     * Sets the metadata field used for the CSL editorial director variable.
     */
    public void setEditorialDirector(String editorialDirector) {
        this.editorialDirector = editorialDirector;
    }

    /**
     * Sets the metadata field used for the CSL interviewer variable.
     */
    public void setInterviewer(String interviewer) {
        this.interviewer = interviewer;
    }

    /**
     * Sets the metadata field used for the CSL illustrator variable.
     */
    public void setIllustrator(String illustrator) {
        this.illustrator = illustrator;
    }

    /**
     * Sets the metadata field used for the CSL original author variable.
     */
    public void setOriginalAuthor(String originalAuthor) {
        this.originalAuthor = originalAuthor;
    }

    /**
     * Sets the metadata field used for the CSL recipient variable.
     */
    public void setRecipient(String recipient) {
        this.recipient = recipient;
    }

    /**
     * Sets the metadata field used for the CSL reviewed author variable.
     */
    public void setReviewedAuthor(String reviewedAuthor) {
        this.reviewedAuthor = reviewedAuthor;
    }

    /**
     * Sets the metadata field used for the CSL translator variable.
     */
    public void setTranslator(String translator) {
        this.translator = translator;
    }

    /**
     * Sets the metadata field used for the CSL accessed variable.
     */
    public void setAccessed(String accessed) {
        this.accessed = accessed;
    }

    /**
     * Sets the metadata field used for the CSL container variable.
     */
    public void setContainer(String container) {
        this.container = container;
    }

    /**
     * Sets the metadata field used for the CSL event date variable.
     */
    public void setEventDate(String eventDate) {
        this.eventDate = eventDate;
    }

    /**
     * Sets the metadata field used for the CSL issued variable.
     */
    public void setIssued(String issued) {
        this.issued = issued;
    }

    /**
     * Sets the metadata field used for the CSL original date variable.
     */
    public void setOriginalDate(String originalDate) {
        this.originalDate = originalDate;
    }

    /**
     * Sets the metadata field used for the CSL submitted variable.
     */
    public void setSubmitted(String submitted) {
        this.submitted = submitted;
    }

    /**
     * Sets the metadata field used for the CSL abstract variable.
     */
    public void setAbstrct(String abstrct) {
        this.abstrct = abstrct;
    }

    /**
     * Sets the metadata field used for the CSL annote variable.
     */
    public void setAnnote(String annote) {
        this.annote = annote;
    }

    /**
     * Sets the metadata field used for the CSL archive variable.
     */
    public void setArchive(String archive) {
        this.archive = archive;
    }

    /**
     * Sets the metadata field used for the CSL archive location variable.
     */
    public void setArchiveLocation(String archiveLocation) {
        this.archiveLocation = archiveLocation;
    }

    /**
     * Sets the metadata field used for the CSL archive place variable.
     */
    public void setArchivePlace(String archivePlace) {
        this.archivePlace = archivePlace;
    }

    /**
     * Sets the metadata field used for the CSL authority variable.
     */
    public void setAuthority(String authority) {
        this.authority = authority;
    }

    /**
     * Sets the metadata field used for the CSL call number variable.
     */
    public void setCallNumber(String callNumber) {
        this.callNumber = callNumber;
    }

    /**
     * Sets the metadata field used for the CSL chapter number variable.
     */
    public void setChapterNumber(String chapterNumber) {
        this.chapterNumber = chapterNumber;
    }

    /**
     * Sets the metadata field used for the CSL citation number variable.
     */
    public void setCitationNumber(String citationNumber) {
        this.citationNumber = citationNumber;
    }

    /**
     * Sets the metadata field used for the CSL citation label variable.
     */
    public void setCitationLabel(String citationLabel) {
        this.citationLabel = citationLabel;
    }

    /**
     * Sets the metadata field used for the CSL collection number variable.
     */
    public void setCollectionNumber(String collectionNumber) {
        this.collectionNumber = collectionNumber;
    }

    /**
     * Sets the metadata field used for the CSL collection title variable.
     */
    public void setCollectionTitle(String collectionTitle) {
        this.collectionTitle = collectionTitle;
    }

    /**
     * Sets the metadata field used for the CSL container title variable.
     */
    public void setContainerTitle(CascadeMetadataRule containerTitle) {
        this.containerTitle = containerTitle;
    }

    /**
     * Sets the metadata field used for the CSL container title short variable.
     */
    public void setContainerTitleShort(String containerTitleShort) {
        this.containerTitleShort = containerTitleShort;
    }

    /**
     * Sets the metadata field used for the CSL dimensions variable.
     */
    public void setDimensions(String dimensions) {
        this.dimensions = dimensions;
    }

    /**
     * Sets the metadata field used for the CSL DOI variable.
     */
    public void setDOI(String DOI) {
        this.DOI = DOI;
    }

    /**
     * Sets the metadata field used for the CSL edition variable.
     */
    public void setEdition(String edition) {
        this.edition = edition;
    }

    /**
     * Sets the metadata field used for the CSL event variable.
     */
    public void setEvent(String event) {
        this.event = event;
    }

    /**
     * Sets the metadata field used for the CSL event place variable.
     */
    public void setEventPlace(String eventPlace) {
        this.eventPlace = eventPlace;
    }

    /**
     * Sets the metadata field used for the CSL first reference note number variable.
     */
    public void setFirstReferenceNoteNumber(String firstReferenceNoteNumber) {
        this.firstReferenceNoteNumber = firstReferenceNoteNumber;
    }

    /**
     * Sets the metadata field used for the CSL genre variable.
     */
    public void setGenre(String genre) {
        this.genre = genre;
    }

    /**
     * Sets the metadata field used for the CSL ISBN variable.
     */
    public void setISBN(String ISBN) {
        this.ISBN = ISBN;
    }

    /**
     * Sets the metadata field used for the CSL ISSN variable.
     */
    public void setISSN(String ISSN) {
        this.ISSN = ISSN;
    }

    /**
     * Sets the metadata field used for the CSL issue variable.
     */
    public void setIssue(String issue) {
        this.issue = issue;
    }

    /**
     * Sets the metadata field used for the CSL jurisdiction variable.
     */
    public void setJurisdiction(String jurisdiction) {
        this.jurisdiction = jurisdiction;
    }

    /**
     * Sets the metadata field used for the CSL keyword variable.
     */
    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }

    /**
     * Sets the metadata field used for the CSL locator variable.
     */
    public void setLocator(String locator) {
        this.locator = locator;
    }

    /**
     * Sets the metadata field used for the CSL medium variable.
     */
    public void setMedium(String medium) {
        this.medium = medium;
    }

    /**
     * Sets the metadata field used for the CSL note variable.
     */
    public void setNote(String note) {
        this.note = note;
    }

    /**
     * Sets the metadata field used for the CSL number variable.
     */
    public void setNumber(String number) {
        this.number = number;
    }

    /**
     * Sets the metadata field used for the CSL number of pages variable.
     */
    public void setNumberOfPages(String numberOfPages) {
        this.numberOfPages = numberOfPages;
    }

    /**
     * Sets the metadata field used for the CSL number of volumes variable.
     */
    public void setNumberOfVolumes(String numberOfVolumes) {
        this.numberOfVolumes = numberOfVolumes;
    }

    /**
     * Sets the metadata field used for the CSL original publisher variable.
     */
    public void setOriginalPublisher(String originalPublisher) {
        this.originalPublisher = originalPublisher;
    }

    /**
     * Sets the metadata field used for the CSL original publisher place variable.
     */
    public void setOriginalPublisherPlace(String originalPublisherPlace) {
        this.originalPublisherPlace = originalPublisherPlace;
    }

    /**
     * Sets the metadata field used for the CSL original title variable.
     */
    public void setOriginalTitle(String originalTitle) {
        this.originalTitle = originalTitle;
    }

    /**
     * Sets the metadata field used for the CSL page variable.
     */
    public void setPage(String page) {
        this.page = page;
    }

    /**
     * Sets the metadata field used for the CSL page first variable.
     */
    public void setPageFirst(String pageFirst) {
        this.pageFirst = pageFirst;
    }

    /**
     * Sets the metadata field used for the CSL PMCID variable.
     */
    public void setPMCID(String PMCID) {
        this.PMCID = PMCID;
    }

    /**
     * Sets the metadata field used for the CSL PMID variable.
     */
    public void setPMID(String PMID) {
        this.PMID = PMID;
    }

    /**
     * Sets the metadata field used for the CSL publisher variable.
     */
    public void setPublisher(String publisher) {
        this.publisher = publisher;
    }

    /**
     * Sets the metadata field used for the CSL publisher place variable.
     */
    public void setPublisherPlace(String publisherPlace) {
        this.publisherPlace = publisherPlace;
    }

    /**
     * Sets the metadata field used for the CSL references variable.
     */
    public void setReferences(String references) {
        this.references = references;
    }

    /**
     * Sets the metadata field used for the CSL reviewed title variable.
     */
    public void setReviewedTitle(String reviewedTitle) {
        this.reviewedTitle = reviewedTitle;
    }

    /**
     * Sets the metadata field used for the CSL scale variable.
     */
    public void setScale(String scale) {
        this.scale = scale;
    }

    /**
     * Sets the metadata field used for the CSL section variable.
     */
    public void setSection(String section) {
        this.section = section;
    }

    /**
     * Sets the metadata field used for the CSL source variable.
     */
    public void setSource(String source) {
        this.source = source;
    }

    /**
     * Sets the metadata field used for the CSL status variable.
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * Sets the metadata field used for the CSL title variable.
     */
    public void setTitle(String title) {
        this.title = title;
    }

    /**
     * Sets the metadata field used for the CSL title short variable.
     */
    public void setTitleShort(String titleShort) {
        this.titleShort = titleShort;
    }

    /**
     * Sets the metadata field used for the CSL URL variable.
     */
    public void setURL(String URL) {
        this.URL = URL;
    }

    /**
     * Sets the metadata field used for the CSL version variable.
     */
    public void setVersion(String version) {
        this.version = version;
    }

    /**
     * Sets the metadata field used for the CSL volume variable.
     */
    public void setVolume(String volume) {
        this.volume = volume;
    }

    /**
     * Sets the metadata field used for the CSL year suffix variable.
     */
    public void setYearSuffix(String yearSuffix) {
        this.yearSuffix = yearSuffix;
    }

    /**
     * Sets the converter that maps the item type values to CSL types.
     */
    public void setTypeConverter(SimpleMapConverter typeConverter) {
        this.typeConverter = typeConverter;
    }

    /**
     * Returns the citation language as a CSL locale, defaulting to en-US.
     */
    public String getCitationLanguage() {
        if (StringUtils.isBlank(citationLanguage)) {
            return "en-US";
        }

        switch (citationLanguage) {
            case "fr":
            case "fr_FR":
                return "fr-FR";
            case "en":
            case "en_US":
            case "en_GB":
            default:
                return "en-US"; // Default to English if not specified
        }
    }

    /**
     * Sets the language used to render the citations.
     */
    public void setCitationLanguage(String citationLanguage) {
        this.citationLanguage = citationLanguage;
    }
}
