/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout.script;

import org.apache.commons.cli.Options;

/**
 * Extension of {@link ExportDynamicLayoutToolScript} for CLI.
 *
 * @author Mohamed Eskander (mohamed.eskander at 4science.it)
 */
public class ExportDynamicLayoutToolCliScriptConfiguration<T extends ExportDynamicLayoutToolScriptCli>
    extends ExportDynamicLayoutToolScriptConfiguration<T> {

    @Override
    public Options getOptions() {
        if (options == null) {
            super.getOptions();
            options.addOption("e", "eperson", true,
                "email or UUID of the EPerson used to run the script from the command line");
            options.getOption("e").setType(String.class);
            options.getOption("e").setRequired(false);
        }
        return options;
    }

}
