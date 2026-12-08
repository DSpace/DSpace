/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.solr;

import java.util.List;

import org.apache.commons.cli.Options;
import org.dspace.core.Context;
import org.dspace.scripts.DSpaceCommandLineParameter;
import org.dspace.scripts.configuration.ScriptConfiguration;

/**
 * REST script is not allowed, just see {@link SolrCoreExportImportCliScriptConfiguration}.
 *
 * @author Stefano Maffei (stefano.maffei at 4science.com) — original implementation
 * @author Vincenzo Mecca (vins01-4science - vincenzo.mecca at 4science.com)
 */
public class SolrCoreExportImportScriptConfiguration<T extends SolrCoreExportImport> extends ScriptConfiguration<T> {

    @Override
    public Class<T> getDspaceRunnableClass() {
        return null;
    }

    @Override
    public void setDspaceRunnableClass(Class<T> dspaceRunnableClass) {
    }

    @Override
    public Options getOptions() {
        return null;
    }

    @Override
    public boolean isAllowedToExecute(Context context, List<DSpaceCommandLineParameter> commandLineParameters) {
        return false;
    }
}
