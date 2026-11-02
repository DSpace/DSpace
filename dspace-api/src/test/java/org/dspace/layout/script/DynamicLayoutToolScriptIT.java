/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout.script;

import static org.dspace.app.launcher.ScriptLauncher.handleScript;
import static org.dspace.app.matcher.LambdaMatcher.matches;
import static org.dspace.layout.LayoutSecurity.OWNER_ONLY;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.app.launcher.ScriptLauncher;
import org.dspace.app.scripts.handler.impl.TestDSpaceRunnableHandler;
import org.dspace.authorize.AuthorizeException;
import org.dspace.builder.DynamicLayoutBoxBuilder;
import org.dspace.builder.DynamicLayoutFieldBuilder;
import org.dspace.builder.DynamicLayoutTabBuilder;
import org.dspace.builder.EntityTypeBuilder;
import org.dspace.builder.GroupBuilder;
import org.dspace.content.EntityType;
import org.dspace.content.MetadataField;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.MetadataFieldService;
import org.dspace.eperson.Group;
import org.dspace.layout.DynamicLayoutBox;
import org.dspace.layout.DynamicLayoutBox2SecurityGroup;
import org.dspace.layout.DynamicLayoutCell;
import org.dspace.layout.DynamicLayoutField;
import org.dspace.layout.DynamicLayoutFieldBitstream;
import org.dspace.layout.DynamicLayoutRow;
import org.dspace.layout.DynamicLayoutTab;
import org.dspace.layout.DynamicLayoutTab2SecurityGroup;
import org.dspace.layout.DynamicMetadataGroup;
import org.dspace.layout.LayoutSecurity;
import org.dspace.layout.factory.DynamicLayoutServiceFactory;
import org.dspace.layout.script.service.DynamicLayoutToolValidator;
import org.dspace.layout.service.DynamicLayoutBoxService;
import org.dspace.layout.service.DynamicLayoutTabService;
import org.dspace.util.WorkbookUtils;
import org.junit.After;
import org.junit.Test;

/**
 * Integration tests for {@link DynamicLayoutToolScript}.
 *
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 *
 */
public class DynamicLayoutToolScriptIT extends AbstractIntegrationTestWithDatabase {

    private static final String BASE_XLS_DIR_PATH = "./target/testing/dspace/assetstore/layout/script";

    private DynamicLayoutTabService tabService = DynamicLayoutServiceFactory.getInstance().getTabService();

    private DynamicLayoutBoxService boxService = DynamicLayoutServiceFactory.getInstance().getBoxService();

    @After
    public void after() throws SQLException, AuthorizeException {
        context.turnOffAuthorisationSystem();
        List<DynamicLayoutTab> tabs = tabService.findAll(context);
        for (DynamicLayoutTab tab : tabs) {
            tabService.delete(context, tab);
        }
        context.restoreAuthSystemState();
    }

    /**
     * Verifies that importing a workbook whose {@code tabpolicy}/{@code boxpolicy}
     * {@code ALTERNATIVE_TO} column is populated persists the correct alternative tab/box
     * associations. {@code tabTwo}'s group policy points at {@code tabOne} and {@code boxTwo}'s at
     * {@code boxOne}.
     */
    @Test
    public void testImportWithAlternativeTabsAndBoxes() throws Exception {

        context.turnOffAuthorisationSystem();
        createEntityType("Person");
        GroupBuilder.createGroup(context)
            .withName("Researchers")
            .build();
        context.restoreAuthSystemState();

        assertThat(tabService.findAll(context), empty());

        String fileLocation = getXlsFilePath("valid-layout-with-alternative.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);
        assertThat(handler.getErrorMessages(), empty());
        assertThat(handler.getException(), nullValue());
        assertThat(handler.getWarningMessages(), empty());

        List<DynamicLayoutTab> personTabs = tabService.findByEntityType(context, "Person", null);
        DynamicLayoutTab tabTwo = findTab(personTabs, "tabTwo");

        assertThat(tabTwo.getTab2SecurityGroups(), hasSize(1));
        DynamicLayoutTab2SecurityGroup tab2SecurityGroup = tabTwo.getTab2SecurityGroups().iterator().next();
        assertThat(tab2SecurityGroup.getGroup().getName(), is("Researchers"));
        assertThat(tab2SecurityGroup.getAlternativeTab(), notNullValue());
        assertThat(tab2SecurityGroup.getAlternativeTab().getShortName(), is("tabOne"));

        List<DynamicLayoutBox> personBoxes = boxService.findByEntityType(context, "Person", null, null);
        DynamicLayoutBox boxTwo = findBox(personBoxes, "boxTwo");

        assertThat(boxTwo.getBox2SecurityGroups(), hasSize(1));
        DynamicLayoutBox2SecurityGroup box2SecurityGroup = boxTwo.getBox2SecurityGroups().iterator().next();
        assertThat(box2SecurityGroup.getGroup().getName(), is("Researchers"));
        assertThat(box2SecurityGroup.getAlternativeBox(), notNullValue());
        assertThat(box2SecurityGroup.getAlternativeBox().getShortname(), is("boxOne"));
    }

    /**
     * Verifies that importing a workbook whose {@code ALTERNATIVE_TO} column references a shortname
     * that does not exist fails with the parser's "Alternative ... not found" error and persists no
     * layout. The parser throws a {@link RuntimeException} during parse (before the previous-layout
     * cleanup), which the import script routes to {@link TestDSpaceRunnableHandler#getException()}.
     */
    @Test
    public void testImportWithUnknownAlternativeFails() throws Exception {

        context.turnOffAuthorisationSystem();
        createEntityType("Person");
        GroupBuilder.createGroup(context)
            .withName("Researchers")
            .build();
        context.restoreAuthSystemState();

        assertThat(tabService.findAll(context), empty());

        String fileLocation = getXlsFilePath("invalid-alternative-not-found.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

        Exception exception = handler.getException();
        assertThat(exception, notNullValue());
        assertThat(exception.getMessage(),
            containsString("Alternative tab not found for shortname: no-such-tab, entityType: Person"));

        // The parse failed before any layout was imported, so nothing is persisted.
        assertThat(tabService.findByEntityType(context, "Person", null), empty());
    }

    /**
     * Verifies that exporting a layout containing alternative tab/box associations writes the
     * alternative's qualified reference (scope + shortname) into the {@code tabpolicy}/{@code boxpolicy}
     * {@code ALTERNATIVE_TO} column, and that a full export/import round-trip preserves those associations.
     */
    @Test
    public void testExportImportAlternativeRoundTrip() throws Exception {

        context.turnOffAuthorisationSystem();
        EntityType personType = createEntityType("Person");
        Group researchers = GroupBuilder.createGroup(context)
            .withName("Researchers")
            .build();

        DynamicLayoutBox boxOne = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Box One")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("boxOne")
            .build();

        DynamicLayoutBox boxTwo = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Box Two")
            .withSecurity(LayoutSecurity.CUSTOM_DATA)
            .withShortname("boxTwo")
            .addBox2SecurityGroups(researchers, boxOne)
            .build();

        DynamicLayoutTab tabOne = DynamicLayoutTabBuilder.createTab(context, personType, 0)
            .withShortName("tabOne")
            .withSecurity(LayoutSecurity.ADMINISTRATOR)
            .withHeader("Tab One")
            .withLeading(true)
            .addBoxIntoNewRow(boxOne)
            .build();

        DynamicLayoutTabBuilder.createTab(context, personType, 1)
            .withShortName("tabTwo")
            .withSecurity(LayoutSecurity.CUSTOM_DATA)
            .withHeader("Tab Two")
            .withLeading(false)
            .addBoxIntoNewRow(boxTwo)
            .addTab2SecurityGroups(researchers, tabOne)
            .build();

        context.restoreAuthSystemState();

        assertThat(tabService.findAll(context), hasSize(2));

        String[] exportArgs = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler exportHandler = new TestDSpaceRunnableHandler();
        handleScript(exportArgs, ScriptLauncher.getConfig(kernelImpl), exportHandler, kernelImpl, admin);
        assertThat(exportHandler.getErrorMessages(), empty());
        assertThat(exportHandler.getException(), nullValue());

        File exportedFile = new File("dynamic-layout-tool-exported.xls");
        try {
            assertThat("The export must produce a file", exportedFile.exists(), is(true));

            try (Workbook workbook = WorkbookFactory.create(new FileInputStream(exportedFile))) {
                Sheet tabPolicy = workbook.getSheet(DynamicLayoutToolValidator.TAB_POLICY_SHEET);
                assertThat(getAlternativeTo(tabPolicy, "tabTwo"), is("Person:tabOne"));

                Sheet boxPolicy = workbook.getSheet(DynamicLayoutToolValidator.BOX_POLICY_SHEET);
                assertThat(getAlternativeTo(boxPolicy, "boxTwo"), is("Person:boxOne"));
            }

            // Re-import the exported workbook and confirm the alternatives survive the round-trip.
            String[] importArgs = new String[] { "dynamic-layout-tool", "-f", exportedFile.getAbsolutePath() };
            TestDSpaceRunnableHandler importHandler = new TestDSpaceRunnableHandler();
            handleScript(importArgs, ScriptLauncher.getConfig(kernelImpl), importHandler, kernelImpl, admin);
            assertThat(importHandler.getErrorMessages(), empty());
            assertThat(importHandler.getException(), nullValue());

            List<DynamicLayoutTab> personTabs = tabService.findByEntityType(context, "Person", null);
            DynamicLayoutTab reimportedTabTwo = findTab(personTabs, "tabTwo");
            DynamicLayoutTab2SecurityGroup tab2SecurityGroup =
                reimportedTabTwo.getTab2SecurityGroups().iterator().next();
            assertThat(tab2SecurityGroup.getAlternativeTab(), notNullValue());
            assertThat(tab2SecurityGroup.getAlternativeTab().getShortName(), is("tabOne"));

            List<DynamicLayoutBox> personBoxes = boxService.findByEntityType(context, "Person", null, null);
            DynamicLayoutBox reimportedBoxTwo = findBox(personBoxes, "boxTwo");
            DynamicLayoutBox2SecurityGroup box2SecurityGroup =
                reimportedBoxTwo.getBox2SecurityGroups().iterator().next();
            assertThat(box2SecurityGroup.getAlternativeBox(), notNullValue());
            assertThat(box2SecurityGroup.getAlternativeBox().getShortname(), is("boxOne"));
        } finally {
            exportedFile.delete();
        }
    }

    /**
     * A default tab and a filtered tab sharing the same shortname must keep their own boxes across an
     * export/import round-trip. This also covers the simpler scope-preservation case: the filtered tab
     * is still resolved by its custom filter, so a dropped filter would fail here too.
     */
    @Test
    public void testExportImportSameShortnameTabsRetainOwnBoxes() throws Exception {

        context.turnOffAuthorisationSystem();
        EntityType personType = createEntityType("Person");

        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("box")
            .build();

        DynamicLayoutTabBuilder.createTab(context, personType, 0)
            .withShortName("scopedTab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Scoped Tab")
            .withLeading(false)
            .withCustomFilter("special")
            .addBoxIntoNewRow(box)
            .build();

        DynamicLayoutBox defaultBox = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Default Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("defaultBox")
            .build();
        DynamicLayoutTabBuilder.createTab(context, personType, 1)
            .withShortName("scopedTab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Default Tab")
            .withLeading(false)
            .addBoxIntoNewRow(defaultBox)
            .build();

        context.restoreAuthSystemState();

        String[] exportArgs = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler exportHandler = new TestDSpaceRunnableHandler();
        handleScript(exportArgs, ScriptLauncher.getConfig(kernelImpl), exportHandler, kernelImpl, admin);
        assertThat(exportHandler.getErrorMessages(), empty());
        assertThat(exportHandler.getException(), nullValue());

        File exportedFile = new File("dynamic-layout-tool-exported.xls");
        try {
            assertThat("The export must produce a file", exportedFile.exists(), is(true));

            String[] importArgs = new String[] { "dynamic-layout-tool", "-f", exportedFile.getAbsolutePath() };
            TestDSpaceRunnableHandler importHandler = new TestDSpaceRunnableHandler();
            handleScript(importArgs, ScriptLauncher.getConfig(kernelImpl), importHandler, kernelImpl, admin);
            assertThat(importHandler.getErrorMessages(), empty());
            assertThat(importHandler.getException(), nullValue());

            List<DynamicLayoutTab> scopedTabs = tabService.findByEntityType(context, "Person", "special");
            assertThat(scopedTabs, hasSize(1));
            assertThat(scopedTabs.get(0).getShortName(), is("scopedTab"));
            assertThat("Scoped tab must retain only its original box", scopedTabs.get(0).getBoxes(), hasSize(1));
            assertThat(scopedTabs.get(0).getBoxes().get(0).getShortname(), is("box"));
        } finally {
            exportedFile.delete();
        }
    }

    private DynamicLayoutTab findTab(List<DynamicLayoutTab> tabs, String shortName) {
        return tabs.stream()
            .filter(tab -> shortName.equals(tab.getShortName()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Expected a tab with shortname " + shortName));
    }

    private DynamicLayoutBox findBox(List<DynamicLayoutBox> boxes, String shortname) {
        return boxes.stream()
            .filter(box -> shortname.equals(box.getShortname()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Expected a box with shortname " + shortname));
    }

    private String getAlternativeTo(Sheet sheet, String shortname) {
        return WorkbookUtils.getNotEmptyRowsSkippingHeader(sheet).stream()
            .filter(row -> shortname.equals(
                    WorkbookUtils.getCellValue(row, DynamicLayoutToolValidator.SHORTNAME_COLUMN))
                && StringUtils.isNotBlank(WorkbookUtils.getCellValue(row, DynamicLayoutToolValidator.GROUP_COLUMN)))
            .map(row -> WorkbookUtils.getCellValue(row, DynamicLayoutToolValidator.ALTERNATIVE_TO_COLUMN))
            .findFirst()
            .orElse(null);
    }

    @Test
    public void testConfigurationToolFile() throws Exception {

        context.turnOffAuthorisationSystem();
        List.of("Publication", "Person", "OrgUnit", "Patent", "Journal", "Event",
            "Equipment", "Funding", "Product", "Project").forEach(this::createEntityType);
        context.restoreAuthSystemState();

        assertThat(tabService.findAll(context), empty());

        String fileLocation = new File(getDspaceDir(),
                                       "etc/conftool/dynamic-layout-configuration.xls").getAbsolutePath();
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();
        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);
        assertThat(handler.getErrorMessages(), empty());
        assertThat(handler.getException(), nullValue());

        assertThat(tabService.findAll(context), not(empty()));

    }

    /**
     * Verifies that the export script produces a valid workbook on a clean checkout.
     */
    @Test
    public void testExportProducesValidWorkbook() throws Exception {

        context.turnOffAuthorisationSystem();
        EntityType publicationType = createEntityType("Publication");

        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, publicationType, false, false)
            .withHeader("Publication Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("publication-box")
            .withStyle("STYLE")
            .build();

        DynamicLayoutTabBuilder.createTab(context, publicationType, 0)
            .withShortName("publication-tab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Publication Tab")
            .withLeading(true)
            .addBoxIntoNewRow(box)
            .build();

        context.restoreAuthSystemState();

        assertThat(tabService.findAll(context), hasSize(1));

        String[] args = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();
        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

        assertThat(handler.getErrorMessages(), empty());
        assertThat(handler.getException(), nullValue());

        File exportedFile = new File("dynamic-layout-tool-exported.xls");
        try {
            assertThat("The export must produce a file", exportedFile.exists(), is(true));

            try (Workbook workbook = WorkbookFactory.create(new FileInputStream(exportedFile))) {
                assertThat(workbook.getSheet(DynamicLayoutToolValidator.TAB_SHEET), notNullValue());
                assertThat(workbook.getSheet(DynamicLayoutToolValidator.TAB2BOX_SHEET), notNullValue());
                assertThat(workbook.getSheet(DynamicLayoutToolValidator.BOX_SHEET), notNullValue());
                assertThat(workbook.getSheet(DynamicLayoutToolValidator.BOX2METADATA_SHEET), notNullValue());
                assertThat(workbook.getSheet(DynamicLayoutToolValidator.METADATAGROUPS_SHEET), notNullValue());
                assertThat(workbook.getSheet(DynamicLayoutToolValidator.TAB_POLICY_SHEET), notNullValue());
                assertThat(workbook.getSheet(DynamicLayoutToolValidator.BOX_POLICY_SHEET), notNullValue());
            }

            // Round trip: the exported file must be importable without errors.
            String[] importArgs = new String[] { "dynamic-layout-tool", "-f", exportedFile.getAbsolutePath() };
            TestDSpaceRunnableHandler importHandler = new TestDSpaceRunnableHandler();
            handleScript(importArgs, ScriptLauncher.getConfig(kernelImpl), importHandler, kernelImpl, admin);
            assertThat(importHandler.getErrorMessages(), empty());
            assertThat(importHandler.getException(), nullValue());

            assertThat(tabService.findAll(context), hasSize(1));

        } finally {
            exportedFile.delete();
        }

    }

    /**
     * Verifies that importing a workbook that <b>defines</b> the same box (entity + shortname) more
     * than once in the box sheet is rejected by validation and no layout is persisted.
     * <p>
     * Note: this guards the box-sheet duplicate-definition validation. It is distinct from a box
     * being <b>referenced</b> from multiple tab2box cells, which is a valid workbook and is covered
     * by {@link #testBoxReferencedFromMultipleCellsCreatesOneInstancePerReference()}.
     */
    @Test
    public void testWithDuplicateBoxDefinitions() throws Exception {

        context.turnOffAuthorisationSystem();
        createEntityType("Publication");
        context.restoreAuthSystemState();

        assertThat(tabService.findAll(context), empty());

        File duplicateBoxesFile = new File(BASE_XLS_DIR_PATH, "duplicate-boxes.xls");
        duplicateBoxesFile.getParentFile().mkdirs();

        try (Workbook workbook = new HSSFWorkbook()) {
            Sheet boxSheet = workbook.createSheet(DynamicLayoutToolValidator.BOX_SHEET);
            Row header = boxSheet.createRow(0);
            header.createCell(0).setCellValue(DynamicLayoutToolValidator.ENTITY_COLUMN);
            header.createCell(1).setCellValue(DynamicLayoutToolValidator.SHORTNAME_COLUMN);

            // Two rows defining the very same Publication:main box.
            Row first = boxSheet.createRow(1);
            first.createCell(0).setCellValue("Publication");
            first.createCell(1).setCellValue("main");

            Row second = boxSheet.createRow(2);
            second.createCell(0).setCellValue("Publication");
            second.createCell(1).setCellValue("main");

            try (FileOutputStream out = new FileOutputStream(duplicateBoxesFile)) {
                workbook.write(out);
            }
        }

        try {
            String[] args = new String[] { "dynamic-layout-tool", "-f", duplicateBoxesFile.getAbsolutePath() };
            TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

            handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

            assertThat(handler.getInfoMessages(), empty());
            assertThat(handler.getErrorMessages(),
                hasItem(startsWith("Duplicate boxes detected in 'box' sheet:")));

            // The import must have been aborted, so no layout is persisted.
            assertThat(tabService.findAll(context), empty());
        } finally {
            duplicateBoxesFile.delete();
        }
    }

    @Test
    public void testImportByNonAdminIsRejected() throws Exception {

        context.turnOffAuthorisationSystem();
        createEntityType("Person");
        context.restoreAuthSystemState();

        String fileLocation = getXlsFilePath("valid-layout-with-alternative.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, eperson);

        assertThat(handler.getException(), instanceOf(AuthorizeException.class));
        assertThat(handler.getErrorMessages(), hasItem(containsString("not eligible")));
        assertThat(tabService.findAll(context), empty());
    }

    @Test
    public void testExportByNonAdminIsRejected() throws Exception {

        String[] args = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, eperson);

        assertThat(handler.getException(), instanceOf(AuthorizeException.class));
        assertThat(handler.getErrorMessages(), hasItem(containsString("not eligible")));
    }

    @Test
    public void testImportFromCliWithoutEpersonIsRejected() throws Exception {

        String fileLocation = getXlsFilePath("valid-layout-with-alternative.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, null);

        assertThat(handler.getException(), instanceOf(AuthorizeException.class));
        assertThat(handler.getErrorMessages(), hasItem(containsString("not eligible")));
    }

    @Test
    public void testImportFromCliWithNonAdminEpersonIsRejected() throws Exception {

        context.turnOffAuthorisationSystem();
        createEntityType("Person");
        context.restoreAuthSystemState();

        String fileLocation = getXlsFilePath("valid-layout-with-alternative.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation, "-e", eperson.getEmail() };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, null);

        assertThat(handler.getException(), instanceOf(AuthorizeException.class));
        assertThat(handler.getErrorMessages(), hasItem(containsString("not eligible")));
        assertThat(tabService.findAll(context), empty());
    }

    @Test
    public void testImportFromCliWithAdminEpersonIsAllowed() throws Exception {

        context.turnOffAuthorisationSystem();
        createEntityType("Person");
        GroupBuilder.createGroup(context)
            .withName("Researchers")
            .build();
        context.restoreAuthSystemState();

        String fileLocation = getXlsFilePath("valid-layout-with-alternative.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation, "-e", admin.getEmail() };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, null);

        assertThat(handler.getException(), nullValue());
        assertThat(handler.getErrorMessages(), empty());
        assertThat(tabService.findAll(context), not(empty()));
    }

    @Test
    public void testExportFromCliWithoutEpersonIsRejected() throws Exception {

        String[] args = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, null);

        assertThat(handler.getException(), instanceOf(AuthorizeException.class));
        assertThat(handler.getErrorMessages(), hasItem(containsString("not eligible")));
    }

    @Test
    public void testExportFromCliWithNonAdminEpersonIsRejected() throws Exception {

        String[] args = new String[] { "export-dynamic-layout-tool", "-e", eperson.getEmail() };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, null);

        assertThat(handler.getException(), instanceOf(AuthorizeException.class));
        assertThat(handler.getErrorMessages(), hasItem(containsString("not eligible")));
    }

    @Test
    public void testExportFromCliWithAdminEpersonIsAllowed() throws Exception {

        String[] args = new String[] { "export-dynamic-layout-tool", "-e", admin.getEmail() };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, null);

        assertThat(handler.getException(), nullValue());
        assertThat(handler.getErrorMessages(), empty());
    }

    @Test
    public void testWithDuplicateTabDefinitions() throws Exception {

        context.turnOffAuthorisationSystem();
        createEntityType("Publication");
        context.restoreAuthSystemState();

        File duplicateTabsFile = new File(BASE_XLS_DIR_PATH, "duplicate-tabs.xls");
        duplicateTabsFile.getParentFile().mkdirs();

        try (Workbook workbook = new HSSFWorkbook()) {
            Sheet tabSheet = workbook.createSheet(DynamicLayoutToolValidator.TAB_SHEET);
            Row header = tabSheet.createRow(0);
            header.createCell(0).setCellValue(DynamicLayoutToolValidator.ENTITY_COLUMN);
            header.createCell(1).setCellValue(DynamicLayoutToolValidator.SHORTNAME_COLUMN);

            String[][] rows = { { "Publication", "main" }, { "Publication", "main" },
                { "Publication.book", "main" } };
            for (int i = 0; i < rows.length; i++) {
                Row row = tabSheet.createRow(i + 1);
                row.createCell(0).setCellValue(rows[i][0]);
                row.createCell(1).setCellValue(rows[i][1]);
            }

            try (FileOutputStream out = new FileOutputStream(duplicateTabsFile)) {
                workbook.write(out);
            }
        }

        try {
            String[] args = new String[] { "dynamic-layout-tool", "-f", duplicateTabsFile.getAbsolutePath() };
            TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

            handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

            assertThat(handler.getErrorMessages(),
                hasItem(startsWith("Duplicate tabs detected in 'tab' sheet: 'Publication:main' (rows [2, 3])")));
            assertThat(handler.getErrorMessages(),
                not(hasItem(containsString("Publication.book:main"))));
            assertThat(tabService.findAll(context), empty());
        } finally {
            duplicateTabsFile.delete();
        }
    }

    @Test
    public void testBooleanColumnsAreValidatedCaseInsensitively() throws Exception {

        context.turnOffAuthorisationSystem();
        createEntityType("Publication");
        context.restoreAuthSystemState();

        File booleanFile = new File(BASE_XLS_DIR_PATH, "boolean-values.xls");
        booleanFile.getParentFile().mkdirs();

        try (Workbook workbook = new HSSFWorkbook()) {
            Sheet tabSheet = workbook.createSheet(DynamicLayoutToolValidator.TAB_SHEET);
            Row header = tabSheet.createRow(0);
            header.createCell(0).setCellValue(DynamicLayoutToolValidator.ENTITY_COLUMN);
            header.createCell(1).setCellValue(DynamicLayoutToolValidator.SHORTNAME_COLUMN);
            header.createCell(2).setCellValue(DynamicLayoutToolValidator.LEADING_COLUMN);

            String[] values = { "Yes", "Y", "maybe" };
            for (int i = 0; i < values.length; i++) {
                Row row = tabSheet.createRow(i + 1);
                row.createCell(0).setCellValue("Publication");
                row.createCell(1).setCellValue("tab" + i);
                row.createCell(2).setCellValue(values[i]);
            }

            try (FileOutputStream out = new FileOutputStream(booleanFile)) {
                workbook.write(out);
            }
        }

        try {
            String[] args = new String[] { "dynamic-layout-tool", "-f", booleanFile.getAbsolutePath() };
            TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

            handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

            assertThat(handler.getErrorMessages(), hasItem(containsString("is not valid: maybe")));
            assertThat(handler.getErrorMessages(), not(hasItem(containsString("is not valid: Yes"))));
            assertThat(handler.getErrorMessages(), not(hasItem(containsString("is not valid: Y."))));
        } finally {
            booleanFile.delete();
        }
    }


    @Test
    public void testWithInvalidShortnames() throws Exception {

        context.turnOffAuthorisationSystem();
        createEntityType("Publication");
        context.restoreAuthSystemState();

        assertThat(tabService.findAll(context), empty());

        // Each of these contains a character that is used as a delimiter in the layout workbook
        // (':' qualified ALTERNATIVE_TO, '.' entity/customFilter and RELATION config, ',' BOXES cell,
        // '||' render field type) or is simply not allowed (space, '/').
        String[] invalidShortnames = new String[] { "bad:name", "bad.name", "bad,name", "bad||name",
            "bad name", "bad/name" };

        File invalidFile = new File(BASE_XLS_DIR_PATH, "invalid-shortnames.xls");
        invalidFile.getParentFile().mkdirs();

        try (Workbook workbook = new HSSFWorkbook()) {
            for (String sheetName : new String[] { DynamicLayoutToolValidator.TAB_SHEET,
                DynamicLayoutToolValidator.BOX_SHEET }) {
                Sheet sheet = workbook.createSheet(sheetName);
                Row header = sheet.createRow(0);
                header.createCell(0).setCellValue(DynamicLayoutToolValidator.ENTITY_COLUMN);
                header.createCell(1).setCellValue(DynamicLayoutToolValidator.SHORTNAME_COLUMN);

                for (int i = 0; i < invalidShortnames.length; i++) {
                    Row row = sheet.createRow(i + 1);
                    row.createCell(0).setCellValue("Publication");
                    row.createCell(1).setCellValue(invalidShortnames[i]);
                }
            }

            try (FileOutputStream out = new FileOutputStream(invalidFile)) {
                workbook.write(out);
            }
        }

        try {
            String[] args = new String[] { "dynamic-layout-tool", "-f", invalidFile.getAbsolutePath() };
            TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

            handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

            assertThat(handler.getInfoMessages(), empty());
            for (int i = 0; i < invalidShortnames.length; i++) {
                for (String sheetName : new String[] { DynamicLayoutToolValidator.TAB_SHEET,
                    DynamicLayoutToolValidator.BOX_SHEET }) {
                    assertThat(handler.getErrorMessages(),
                        hasItem(startsWith("The SHORTNAME value specified on the row " + (i + 1) + " of sheet "
                            + sheetName + " is not valid: " + invalidShortnames[i])));
                }
            }
            assertThat(tabService.findAll(context), empty());
        } finally {
            invalidFile.delete();
        }
    }

    /**
     * Verifies that importing a workbook that defines more than one leading tab for the same
     * entity type is rejected by validation and no layout is persisted. Only one leading tab per
     * entity type is allowed.
     * <p>
     * The {@code duplicated-tab-leading-layout.xls} fixture flags both the Person {@code details}
     * and {@code publications} tabs as leading.
     */
    @Test
    public void testWithDuplicateLeadingTabs() throws Exception {

        context.turnOffAuthorisationSystem();
        createEntityType("Publication");
        createEntityType("Person");
        GroupBuilder.createGroup(context)
            .withName("Researchers")
            .build();
        context.restoreAuthSystemState();

        assertThat(tabService.findAll(context), empty());

        String fileLocation = getXlsFilePath("duplicated-tab-leading-layout.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

        assertThat(handler.getInfoMessages(), empty());
        assertThat(handler.getErrorMessages(),
            hasItem(startsWith("The sheet tab contains more than one leading tab for entity type 'Person'")));

        // The import must have been aborted, so no layout is persisted.
        assertThat(tabService.findAll(context), empty());
    }

    /**
     * Verifies that two leading tabs declared for the <em>same</em> entity type but <em>different</em>
     * custom-filter scopes (e.g. {@code Person.book} and {@code Person.article}) are accepted: the
     * "only one leading tab" rule applies per qualified scope (entity type + custom filter), not per
     * bare entity type. The leading-tab validation keys on the full ENTITY value, so these two
     * distinct scopes each get their own leading tab and the import succeeds.
     * <p>
     * On the unpatched validator (which truncated the ENTITY value at the first {@code .} and grouped
     * both rows under {@code Person}) this import is wrongly rejected as a duplicate leading tab.
     */
    @Test
    public void testLeadingTabsForDifferentCustomFiltersAreAllowed() throws Exception {

        context.turnOffAuthorisationSystem();
        EntityType personType = createEntityType("Person");

        DynamicLayoutBox bookBox = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Book Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("bookBox")
            .build();
        DynamicLayoutTabBuilder.createTab(context, personType, 0)
            .withShortName("bookTab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Book Tab")
            .withLeading(true)
            .withCustomFilter("book")
            .addBoxIntoNewRow(bookBox)
            .build();

        DynamicLayoutBox articleBox = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Article Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("articleBox")
            .build();
        DynamicLayoutTabBuilder.createTab(context, personType, 1)
            .withShortName("articleTab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Article Tab")
            .withLeading(true)
            .withCustomFilter("article")
            .addBoxIntoNewRow(articleBox)
            .build();

        context.restoreAuthSystemState();

        assertThat(tabService.findAll(context), hasSize(2));

        String[] exportArgs = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler exportHandler = new TestDSpaceRunnableHandler();
        handleScript(exportArgs, ScriptLauncher.getConfig(kernelImpl), exportHandler, kernelImpl, admin);
        assertThat(exportHandler.getErrorMessages(), empty());
        assertThat(exportHandler.getException(), nullValue());

        File exportedFile = new File("dynamic-layout-tool-exported.xls");
        try {
            assertThat("The export must produce a file", exportedFile.exists(), is(true));

            String[] importArgs = new String[] { "dynamic-layout-tool", "-f", exportedFile.getAbsolutePath() };
            TestDSpaceRunnableHandler importHandler = new TestDSpaceRunnableHandler();
            handleScript(importArgs, ScriptLauncher.getConfig(kernelImpl), importHandler, kernelImpl, admin);

            // The two leading tabs live on different scopes, so the import must not be rejected.
            assertThat(importHandler.getErrorMessages(), empty());
            assertThat(importHandler.getException(), nullValue());

            List<DynamicLayoutTab> bookTabs = tabService.findByEntityType(context, "Person", "book");
            assertThat(bookTabs, hasSize(1));
            assertThat(bookTabs.get(0).getShortName(), is("bookTab"));
            assertThat(bookTabs.get(0).isLeading(), is(true));

            List<DynamicLayoutTab> articleTabs = tabService.findByEntityType(context, "Person", "article");
            assertThat(articleTabs, hasSize(1));
            assertThat(articleTabs.get(0).getShortName(), is("articleTab"));
            assertThat(articleTabs.get(0).isLeading(), is(true));
        } finally {
            exportedFile.delete();
        }
    }

    /**
     * Verifies that when a box shortname is referenced from multiple cells (i.e. multiple box
     * instances share the same entity + shortname), the export writes a single box row and keeps
     * a tab2box reference for each cell. This is the export-side de-duplication that prevents box
     * rows from multiplying over export/import cycles.
     */
    @Test
    public void testExportImportMetadataGroupRoundTrip() throws Exception {

        MetadataFieldService metadataFieldService = ContentServiceFactory.getInstance().getMetadataFieldService();

        context.turnOffAuthorisationSystem();
        EntityType publicationType = createEntityType("Publication");

        MetadataField contributor =
            metadataFieldService.findByElement(context, "dc", "contributor", null);
        MetadataField author = metadataFieldService.findByElement(context, "dc", "contributor", "author");
        MetadataField other = metadataFieldService.findByElement(context, "dc", "contributor", "other");

        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, publicationType, false, false)
            .withHeader("Contributors")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("contributors")
            .build();

        List<MetadataField> nested = new ArrayList<>();
        nested.add(author);
        nested.add(other);
        DynamicLayoutField field = DynamicLayoutFieldBuilder.createMetadataField(context, contributor, 0, 0)
            .withLabel("Contributors")
            .withRendering("table")
            .withLabelAsHeading(false)
            .withValuesInline(false)
            .withBox(box)
            .withNestedField(nested)
            .build();
        box.addLayoutField(field);

        DynamicLayoutTabBuilder.createTab(context, publicationType, 0)
            .withShortName("main")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Main")
            .withLeading(true)
            .addBoxIntoNewRow(box)
            .build();
        context.restoreAuthSystemState();

        String[] exportArgs = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler exportHandler = new TestDSpaceRunnableHandler();
        handleScript(exportArgs, ScriptLauncher.getConfig(kernelImpl), exportHandler, kernelImpl, admin);
        assertThat(exportHandler.getErrorMessages(), empty());
        assertThat(exportHandler.getException(), nullValue());

        File exportedFile = new File("dynamic-layout-tool-exported.xls");
        try {
            assertThat("The export must produce a file", exportedFile.exists(), is(true));

            try (Workbook workbook = WorkbookFactory.create(new FileInputStream(exportedFile))) {
                Sheet groups = workbook.getSheet(DynamicLayoutToolValidator.METADATAGROUPS_SHEET);
                assertThat(groups.getLastRowNum(), is(2));
            }

            String[] importArgs = new String[] { "dynamic-layout-tool", "-f", exportedFile.getAbsolutePath() };
            TestDSpaceRunnableHandler importHandler = new TestDSpaceRunnableHandler();
            handleScript(importArgs, ScriptLauncher.getConfig(kernelImpl), importHandler, kernelImpl, admin);
            assertThat(importHandler.getErrorMessages(), empty());
            assertThat(importHandler.getException(), nullValue());

            DynamicLayoutBox reimportedBox =
                findBox(boxService.findByEntityType(context, "Publication", null, null), "contributors");
            DynamicLayoutField reimportedField = reimportedBox.getLayoutFields().get(0);
            assertThat(reimportedField.getDynamicMetadataGroupList(), hasSize(2));
            assertThat(reimportedField.getDynamicMetadataGroupList().get(0).getMetadataField().toString('.'),
                is("dc.contributor.author"));
            assertThat(reimportedField.getDynamicMetadataGroupList().get(1).getMetadataField().toString('.'),
                is("dc.contributor.other"));
        } finally {
            exportedFile.delete();
        }
    }

    @Test
    public void testExportDeduplicatesSharedBox() throws Exception {

        context.turnOffAuthorisationSystem();
        EntityType publicationType = createEntityType("Publication");

        DynamicLayoutBox firstBox = DynamicLayoutBoxBuilder.createBuilder(context, publicationType, false, false)
            .withHeader("Shared Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("shared-box")
            .build();

        DynamicLayoutBox secondBox = DynamicLayoutBoxBuilder.createBuilder(context, publicationType, false, false)
            .withHeader("Shared Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("shared-box")
            .build();

        DynamicLayoutTabBuilder.createTab(context, publicationType, 0)
            .withShortName("publication-tab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Publication Tab")
            .withLeading(true)
            .addBoxIntoNewRow(firstBox)
            .addBoxIntoNewRow(secondBox)
            .build();

        context.restoreAuthSystemState();

        assertThat(tabService.findAll(context), hasSize(1));

        String[] args = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();
        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

        assertThat(handler.getErrorMessages(), empty());
        assertThat(handler.getException(), nullValue());

        File exportedFile = new File("dynamic-layout-tool-exported.xls");
        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(exportedFile))) {

            Sheet boxSheet = workbook.getSheet(DynamicLayoutToolValidator.BOX_SHEET);
            long sharedBoxRows = countRows(boxSheet, DynamicLayoutToolValidator.SHORTNAME_COLUMN, "shared-box");
            assertThat("The box must be exported only once", sharedBoxRows, is(1L));

            Sheet tab2boxSheet = workbook.getSheet(DynamicLayoutToolValidator.TAB2BOX_SHEET);
            long references = countBoxesReferences(tab2boxSheet, "shared-box");
            assertThat("Each cell must keep its own reference to the box", references, is(2L));

        } finally {
            exportedFile.delete();
        }
    }

    private long countRows(Sheet sheet, String headerName, String value) {
        return WorkbookUtils.getNotEmptyRowsSkippingHeader(sheet).stream()
            .map(row -> WorkbookUtils.getCellValue(row, headerName))
            .filter(value::equals)
            .count();
    }

    private long countBoxesReferences(Sheet sheet, String boxShortname) {
        return WorkbookUtils.getNotEmptyRowsSkippingHeader(sheet).stream()
            .map(row -> WorkbookUtils.getCellValue(row, DynamicLayoutToolValidator.BOXES_COLUMN))
            .filter(boxes -> boxes != null && List.of(boxes.split(","))
                .stream().map(String::trim).anyMatch(boxShortname::equals))
            .count();
    }

    /**
     * Reproduces the reviewer's scenario: a box defined once but <b>referenced from multiple
     * tab2box cells</b>. This is a valid workbook (export writes a single box row plus one
     * tab2box reference per cell), but on import the parser builds a new {@link DynamicLayoutBox}
     * instance per reference, so a single logical box becomes multiple persisted rows that share
     * the same entity + shortname.
     * <p>
     * The test performs a full export/import round-trip and documents the current behavior:
     * the box is persisted once per tab2box reference.
     */
    @Test
    public void testBoxReferencedFromMultipleCellsCreatesOneInstancePerReference() throws Exception {

        context.turnOffAuthorisationSystem();
        EntityType publicationType = createEntityType("Publication");

        // A single logical box referenced from two different cells of the same tab.
        DynamicLayoutBox firstReference = DynamicLayoutBoxBuilder
            .createBuilder(context, publicationType, false, false)
            .withHeader("Shared Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("shared-box")
            .build();

        DynamicLayoutBox secondReference = DynamicLayoutBoxBuilder
            .createBuilder(context, publicationType, false, false)
            .withHeader("Shared Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("shared-box")
            .build();

        DynamicLayoutTabBuilder.createTab(context, publicationType, 0)
            .withShortName("publication-tab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Publication Tab")
            .withLeading(true)
            .addBoxIntoNewRow(firstReference)
            .addBoxIntoNewRow(secondReference)
            .build();

        context.restoreAuthSystemState();

        // Export the layout: this produces one box row and two tab2box references to "shared-box".
        String[] exportArgs = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler exportHandler = new TestDSpaceRunnableHandler();
        handleScript(exportArgs, ScriptLauncher.getConfig(kernelImpl), exportHandler, kernelImpl, admin);
        assertThat(exportHandler.getErrorMessages(), empty());
        assertThat(exportHandler.getException(), nullValue());

        File exportedFile = new File("dynamic-layout-tool-exported.xls");
        try {
            // Re-import the exported workbook (cleanUpLayout wipes the previous layout first).
            String[] importArgs = new String[] { "dynamic-layout-tool", "-f", exportedFile.getAbsolutePath() };
            TestDSpaceRunnableHandler importHandler = new TestDSpaceRunnableHandler();
            handleScript(importArgs, ScriptLauncher.getConfig(kernelImpl), importHandler, kernelImpl, admin);
            assertThat(importHandler.getErrorMessages(), empty());
            assertThat(importHandler.getException(), nullValue());

            // Count the persisted boxes sharing the entity + shortname.
            long sharedBoxInstances = boxService.findByEntityType(context, "Publication", null, null).stream()
                .filter(box -> "shared-box".equals(box.getShortname()))
                .count();

            // Current behavior: the parser creates one instance per tab2box reference, so a box
            // referenced from two cells is persisted twice under the same shortname.
            assertThat("A box referenced from multiple cells is currently persisted once per reference",
                sharedBoxInstances, is(2L));
        } finally {
            exportedFile.delete();
        }
    }

    @Test
    public void testWithEmptyFile() throws InstantiationException, IllegalAccessException {

        String fileLocation = getXlsFilePath("empty.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);
        assertThat(handler.getInfoMessages(), empty());
        assertThat(handler.getWarningMessages(), empty());

        List<String> errorMessages = handler.getErrorMessages();
        assertThat(errorMessages, hasSize(8));
        assertThat(errorMessages, containsInAnyOrder(
            "The tab sheet is missing",
            "The box sheet is missing",
            "The tab2box sheet is missing",
            "The box2metadata sheet is missing",
            "The metadatagroups sheet is missing",
            "The box2metrics sheet is missing",
            "The boxpolicy sheet is missing",
            "The tabpolicy sheet is missing"));
    }

    @Test
    public void testWithEmptySheetsFile() throws InstantiationException, IllegalAccessException {

        String fileLocation = getXlsFilePath("empty-sheets.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);
        assertThat(handler.getInfoMessages(), empty());
        assertThat(handler.getWarningMessages(), empty());

        List<String> errorMessages = handler.getErrorMessages();
        assertThat(errorMessages, hasSize(44));
        assertThat(errorMessages, containsInAnyOrder(
            "The sheet tab has no ENTITY column",
            "The sheet tab has no LEADING column",
            "The sheet tab has no PRIORITY column",
            "The sheet tab has no SECURITY column",
            "The sheet tab has no SHORTNAME column",
            "The sheet tab has no LABEL column",
            "The sheet box has no TYPE column",
            "The sheet box has no ENTITY column",
            "The sheet box has no COLLAPSED column",
            "The sheet box has no CONTAINER column",
            "The sheet box has no MINOR column",
            "The sheet box has no SECURITY column",
            "The sheet box has no SHORTNAME column",
            "The sheet tab2box has no ENTITY column",
            "The sheet tab2box has no TAB column",
            "The sheet tab2box has no BOXES column",
            "The sheet tab2box has no ROW_STYLE column",
            "The sheet box2metadata has no ROW column",
            "The sheet box2metadata has no CELL column",
            "The sheet box2metadata has no LABEL_AS_HEADING column",
            "The sheet box2metadata has no VALUES_INLINE column",
            "The sheet box2metadata has no BUNDLE column",
            "The sheet box2metadata has no VALUE column",
            "The sheet box2metadata has no ROW_STYLE column",
            "The sheet box2metadata has no FIELDTYPE column",
            "The sheet box2metadata has no METADATA column",
            "The sheet box2metadata has no ENTITY column",
            "The sheet box2metadata has no BOX column",
            "The sheet metadatagroups has no ENTITY column",
            "The sheet metadatagroups has no METADATA column",
            "The sheet metadatagroups has no PARENT column",
            "The sheet boxpolicy has no METADATA column",
            "The sheet boxpolicy has no ENTITY column",
            "The sheet boxpolicy has no SHORTNAME column",
            "The sheet tabpolicy has no METADATA column",
            "The sheet tabpolicy has no ENTITY column",
            "The sheet tabpolicy has no SHORTNAME column",
            "The sheet tabpolicy has no GROUP column",
            "The sheet boxpolicy has no GROUP column",
            "The sheet box2metadata has no RENDERING column",
            "The sheet metadatagroups has no RENDERING column",
            "The sheet box2metrics has no ENTITY column",
            "The sheet box2metrics has no BOX column",
            "The sheet box2metrics has no METRIC_TYPE column"));
    }

    @Test
    public void testWithInvalidFile() throws InstantiationException, IllegalAccessException {

        context.turnOffAuthorisationSystem();
        createEntityType("Person");
        context.restoreAuthSystemState();

        String fileLocation = getXlsFilePath("invalid-tabs.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);
        assertThat(handler.getInfoMessages(), empty());
        assertThat(handler.getWarningMessages(), empty());

        List<String> errorMessages = handler.getErrorMessages();
        assertThat(errorMessages, containsInAnyOrder(
            "The tab contains an unknown entity type 'Publication' at row 3",
            "The LEADING value specified on the row 2 of sheet tab is not valid: u. Allowed values: [yes, y, no, n]",
            "The SECURITY value specified on the row 1 of sheet tab is not valid: INVALID. Allowed values: "
                + DynamicLayoutToolValidator.ALLOWED_SECURITY_VALUES.toString(),
            "The sheet box contains an invalid type UNKNOWN at row 3",
            "The box contains an unknown entity type 'Publication' at row 5",
            "The box contains an unknown entity type 'Publication' at row 6",
            "The COLLAPSED value specified on the row 3 of sheet box is not valid: a. Allowed values: [yes, y, no, n]",
            "The COLLAPSED value specified on the row 5 of sheet box is empty. Allowed values: [yes, y, no, n]",
            "The CONTAINER value specified on the row 5 of sheet box is not valid: z. Allowed values: [yes, y, no, n]",
            "The MINOR value specified on the row 1 of sheet box is not valid: b. Allowed values: [yes, y, no, n]",
            "The SECURITY value specified on the row 5 of sheet box is not valid: INVALID. Allowed values: "
                + DynamicLayoutToolValidator.ALLOWED_SECURITY_VALUES.toString(),
            "The Tab with name unkownTab and entity type Person in the row 1 of sheet tab2box"
                + " is not present in the tab sheet",
            "The Box with name unknownBox1 and entity type Person in the row 4 of sheet tab2box"
                + " is not present in the box sheet",
            "The Box with name unknownBox2 and entity type Publication in the row 6 of sheet tab2box"
                + " is not present in the box sheet",
            "The Box with name unknownBox3 and entity type Publication in the row 7 of sheet tab2box"
                + " is not present in the box sheet",
            "Row style conflict between rows 3 and rows [4] of sheet tab2box",
            "The ROW value specified on the row 3 of sheet box2metadata is not valid: X. "
                + "Allowed values: integer values",
            "The CELL value specified on the row 6 of sheet box2metadata is not valid: Y. "
                + "Allowed values: integer values",
            "The LABEL_AS_HEADING value specified on the row 6 of sheet box2metadata is not valid: a. "
                + "Allowed values: [yes, y, no, n]",
            "The VALUES_INLINE value specified on the row 7 of sheet box2metadata is not valid: invalid. "
                + "Allowed values: [yes, y, no, n]",
            "The box2metadata contains an unknown field type INVALID_TYPE at row 2",
            "The box2metadata contains an empty field type at row 3",
            "The box2metadata contains an empty field type at row 4",
            "The box2metadata contains a METADATA field METADATA with BUNDLE or VALUE set at row 5",
            "The box2metadata contains a METADATA field METADATA with BUNDLE or VALUE set at row 9",
            "The box2metadata contains a METADATA field METADATA with BUNDLE or VALUE set at row 11",
            "The box2metadata contains a BITSTREAM field  without BUNDLE at row 13",
            "The box2metadata contains an unknown metadata field invalid.metadata.field at row 7",
            "The box with name unknown and entity type Publication in the row 10 of sheet box2metadata"
                + " is not present in the box sheet",
            "The sheet boxpolicy has no GROUP column",
            "The sheet tabpolicy has no GROUP column",
            "The sheet box2metadata contains an invalid RENDERING type at row 3: "
                + "Rendering named thumbnail is not supported by field type 'METADATA'"));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testWithValidLayout() throws InstantiationException, IllegalAccessException, SQLException {
        context.turnOffAuthorisationSystem();
        createEntityType("Publication");
        createEntityType("Person");
        GroupBuilder.createGroup(context)
            .withName("Researchers")
            .build();
        context.restoreAuthSystemState();

        String fileLocation = getXlsFilePath("valid-layout-with-3-tabs.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);
        assertThat(handler.getErrorMessages(), empty());
        assertThat(handler.getException(), nullValue());
        assertThat(handler.getWarningMessages(), empty());

        List<String> infoMessages = handler.getInfoMessages();
        assertThat(infoMessages, hasSize(6));
        assertThat(infoMessages.get(0), containsString("The given workbook is valid. Proceed with the import"));
        assertThat(infoMessages.get(1), containsString("The workbook has been parsed correctly, "
            + "found 3 tabs to import"));
        assertThat(infoMessages.get(2), containsString("Proceed with the clearing of the previous layout"));
        assertThat(infoMessages.get(3), containsString("Found 0 tabs to delete"));
        assertThat(infoMessages.get(4), containsString("The previous layout has been deleted, "
            + "proceed with the import of the new configuration"));
        assertThat(infoMessages.get(5), containsString("Import completed successfully"));

        assertThat(tabService.findAll(context), hasSize(3));

        List<DynamicLayoutTab> personTabs = tabService.findByEntityType(context, "Person", null);
        assertThat(personTabs, hasSize(2));

        DynamicLayoutTab firstPersonTab = personTabs.get(0);
        assertThatTabHas(firstPersonTab, "details", "Person", "Profile", 1, 0, false, 0, LayoutSecurity.PUBLIC);

        DynamicLayoutRow firstPersonTabRow = firstPersonTab.getRows().get(0);
        assertThat(firstPersonTabRow.getStyle(), is("person-details-style"));
        assertThat(firstPersonTabRow.getCells(), hasSize(1));

        DynamicLayoutCell firstPersonTabCell = firstPersonTabRow.getCells().get(0);
        assertThat(firstPersonTabCell.getStyle(), nullValue());
        assertThat(firstPersonTabCell.getBoxes(), hasSize(2));

        DynamicLayoutBox profileBox = firstPersonTabCell.getBoxes().get(0);
        assertThatBoxHas(profileBox, "researcherprofile", "METADATA", "Person", "Profile", 6,
            0, false, false, false, "profile-style", LayoutSecurity.PUBLIC);

        List<DynamicLayoutField> profileFields = profileBox.getLayoutFields();

        DynamicLayoutField profilePicture = profileFields.get(0);
        assertThatBitstreamFieldHas(profilePicture, null, "row", null, 1, 1, 0, "thumbnail", 0,
            "dc.type", "font-weight-bold col-4", null, false, false, "ORIGINAL", "personal picture");

        DynamicLayoutField profileTitle = profileFields.get(1);
        assertThatMetadataFieldHas(profileTitle, "Preferred name", "row", "title-cell-style", 1, 2, 1, null, 0,
            "dc.title", "font-weight-bold", "bold", false, false);

        DynamicLayoutField profileName = profileFields.get(2);
        assertThatMetadataFieldHas(profileName, "Official Name", "row", null, 1, 2, 2, null, 0,
            "crisrp.name", null, null, false, true);

        DynamicLayoutField profileEmail = profileFields.get(3);
        assertThatMetadataFieldHas(profileEmail, "Email", "row", null, 1, 2, 3, "dynamicref.email", 0,
            "person.email", null, null, true, true);

        DynamicLayoutField profileDescription = profileFields.get(4);
        assertThatMetadataFieldHas(profileDescription, "Biography", "row", null, 2, 1, 4, "longtext", 0,
            "dc.description.abstract", null, null, false, false);

        DynamicLayoutField profileAffiliation = profileFields.get(5);
        assertThatMetadataFieldHas(profileAffiliation, "Affiliation", "row", null, 3, 1, 5, "table", 2,
            "oairecerif.person.affiliation", null, null, false, false);

        DynamicMetadataGroup profileNestedAffiliationRole = profileAffiliation.getDynamicMetadataGroupList().get(0);
        assertThat(profileNestedAffiliationRole.getLabel(), is("Role"));
        assertThat(profileNestedAffiliationRole.getMetadataField().toString('.'), is("oairecerif.affiliation.role"));
        assertThat(profileNestedAffiliationRole.getPriority(), is(0));
        assertThat(profileNestedAffiliationRole.getRendering(), is("text"));
        assertThat(profileNestedAffiliationRole.getStyleLabel(), is("col"));
        assertThat(profileNestedAffiliationRole.getStyleValue(), is("col"));

        DynamicMetadataGroup profileNestedAffiliation = profileAffiliation.getDynamicMetadataGroupList().get(1);
        assertThat(profileNestedAffiliation.getLabel(), is("Organisation"));
        assertThat(profileNestedAffiliation.getMetadataField().toString('.'), is("oairecerif.person.affiliation"));
        assertThat(profileNestedAffiliation.getPriority(), is(1));
        assertThat(profileNestedAffiliation.getRendering(), is("dynamicref"));
        assertThat(profileNestedAffiliation.getStyleLabel(), is("label-style"));
        assertThat(profileNestedAffiliation.getStyleValue(), is("value-style"));

        DynamicLayoutBox profileSecuredBox = firstPersonTabCell.getBoxes().get(1);
        assertThatBoxHas(profileSecuredBox, "secured", "METADATA", "Person", "Secured infos", 1,
            0, false, false, true, null, LayoutSecurity.OWNER_ONLY);
        assertThat(profileSecuredBox.getLayoutFields().get(0).getMetadataField().toString('.'),
            is("oairecerif.person.gender"));

        DynamicLayoutTab secondPersonTab = personTabs.get(1);
        assertThatTabHas(secondPersonTab, "publications", "Person", "Publications", 2, 1, false, 2, OWNER_ONLY);
        assertThat(secondPersonTab.getMetadataSecurityFields(),
            contains(matches(metadataField -> metadataField.toString('.').equals("dspace.policy.eperson"))));

        DynamicLayoutRow secondPersonTabFirstRow = secondPersonTab.getRows().get(0);
        assertThat(secondPersonTabFirstRow.getStyle(), nullValue());
        assertThat(secondPersonTabFirstRow.getCells(), hasSize(1));
        assertThat(secondPersonTabFirstRow.getCells().get(0).getStyle(), nullValue());
        assertThat(secondPersonTabFirstRow.getCells().get(0).getBoxes(), hasSize(1));

        DynamicLayoutBox profileNameCardBox = secondPersonTabFirstRow.getCells().get(0).getBoxes().get(0);
        assertThatBoxHas(profileNameCardBox, "namecard", "METADATA", "Person", "Person", 2,
            0, true, false, false, null, LayoutSecurity.PUBLIC);

        DynamicLayoutRow secondPersonTabSecondRow = secondPersonTab.getRows().get(1);
        assertThat(secondPersonTabSecondRow.getStyle(), is("person-pub-style"));
        assertThat(secondPersonTabSecondRow.getCells(), hasSize(1));

        DynamicLayoutCell secondPersonTabSecondRowCell = secondPersonTabSecondRow.getCells().get(0);
        assertThat(secondPersonTabSecondRowCell.getStyle(), nullValue());
        assertThat(secondPersonTabSecondRowCell.getBoxes(), hasSize(1));

        DynamicLayoutBox profileResearchoutputsBox = secondPersonTabSecondRowCell.getBoxes().get(0);
        assertThatBoxHas(profileResearchoutputsBox, "researchoutputs", "RELATION", "Person", "Publications", 0,
            1, false, false, true, "researchoutputs-style", LayoutSecurity.PUBLIC);
        assertThat(profileResearchoutputsBox.getGroupSecurityFields(),
                   contains(matches(groupField -> groupField.getName().equals("Researchers"))));

        List<DynamicLayoutTab> publicationTabs = tabService.findByEntityType(context, "Publication", null);
        assertThat(publicationTabs, hasSize(1));

        DynamicLayoutTab publicationTab = publicationTabs.get(0);
        assertThatTabHas(publicationTab, "details", "Publication", "Details", 1, 1, true, 0,
            LayoutSecurity.CUSTOM_DATA_AND_ADMINISTRATOR);
        assertThat(publicationTab.getGroupSecurityFields(),
                   contains(matches(groupField -> groupField.getName().equals("Researchers"))));

        DynamicLayoutRow publicationTabRow = publicationTab.getRows().get(0);
        assertThat(publicationTabRow.getStyle(), is("test-style"));
        assertThat(publicationTabRow.getCells(), hasSize(2));

        DynamicLayoutCell publicationTabFirstCell = publicationTabRow.getCells().get(0);
        assertThat(publicationTabFirstCell.getStyle(), nullValue());
        assertThat(publicationTabFirstCell.getBoxes(), hasSize(1));

        DynamicLayoutBox publicationDetailsBox = publicationTabFirstCell.getBoxes().get(0);
        assertThatBoxHas(publicationDetailsBox, "details", "METADATA", "Publication", "Details", 4, 0,
            true, false, true, null, LayoutSecurity.PUBLIC);

        DynamicLayoutField publicationTitleField = publicationDetailsBox.getLayoutFields().get(0);
        assertThatMetadataFieldHas(publicationTitleField, "Title", "container row", null, 1, 1, 0, null,
            0, "dc.title", null, null, false, false);

        DynamicLayoutField publicationIsPartOfField = publicationDetailsBox.getLayoutFields().get(1);
        assertThatMetadataFieldHas(publicationIsPartOfField, "Journal", "container row", null, 1, 2, 1, null,
            0, "dc.relation.ispartof", null, null, false, false);

        DynamicLayoutField publicationAuthorsField = publicationDetailsBox.getLayoutFields().get(2);
        assertThatMetadataFieldHas(publicationAuthorsField, "Author(s)", "container row", null, 2, 1, 2, "inline",
            2, "dc.contributor.author", null, null, false, false);

        DynamicLayoutField publicationAttachmentField = publicationDetailsBox.getLayoutFields().get(3);
        assertThatBitstreamFieldHas(publicationAttachmentField, "File(s)", "container row", null, 7, 1, 3,
            "attachment", 0, null, "font-weight-bold col-4", null, false, false, "ORIGINAL", null);

        DynamicLayoutCell publicationTabSecondCell = publicationTabRow.getCells().get(1);
        assertThat(publicationTabSecondCell.getStyle(), is("cell-1-style"));
        assertThat(publicationTabSecondCell.getBoxes(), hasSize(1));

        DynamicLayoutBox publicationMetricsBox = publicationTabSecondCell.getBoxes().get(0);
        assertThatBoxHas(publicationMetricsBox, "metrics", "METRICS", "Publication", "Metrics", 0, 2,
            false, true, true, null, LayoutSecurity.CUSTOM_DATA);
        assertThat(publicationMetricsBox.getMetric2box(), containsInAnyOrder(
            matches(metric -> metric.getType().equals("scopusCitation")),
            matches(metric -> metric.getType().equals("wosCitation"))));
    }

    @Test
    public void testWithMissingMandatoryMetadataFields() throws InstantiationException, IllegalAccessException {

        context.turnOffAuthorisationSystem();
        createEntityType("Person");
        context.restoreAuthSystemState();

        String fileLocation = getXlsFilePath("missing-mandatory-metadata-fields.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);
        assertThat(handler.getInfoMessages(), empty());
        assertThat(handler.getWarningMessages(), empty());

        List<String> errorMessages = handler.getErrorMessages();
        assertThat(errorMessages, hasSize(5));
        assertThat(errorMessages, containsInAnyOrder(
            "The box2metadata contains an empty metadata field at row 3",
            "The box2metadata contains an empty metadata field at row 6",
            "The metadatagroups contains an empty metadata field at row 2",
            "The boxpolicy at row 1 contains invalid values for METADATA/GROUP column.",
            "The tabpolicy at row 0 contains invalid values for METADATA/GROUP column."));
    }

    @Test
    public void testWithMissingGroupColumn() throws InstantiationException, IllegalAccessException {
        String fileLocation = getXlsFilePath("missing-group-column.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

        List<String> errorMessages = handler.getErrorMessages();
        assertThat(errorMessages, hasItems(
            "The sheet boxpolicy has no GROUP column",
            "The sheet tabpolicy has no GROUP column"));
    }

    /*
     * Each row must contain ONE value for METADATA column OR GROUP column.
     * Both values missing or both values present is considered invalid.
     */
    @Test
    public void testWithIllegalMetadataAndGroupValues() throws InstantiationException, IllegalAccessException {
        context.turnOffAuthorisationSystem();
        createEntityType("Publication");
        createEntityType("Person");
        context.restoreAuthSystemState();

        String fileLocation = getXlsFilePath("invalid-metadata-and-group-column.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

        List<String> errorMessages = handler.getErrorMessages();
        assertThat(errorMessages, containsInAnyOrder(
            "The boxpolicy at row 2 contains invalid values for METADATA/GROUP column.",
            "The tabpolicy at row 0 contains invalid values for METADATA/GROUP column."));
    }

    /*
     * Test for group validation, the 'xls' file contains a group value
     * that does not exist.
     */
    @Test
    public void testWithInvalidGroupValue() throws InstantiationException, IllegalAccessException {
        context.turnOffAuthorisationSystem();
        createEntityType("Publication");
        createEntityType("Person");
        context.restoreAuthSystemState();

        String fileLocation = getXlsFilePath("invalid-group-value.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

        List<String> errorMessages = handler.getErrorMessages();
        assertThat(errorMessages, containsInAnyOrder(
            "The boxpolicy contains an unknown group field: 'Researchers' at row 2",
            "The tabpolicy contains an unknown group field: 'Researchers' at row 0"));
    }

    @Test
    public void testWithOrphanMetadataGroup() throws InstantiationException, IllegalAccessException {
        context.turnOffAuthorisationSystem();
        createEntityType("Publication");
        createEntityType("Person");
        GroupBuilder.createGroup(context)
            .withName("Researchers")
            .build();
        context.restoreAuthSystemState();

        String fileLocation = getXlsFilePath("invalid-orphan-metadata-group.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);

        List<String> errorMessages = handler.getErrorMessages();
        assertThat(errorMessages, containsInAnyOrder(
            "The metadata group with parent dc.title and entity type Person has no matching METADATAGROUP field in "
                + "the box2metadata sheet and would be silently dropped on import"));
    }

    private void assertThatBitstreamFieldHas(DynamicLayoutField field, String label, String rowStyle, String cellStyle,
        int row, int cell, int priority, String rendering, int metadataGroupSize, String metadataField,
        String labelStyle, String valueStyle, boolean labelAsHeading, boolean valuesInline, String bundle,
        String value) {

        assertThat(field, instanceOf(DynamicLayoutFieldBitstream.class));
        assertThat(((DynamicLayoutFieldBitstream) field).getBundle(), is(bundle));
        assertThat(((DynamicLayoutFieldBitstream) field).getMetadataValue(), is(value));
        assertThatFieldHas(field, label, rowStyle, cellStyle, row, cell, priority, rendering, metadataGroupSize,
            metadataField, labelStyle, valueStyle, labelAsHeading, valuesInline);

    }

    @Test
    public void testOldLayoutCleanup() throws Exception {

        context.turnOffAuthorisationSystem();

        EntityType publicationType = createEntityType("Publication");
        createEntityType("Person");

        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, publicationType, false, false)
            .withHeader("New Box Header - priority")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("Shortname")
            .withStyle("STYLE")
            .build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, publicationType, 0)
            .withShortName("New Tab shortname")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .withLeading(true)
            .addBoxIntoNewRow(box)
            .build();

        GroupBuilder.createGroup(context)
            .withName("Researchers")
            .build();

        context.restoreAuthSystemState();

        assertThat(tabService.findAll(context), hasSize(1));

        String fileLocation = getXlsFilePath("valid-layout-with-3-tabs.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);
        assertThat(handler.getErrorMessages(), empty());
        assertThat(handler.getException(), nullValue());
        assertThat(handler.getWarningMessages(), empty());

        assertThat(tabService.findAll(context), hasSize(3));
        assertThat(context.reloadEntity(tab), nullValue());
        assertThat(context.reloadEntity(box), nullValue());

    }

    @Test
    public void testNoCleanUpOccursIfNewLayoutIsInvalid() throws Exception {

        context.turnOffAuthorisationSystem();

        EntityType publicationType = createEntityType("Publication");
        createEntityType("Person");

        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, publicationType, false, false)
            .withHeader("New Box Header - priority")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("Shortname")
            .withStyle("STYLE")
            .build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, publicationType, 0)
            .withShortName("New Tab shortname")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("New Tab header")
            .withLeading(true)
            .addBoxIntoNewRow(box)
            .build();

        context.restoreAuthSystemState();
        context.commit();

        assertThat(tabService.findAll(context), hasSize(1));

        String fileLocation = getXlsFilePath("invalid-tabs.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);
        assertThat(handler.getErrorMessages(), not(empty()));
        assertThat(handler.getWarningMessages(), empty());

        assertThat(tabService.findAll(context), hasSize(1));
        assertThat(context.reloadEntity(tab), notNullValue());
        assertThat(context.reloadEntity(box), notNullValue());

    }

    @Test
    public void testWithInvalidRendering() throws Exception {

        context.turnOffAuthorisationSystem();
        createEntityType("Publication");
        createEntityType("Person");
        context.restoreAuthSystemState();

        String fileLocation = getXlsFilePath("invalid-rendering.xls");
        String[] args = new String[] { "dynamic-layout-tool", "-f", fileLocation };
        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();

        handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl, admin);
        assertThat(handler.getInfoMessages(), empty());
        assertThat(handler.getWarningMessages(), empty());
        assertThat(handler.getErrorMessages(), containsInAnyOrder(
            "The sheet box2metadata contains an invalid RENDERING type at row 1: "
                + "Rendering named thumbnail is not supported by field type 'METADATA'",
            "The sheet box2metadata contains an unknown RENDERING type invalid at row 3",
            "The sheet box2metadata contains an invalid RENDERING type at row 7: "
                + "Rendering named longtext is not supported by field type 'BITSTREAM'",
            "The sheet box2metadata contains an invalid RENDERING type at row 8: "
                + "Rendering named table is not supported by field type 'METADATA'",
            "The sheet box2metadata contains an invalid RENDERING type at row 10: "
                + "Rendering named valuepair don't supports the configured sub type",
            "The sheet box2metadata contains an invalid RENDERING type at row 14: "
                + "Rendering named attachment don't supports sub types",
            "The sheet metadatagroups contains an invalid RENDERING type at row 5: "
                + "Rendering named identifier requires a sub type",
            "The sheet metadatagroups contains an invalid RENDERING type at row 6: "
                + "Rendering named identifier don't supports the configured sub type"));

    }

    private void assertThatMetadataFieldHas(DynamicLayoutField field, String label, String rowStyle, String cellStyle,
        int row, int cell, int priority, String rendering, int metadataGroupSize, String metadataField,
        String labelStyle, String valueStyle, boolean labelAsHeading, boolean valuesInline) {

        assertThatFieldHas(field, label, rowStyle, cellStyle, row, cell, priority, rendering, metadataGroupSize,
            metadataField, labelStyle, valueStyle, labelAsHeading, valuesInline);

    }

    private void assertThatFieldHas(DynamicLayoutField field, String label, String rowStyle, String cellStyle,
        int row, int cell, int priority, String rendering, int metadataGroupSize, String metadataField,
        String labelStyle, String valueStyle, boolean labelAsHeading, boolean valuesInline) {

        assertThat(field.getLabel(), is(label));
        assertThat(field.getRow(), is(row));
        assertThat(field.getCell(), is(cell));
        assertThat(field.getRowStyle(), is(rowStyle));
        assertThat(field.getCellStyle(), is(cellStyle));
        assertThat(field.getDynamicMetadataGroupList(), hasSize(metadataGroupSize));
        if (metadataField != null) {
            assertThat(field.getMetadataField().toString('.'), is(metadataField));
        } else {
            assertThat(field.getMetadataField(), nullValue());
        }
        assertThat(field.getPriority(), is(priority));
        assertThat(field.getRendering(), is(rendering));
        assertThat(field.getStyleLabel(), is(labelStyle));
        assertThat(field.getStyleValue(), is(valueStyle));
        assertThat(field.isLabelAsHeading(), is(labelAsHeading));
        assertThat(field.isValuesInline(), is(valuesInline));

    }

    private void assertThatTabHas(DynamicLayoutTab tab, String shortname, String entityType, String header,
        int rowsSize, int securityFieldsSize, boolean isLeading, int priority, LayoutSecurity security) {

        assertThat(tab.getEntity().getLabel(), is(entityType));
        assertThat(tab.getHeader(), is(header));
        assertThat(tab.getPriority(), is(priority));
        assertThat(tab.getRows(), hasSize(rowsSize));
        assertThat(tab.getSecurity(), is(security.getValue()));
        assertThat(tab.getShortName(), is(shortname));
        assertThat(tab.isLeading(), is(isLeading));
        assertThat(tab.getMetadataSecurityFields().size() +
                       tab.getGroupSecurityFields().size(), is(securityFieldsSize));
    }

    private void assertThatBoxHas(DynamicLayoutBox box, String shortname, String type, String entityType,
        String header, int fieldsSize, int securityFieldsSize, boolean minor, boolean collapsed,
        boolean container, String style, LayoutSecurity security) {

        assertThat(box.getCollapsed(), is(collapsed));
        assertThat(box.isContainer(), is(container));
        assertThat(box.getEntitytype().getLabel(), is(entityType));
        assertThat(box.getHeader(), is(header));
        assertThat(box.getLayoutFields(), hasSize(fieldsSize));
        assertThat(box.getMaxColumns(), nullValue());
        assertThat(box.getMinor(), is(minor));
        assertThat(box.getSecurity(), is(security.getValue()));
        assertThat(box.getStyle(), is(style));
        assertThat(box.getShortname(), is(shortname));
        assertThat(box.getType(), is(type));
        assertThat(box.getMetadataSecurityFields().size() + box.getGroupSecurityFields().size(),
                   is(securityFieldsSize));
    }

    @Test
    public void testDeletingTabDoesNotDeleteItsAlternativeTab() throws Exception {
        context.turnOffAuthorisationSystem();
        EntityType personType = createEntityType("Person");
        Group group = GroupBuilder.createGroup(context).withName("Researchers").build();

        DynamicLayoutTab alternativeTab = DynamicLayoutTabBuilder.createTab(context, personType, 0)
            .withShortName("alternative")
            .withSecurity(LayoutSecurity.PUBLIC)
            .build();

        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, personType, 1)
            .withShortName("restricted")
            .withSecurity(LayoutSecurity.CUSTOM_DATA)
            .addTab2SecurityGroups(group, alternativeTab)
            .build();

        context.restoreAuthSystemState();

        context.turnOffAuthorisationSystem();
        tabService.delete(context, tab);
        context.commit();
        context.restoreAuthSystemState();

        assertThat(context.reloadEntity(alternativeTab), notNullValue());
    }

    @Test
    public void testDeletingBoxDoesNotDeleteItsAlternativeBox() throws Exception {
        context.turnOffAuthorisationSystem();
        EntityType personType = createEntityType("Person");
        Group group = GroupBuilder.createGroup(context).withName("Researchers").build();

        DynamicLayoutBox alternativeBox = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withShortname("alternative")
            .withSecurity(LayoutSecurity.PUBLIC)
            .build();

        DynamicLayoutBoxBuilder boxBuilder = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withShortname("restricted")
            .withSecurity(LayoutSecurity.CUSTOM_DATA)
            .addBox2SecurityGroups(group, alternativeBox);
        DynamicLayoutBox box = boxBuilder.build();

        context.restoreAuthSystemState();

        context.turnOffAuthorisationSystem();
        boxBuilder.delete(context, box);
        context.commit();
        context.restoreAuthSystemState();

        assertThat(context.reloadEntity(alternativeBox), notNullValue());
    }

    @Test
    public void testExportImportSharedBoxShortnameAcrossScopes() throws Exception {

        context.turnOffAuthorisationSystem();
        EntityType personType = createEntityType("Person");

        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("box")
            .build();

        DynamicLayoutTabBuilder.createTab(context, personType, 0)
            .withShortName("scopedTab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Scoped Tab")
            .withLeading(false)
            .withCustomFilter("special")
            .addBoxIntoNewRow(box)
            .build();

        DynamicLayoutBox defaultBox = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Default Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("box")
            .build();
        DynamicLayoutTabBuilder.createTab(context, personType, 1)
            .withShortName("defaultTab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Default Tab")
            .withLeading(false)
            .addBoxIntoNewRow(defaultBox)
            .build();

        context.restoreAuthSystemState();

        String[] exportArgs = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler exportHandler = new TestDSpaceRunnableHandler();
        handleScript(exportArgs, ScriptLauncher.getConfig(kernelImpl), exportHandler, kernelImpl, admin);
        assertThat(exportHandler.getErrorMessages(), empty());
        assertThat(exportHandler.getException(), nullValue());

        File exportedFile = new File("dynamic-layout-tool-exported.xls");
        try {
            assertThat("The export must produce a file", exportedFile.exists(), is(true));

            String[] importArgs = new String[] { "dynamic-layout-tool", "-f", exportedFile.getAbsolutePath() };
            TestDSpaceRunnableHandler importHandler = new TestDSpaceRunnableHandler();
            handleScript(importArgs, ScriptLauncher.getConfig(kernelImpl), importHandler, kernelImpl, admin);
            assertThat(importHandler.getErrorMessages(), empty());
            assertThat(importHandler.getException(), nullValue());

            List<DynamicLayoutTab> scopedTabs = tabService.findByEntityType(context, "Person", "special");
            assertThat(scopedTabs, hasSize(1));
            assertThat(scopedTabs.get(0).getShortName(), is("scopedTab"));
            assertThat("Scoped tab must retain only its original box", scopedTabs.get(0).getBoxes(), hasSize(1));
            assertThat(scopedTabs.get(0).getBoxes().get(0).getShortname(), is("box"));
        } finally {
            exportedFile.delete();
        }
    }

    @Test
    public void testExportImportAlternativeTabRetainsScope() throws Exception {

        context.turnOffAuthorisationSystem();
        EntityType personType = createEntityType("Person");

        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("box")
            .build();

        DynamicLayoutTabBuilder.createTab(context, personType, 0)
            .withShortName("scopedTab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Scoped Tab")
            .withLeading(false)
            .withCustomFilter("special")
            .addBoxIntoNewRow(box)
            .build();

        DynamicLayoutBox defaultBox = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Default Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("defaultBox")
            .build();
        DynamicLayoutTab defaultTab = DynamicLayoutTabBuilder.createTab(context, personType, 1)
            .withShortName("scopedTab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Default Tab")
            .withLeading(false)
            .addBoxIntoNewRow(defaultBox)
            .build();

        Group group = GroupBuilder.createGroup(context).withName("Researchers").build();
        DynamicLayoutBox ownerBox = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Owner Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("ownerBox")
            .build();
        DynamicLayoutTabBuilder.createTab(context, personType, 2)
            .withShortName("owner")
            .withSecurity(LayoutSecurity.CUSTOM_DATA)
            .withHeader("Owner")
            .withLeading(false)
            .withCustomFilter("special")
            .addBoxIntoNewRow(ownerBox)
            .addTab2SecurityGroups(group, defaultTab)
            .build();

        context.restoreAuthSystemState();

        String[] exportArgs = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler exportHandler = new TestDSpaceRunnableHandler();
        handleScript(exportArgs, ScriptLauncher.getConfig(kernelImpl), exportHandler, kernelImpl, admin);
        assertThat(exportHandler.getErrorMessages(), empty());
        assertThat(exportHandler.getException(), nullValue());

        File exportedFile = new File("dynamic-layout-tool-exported.xls");
        try {
            assertThat("The export must produce a file", exportedFile.exists(), is(true));

            try (Workbook workbook = WorkbookFactory.create(new FileInputStream(exportedFile))) {
                Sheet tabPolicy = workbook.getSheet(DynamicLayoutToolValidator.TAB_POLICY_SHEET);
                assertThat("The exported alternative must preserve the target scope",
                    getAlternativeTo(tabPolicy, "owner"), is("Person:scopedTab"));
            }

            String[] importArgs = new String[] { "dynamic-layout-tool", "-f", exportedFile.getAbsolutePath() };
            TestDSpaceRunnableHandler importHandler = new TestDSpaceRunnableHandler();
            handleScript(importArgs, ScriptLauncher.getConfig(kernelImpl), importHandler, kernelImpl, admin);
            assertThat(importHandler.getErrorMessages(), empty());
            assertThat(importHandler.getException(), nullValue());

            DynamicLayoutTab owner = findTab(tabService.findByEntityType(context, "Person", "special"), "owner");
            DynamicLayoutTab target = owner.getTab2SecurityGroups().iterator().next().getAlternativeTab();
            assertThat("Alternative must remain the default tab", target.getCustomFilter(), nullValue());
            assertThat(target.getShortName(), is("scopedTab"));
        } finally {
            exportedFile.delete();
        }
    }

    @Test
    public void testExportImportAlternativeBoxRetainsScope() throws Exception {

        context.turnOffAuthorisationSystem();
        EntityType personType = createEntityType("Person");

        DynamicLayoutBox scopedBox = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Scoped Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("scopedBox")
            .build();

        DynamicLayoutTabBuilder.createTab(context, personType, 0)
            .withShortName("specialTab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Special Tab")
            .withLeading(false)
            .withCustomFilter("special")
            .addBoxIntoNewRow(scopedBox)
            .build();

        DynamicLayoutBox defaultBox = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Default Box")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withShortname("scopedBox")
            .build();
        DynamicLayoutTabBuilder.createTab(context, personType, 1)
            .withShortName("defaultTab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Default Tab")
            .withLeading(false)
            .addBoxIntoNewRow(defaultBox)
            .build();

        Group group = GroupBuilder.createGroup(context).withName("Researchers").build();
        DynamicLayoutBox ownerBox = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Owner Box")
            .withSecurity(LayoutSecurity.CUSTOM_DATA)
            .withShortname("ownerBox")
            .addBox2SecurityGroups(group, defaultBox)
            .build();
        DynamicLayoutTabBuilder.createTab(context, personType, 2)
            .withShortName("owner")
            .withSecurity(LayoutSecurity.CUSTOM_DATA)
            .withHeader("Owner")
            .withLeading(false)
            .withCustomFilter("special")
            .addBoxIntoNewRow(ownerBox)
            .build();

        context.restoreAuthSystemState();

        String[] exportArgs = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler exportHandler = new TestDSpaceRunnableHandler();
        handleScript(exportArgs, ScriptLauncher.getConfig(kernelImpl), exportHandler, kernelImpl, admin);
        assertThat(exportHandler.getErrorMessages(), empty());
        assertThat(exportHandler.getException(), nullValue());

        File exportedFile = new File("dynamic-layout-tool-exported.xls");
        try {
            assertThat("The export must produce a file", exportedFile.exists(), is(true));

            try (Workbook workbook = WorkbookFactory.create(new FileInputStream(exportedFile))) {
                Sheet boxPolicy = workbook.getSheet(DynamicLayoutToolValidator.BOX_POLICY_SHEET);
                assertThat("The exported alternative must preserve the target scope",
                    getAlternativeTo(boxPolicy, "ownerBox"), is("Person:scopedBox"));
            }

            String[] importArgs = new String[] { "dynamic-layout-tool", "-f", exportedFile.getAbsolutePath() };
            TestDSpaceRunnableHandler importHandler = new TestDSpaceRunnableHandler();
            handleScript(importArgs, ScriptLauncher.getConfig(kernelImpl), importHandler, kernelImpl, admin);
            assertThat(importHandler.getErrorMessages(), empty());
            assertThat(importHandler.getException(), nullValue());

            DynamicLayoutTab owner = findTab(tabService.findByEntityType(context, "Person", "special"), "owner");
            DynamicLayoutBox reimportedOwnerBox = findBox(owner.getBoxes(), "ownerBox");
            DynamicLayoutBox alternative =
                reimportedOwnerBox.getBox2SecurityGroups().iterator().next().getAlternativeBox();
            assertThat("Alternative must remain the default box",
                alternative.getCell().getRow().getTab().getCustomFilter(), nullValue());
            assertThat(alternative.getShortname(), is("scopedBox"));
        } finally {
            exportedFile.delete();
        }
    }

    @Test
    public void testExportImportSecurityGroupWithoutAlternative() throws Exception {

        context.turnOffAuthorisationSystem();
        EntityType personType = createEntityType("Person");
        Group group = GroupBuilder.createGroup(context).withName("Researchers").build();

        DynamicLayoutBox box = DynamicLayoutBoxBuilder.createBuilder(context, personType, false, false)
            .withHeader("Box Without Alternative")
            .withSecurity(LayoutSecurity.CUSTOM_DATA)
            .withShortname("plainBox")
            .addBox2SecurityGroups(group, null)
            .build();

        DynamicLayoutTabBuilder.createTab(context, personType, 0)
            .withShortName("plainTab")
            .withSecurity(LayoutSecurity.CUSTOM_DATA)
            .withHeader("Tab Without Alternative")
            .withLeading(false)
            .addBoxIntoNewRow(box)
            .addTab2SecurityGroups(group, null)
            .build();

        context.restoreAuthSystemState();

        String[] exportArgs = new String[] { "export-dynamic-layout-tool" };
        TestDSpaceRunnableHandler exportHandler = new TestDSpaceRunnableHandler();
        handleScript(exportArgs, ScriptLauncher.getConfig(kernelImpl), exportHandler, kernelImpl, admin);
        assertThat(exportHandler.getErrorMessages(), empty());
        assertThat(exportHandler.getException(), nullValue());

        File exportedFile = new File("dynamic-layout-tool-exported.xls");
        try {
            assertThat("The export must produce a file", exportedFile.exists(), is(true));

            try (Workbook workbook = WorkbookFactory.create(new FileInputStream(exportedFile))) {
                Sheet tabPolicy = workbook.getSheet(DynamicLayoutToolValidator.TAB_POLICY_SHEET);
                assertThat("A tab group without an alternative must export an empty value",
                    getAlternativeTo(tabPolicy, "plainTab"), is(""));

                Sheet boxPolicy = workbook.getSheet(DynamicLayoutToolValidator.BOX_POLICY_SHEET);
                assertThat("A box group without an alternative must export an empty value",
                    getAlternativeTo(boxPolicy, "plainBox"), is(""));
            }

            String[] importArgs = new String[] { "dynamic-layout-tool", "-f", exportedFile.getAbsolutePath() };
            TestDSpaceRunnableHandler importHandler = new TestDSpaceRunnableHandler();
            handleScript(importArgs, ScriptLauncher.getConfig(kernelImpl), importHandler, kernelImpl, admin);
            assertThat(importHandler.getErrorMessages(), empty());
            assertThat(importHandler.getException(), nullValue());

            DynamicLayoutTab reimportedTab = findTab(tabService.findByEntityType(context, "Person", null), "plainTab");
            DynamicLayoutTab2SecurityGroup tab2SecurityGroup =
                reimportedTab.getTab2SecurityGroups().iterator().next();
            assertThat(tab2SecurityGroup.getAlternativeTab(), nullValue());

            DynamicLayoutBox reimportedBox = findBox(reimportedTab.getBoxes(), "plainBox");
            DynamicLayoutBox2SecurityGroup box2SecurityGroup =
                reimportedBox.getBox2SecurityGroups().iterator().next();
            assertThat(box2SecurityGroup.getAlternativeBox(), nullValue());
        } finally {
            exportedFile.delete();
        }
    }

    private EntityType createEntityType(String entityType) {
        return EntityTypeBuilder.createEntityTypeBuilder(context, entityType).build();
    }

    private String getXlsFilePath(String name) {
        return new File(BASE_XLS_DIR_PATH, name).getAbsolutePath();
    }
}
