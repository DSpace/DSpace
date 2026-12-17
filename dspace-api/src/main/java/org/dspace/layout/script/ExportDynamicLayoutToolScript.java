/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout.script;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.sql.SQLException;
import java.util.Collections;
import java.util.UUID;

import org.apache.commons.cli.ParseException;
import org.apache.poi.ss.usermodel.Workbook;
import org.dspace.authorize.AuthorizeException;
import org.dspace.core.Context;
import org.dspace.eperson.EPerson;
import org.dspace.eperson.factory.EPersonServiceFactory;
import org.dspace.eperson.service.EPersonService;
import org.dspace.layout.factory.DynamicLayoutServiceFactory;
import org.dspace.layout.script.service.DynamicLayoutToolConverter;
import org.dspace.layout.service.DynamicLayoutTabService;
import org.dspace.scripts.DSpaceRunnable;
import org.dspace.utils.DSpace;

/**
 * Script to export CRIS layout configuration into excel file.
 *
 * @author Mohamed Eskander (mohamed.eskander at 4science.it)
 *
 */
public class ExportDynamicLayoutToolScript
    extends DSpaceRunnable<ExportDynamicLayoutToolScriptConfiguration<ExportDynamicLayoutToolScript>> {

    private DynamicLayoutTabService tabService;

    private DynamicLayoutToolConverter converter;

    private Context context;

    @Override
    public void setup() throws ParseException {
        this.converter = DynamicLayoutServiceFactory.getInstance().getDynamicLayoutToolConverter();
        this.tabService = DynamicLayoutServiceFactory.getInstance().getTabService();
    }

    @Override
    public void internalRun() throws Exception {

        context = new Context();
        assignCurrentUserInContext();
        assignSpecialGroupsInContext();

        if (context.getCurrentUser() == null
            || !getScriptConfiguration().isAllowedToExecute(context, Collections.emptyList())) {
            handler.logError("Current user is not eligible to execute script export-dynamic-layout-tool");
            throw new AuthorizeException("Current user is not eligible to execute script export-dynamic-layout-tool");
        }

        context.turnOffAuthorisationSystem();

        try {
            performExport();
            context.complete();
            handler.logInfo("Export has completed successfully");
        } catch (Exception e) {
            handler.handleException(e);
            context.abort();
        } finally {
            context.restoreAuthSystemState();
        }
    }

    private void performExport() throws Exception {
        Workbook workbook = converter.convert(tabService.findAll(context));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);

        ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        handler.writeFilestream(context, getFileName(), in, getMIMEType());

        handler.logInfo("Layout exported successfully into file named " + getFileName());
    }

    @Override
    @SuppressWarnings("unchecked")
    public ExportDynamicLayoutToolScriptConfiguration<ExportDynamicLayoutToolScript> getScriptConfiguration() {
        return new DSpace().getServiceManager().getServiceByName("export-dynamic-layout-tool",
            ExportDynamicLayoutToolScriptConfiguration.class);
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

    private void assignSpecialGroupsInContext() {
        for (UUID uuid : handler.getSpecialGroups()) {
            context.setSpecialGroup(uuid);
        }
    }

    private String getFileName() {
        return "dynamic-layout-tool-exported.xls";
    }

    /**
     * Returns the mime type.
     */
    public String getMIMEType() {
        return "application/vnd.ms-excel";
    }
}
