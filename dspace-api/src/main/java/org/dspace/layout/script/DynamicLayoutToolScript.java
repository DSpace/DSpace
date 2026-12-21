/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout.script;

import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.apache.commons.cli.ParseException;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.dspace.authorize.AuthorizeException;
import org.dspace.core.Context;
import org.dspace.eperson.EPerson;
import org.dspace.eperson.factory.EPersonServiceFactory;
import org.dspace.eperson.service.EPersonService;
import org.dspace.layout.DynamicLayoutTab;
import org.dspace.layout.factory.DynamicLayoutServiceFactory;
import org.dspace.layout.script.service.DynamicLayoutToolParser;
import org.dspace.layout.script.service.DynamicLayoutToolValidationResult;
import org.dspace.layout.script.service.DynamicLayoutToolValidator;
import org.dspace.layout.service.DynamicLayoutTabService;
import org.dspace.scripts.DSpaceRunnable;
import org.dspace.utils.DSpace;

/**
 * Script to import CRIS layout configuration from excel file.
 *
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 *
 */
public class DynamicLayoutToolScript
        extends DSpaceRunnable<DynamicLayoutToolScriptConfiguration<DynamicLayoutToolScript>> {

    private DynamicLayoutTabService tabService;

    private DynamicLayoutToolValidator validator;

    private DynamicLayoutToolParser parser;

    private String filename;

    private Context context;

    @Override
    public void setup() throws ParseException {

        this.validator = DynamicLayoutServiceFactory.getInstance().getDynamicLayoutToolValidator();
        this.parser = DynamicLayoutServiceFactory.getInstance().getDynamicLayoutToolParser();
        this.tabService = DynamicLayoutServiceFactory.getInstance().getTabService();

        filename = commandLine.getOptionValue('f');
    }

    @Override
    public void internalRun() throws Exception {
        context = new Context(Context.Mode.BATCH_EDIT);
        assignCurrentUserInContext();
        assignSpecialGroupsInContext();

        if (context.getCurrentUser() == null
            || !getScriptConfiguration().isAllowedToExecute(context, Collections.emptyList())) {
            handler.logError("Current user is not eligible to execute script dynamic-layout-tool");
            throw new AuthorizeException("Current user is not eligible to execute script dynamic-layout-tool");
        }

        context.turnOffAuthorisationSystem();

        InputStream inputStream = handler.getFileStream(context, filename)
            .orElseThrow(() -> new IllegalArgumentException("Error reading file, the file couldn't be "
                + "found for filename: " + filename));

        try {
            performImport(inputStream);
            context.complete();
            handler.logInfo("Import completed successfully");
        } catch (Exception e) {
            handler.handleException(e);
            context.abort();
        } finally {
            context.restoreAuthSystemState();
        }
    }

    private void performImport(InputStream inputStream) throws SQLException, AuthorizeException {
        Workbook workbook = createWorkbook(inputStream);

        validateWorkbook(workbook);
        handler.logInfo("The given workbook is valid. Proceed with the import");

        List<DynamicLayoutTab> tabs = parser.parse(context, workbook);
        handler.logInfo("The workbook has been parsed correctly, found " + tabs.size() + " tabs to import");
        handler.logInfo("Proceed with the clearing of the previous layout");

        cleanUpLayout();
        handler.logInfo("The previous layout has been deleted, proceed with the import of the new configuration");

        tabs.forEach(this::importTab);
    }

    private Workbook createWorkbook(InputStream is) {
        try {
            return WorkbookFactory.create(is);
        } catch (EncryptedDocumentException | IOException e) {
            throw new IllegalArgumentException("An error occurs during the workbook creation", e);
        }
    }

    private void validateWorkbook(Workbook workbook) {
        DynamicLayoutToolValidationResult validationResult = validator.validate(context, workbook);
        if (validationResult.isNotValid()) {
            validationResult.getErrors().forEach(handler::logError);
            throw new IllegalArgumentException("The given workbook is not valid. Import canceled");
        } else {
            validationResult.getWarnings().forEach(handler::logWarning);
        }
    }

    private void cleanUpLayout() throws SQLException, AuthorizeException {
        List<DynamicLayoutTab> tabs = this.tabService.findAll(context);
        handler.logInfo("Found " + tabs.size() + " tabs to delete");
        for (DynamicLayoutTab tab : tabs) {
            this.tabService.delete(context, tab);
        }

        context.flush();
    }

    private void importTab(DynamicLayoutTab tab) {
        try {
            this.tabService.create(context, tab);
        } catch (SQLException | AuthorizeException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public DynamicLayoutToolScriptConfiguration<DynamicLayoutToolScript> getScriptConfiguration() {
        return new DSpace().getServiceManager().getServiceByName("dynamic-layout-tool",
            DynamicLayoutToolScriptConfiguration.class);
    }

    private void assignCurrentUserInContext() throws SQLException {
        UUID uuid = getEpersonIdentifier();
        if (uuid != null) {
            EPerson ePerson = EPersonServiceFactory.getInstance().getEPersonService().find(context, uuid);
            context.setCurrentUser(ePerson);
        } else if (commandLine != null && commandLine.hasOption('e')) {
            context.setCurrentUser(findEPerson(commandLine.getOptionValue('e')));
        }
    }

    private EPerson findEPerson(String identifier) throws SQLException {
        EPersonService ePersonService = EPersonServiceFactory.getInstance().getEPersonService();
        EPerson ePerson = identifier.contains("@") ? ePersonService.findByEmail(context, identifier)
            : ePersonService.find(context, UUID.fromString(identifier));
        if (ePerson == null) {
            handler.logError("EPerson cannot be found: " + identifier);
            throw new IllegalArgumentException("EPerson cannot be found: " + identifier);
        }
        return ePerson;
    }

    private void assignSpecialGroupsInContext() throws SQLException {
        for (UUID uuid : handler.getSpecialGroups()) {
            context.setSpecialGroup(uuid);
        }
    }

}
