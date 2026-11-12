/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.curate;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.DefaultParser;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;
import org.dspace.app.util.factory.UtilServiceFactory;
import org.dspace.content.DSpaceObject;
import org.dspace.core.Context;
import org.dspace.scripts.DSpaceCommandLineParameter;
import org.dspace.scripts.configuration.ScriptConfiguration;

/**
 * The {@link ScriptConfiguration} for the {@link Curation} script
 *
 * @author Maria Verdonck (Atmire) on 23/06/2020
 */
public class CurationScriptConfiguration<T extends Curation> extends ScriptConfiguration<T> {

    private Class<T> dspaceRunnableClass;

    @Override
    public Class<T> getDspaceRunnableClass() {
        return this.dspaceRunnableClass;
    }

    @Override
    public void setDspaceRunnableClass(Class<T> dspaceRunnableClass) {
        this.dspaceRunnableClass = dspaceRunnableClass;
    }

    /**
     * Only repository admins or admins of the target object can run Curation script via the scripts
     * and processes endpoints.
     *
     * @param context The relevant DSpace context
     * @param commandLineParameters the parameters that will be used to start the process if known,
     *        <code>null</code> otherwise
     * @return true if the currentUser is allowed to run the script with the specified parameters or
     *         at least in some case if the parameters are not yet known
     */
    @Override
    public boolean isAllowedToExecute(Context context, List<DSpaceCommandLineParameter> commandLineParameters) {
        try {
            if (commandLineParameters == null) {
                return authorizeService.isAdmin(context) || authorizeService.isComColAdmin(context)
                        || authorizeService.isItemAdmin(context);
            }

            String dspaceObjectID = getTargetId(commandLineParameters);
            if (dspaceObjectID == null) {
                // Only a task run on a single object can be checked per object. Anything else, such as processing
                // a task queue, or parameters that do not parse, is restricted to site admins.
                return authorizeService.isAdmin(context);
            }
            DSpaceObject dso = UtilServiceFactory.getInstance().getDSpaceObjectUtils()
                                                 .findDSpaceObject(context, dspaceObjectID);
            return authorizeService.isAdmin(context, dso);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Resolve the object the task will run on exactly as the script will, by parsing the parameters with the same
     * parser and options. Matching parameter names (e.g. only "-i") is not enough: "--id", "--id=X", "-iX" or an
     * abbreviated "--i" are all accepted by the parser, and when the option is given more than once the script
     * uses the first value.
     *
     * @param  commandLineParameters the parameters the process would be started with
     * @return                       the id given for a task run, or {@code null} when the parameters do not run a
     *                               task on a single object (e.g. processing a task queue) or cannot be parsed
     */
    private String getTargetId(List<DSpaceCommandLineParameter> commandLineParameters) {
        List<String> args = new ArrayList<>();
        for (DSpaceCommandLineParameter parameter : commandLineParameters) {
            args.add(parameter.getName());
            if (parameter.getValue() != null) {
                args.add(parameter.getValue());
            }
        }

        try {
            CommandLine commandLine = new DefaultParser().parse(getOptions(), args.toArray(new String[0]));
            if (CurationClientOptions.getClientOption(commandLine) != CurationClientOptions.TASK) {
                return null;
            }
            return commandLine.getOptionValue('i');
        } catch (ParseException e) {
            return null;
        }
    }

    @Override
    public Options getOptions() {
        if (options == null) {
            super.options = CurationClientOptions.constructOptions();
        }
        return options;
    }
}
