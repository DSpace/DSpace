/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.solr;

import org.apache.commons.cli.ParseException;
import org.dspace.scripts.DSpaceRunnable;

/**
 * REST script is not implemented, see {@link SolrCoreExportImportCli}
 *
 * @author Stefano Maffei (stefano.maffei at 4science.com) — original implementation
 * @author Vincenzo Mecca (vins01-4science - vincenzo.mecca at 4science.com)
 */
public class SolrCoreExportImport extends DSpaceRunnable<SolrCoreExportImportScriptConfiguration> {

    @Override
    public SolrCoreExportImportScriptConfiguration getScriptConfiguration() {
        return null;
    }

    @Override
    public void setup() throws ParseException {

    }

    @Override
    public void internalRun() throws Exception {

    }
}
