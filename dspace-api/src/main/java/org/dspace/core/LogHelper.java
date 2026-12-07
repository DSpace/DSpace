/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.core;

import java.util.function.Supplier;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dspace.eperson.EPerson;

/**
 * Class for generating standard log header
 *
 * @author David Stuve
 * @author Robert Tansley
 * @version $Revision$
 */
public class LogHelper {

    /**
     * Default constructor
     */
    private LogHelper() { }

    /**
     * Generate the log header
     *
     * @param context   the current Context - safe to pass in <code>null</code>
     * @param action    string describing the action
     * @param extrainfo string with extra information, like parameters
     * @return the filled out log header
     */
    public static String getHeader(Context context, String action,
                                   String extrainfo) {
        String email = "anonymous";
        String contextExtraInfo;

        if (context != null) {
            EPerson e = context.getCurrentUser();

            if (e != null) {
                email = e.getEmail();
            }

            contextExtraInfo = context.getExtraLogInfo();
        } else {
            contextExtraInfo = "no_context";
        }


        StringBuilder result = new StringBuilder();
        // Escape everything but the extra context info because for some crazy reason two fields
        // are generated inside this entry one for the session id, and another for the ip
        // address. Everything else should be escaped.
        result.append(escapeLogField(email)).append(":").append(contextExtraInfo).append(":")
              .append(escapeLogField(action)).append(":").append(escapeLogField(extrainfo));
        return result.toString();
    }

    /**
     * Root of the logger hierarchy used for content changes. Each service logs on
     * its own child (see {@link #logContentChange}), so a single log4j2 logger
     * entry can enable or disable all of them at once:
     * <pre>
     *   &lt;Logger name='org.dspace.content.change' level='DEBUG'/&gt;
     * </pre>
     * and another one can act on a single service:
     * <pre>
     *   &lt;Logger name='org.dspace.content.change.ItemServiceImpl' level='DEBUG'/&gt;
     * </pre>
     */
    public static final String CONTENT_CHANGE_LOGGER = "org.dspace.content.change";

    /**
     * Log a content change, i.e. the creation, update or deletion of a DSpace object.
     *
     * The entry is written on a dedicated logger named after the logger of the calling
     * class, e.g. {@code org.dspace.content.change.ItemServiceImpl}: this keeps the
     * entry out of the caller logger (so it can be enabled or disabled on its own) while
     * staying under the same package prefix for existing filters.
     *
     * The extra information is supplied lazily, so it is built only when the entry is
     * actually written: neither the supplier nor the header is evaluated when the
     * logger is above INFO.
     *
     * @param log       the logger of the calling class
     * @param context   the current Context - safe to pass in <code>null</code>
     * @param action    string describing the action
     * @param extraInfo supplier of the extra information, like parameters
     */
    public static void logContentChange(Logger log, Context context, String action, Supplier<String> extraInfo) {
        Logger contentChangeLog = LogManager.getLogger(contentChangeLoggerName(log));
        if (contentChangeLog.isInfoEnabled()) {
            contentChangeLog.info(getHeader(context, action, extraInfo.get()));
        }
    }

    private static String contentChangeLoggerName(Logger log) {
        String name = log.getName();
        int lastDot = name.lastIndexOf('.');
        return CONTENT_CHANGE_LOGGER + "." + (lastDot < 0 ? name : name.substring(lastDot + 1));
    }


    /**
     * If any string within the log line contains a field separator (:) they need to be escaped so as the
     * line may be parsed and analysed later. This method will escape a log field.
     *
     * Single slashes and colons will be escaped so that colons no longer appear in the logs
     *
     * @param field The unescaped log field
     * @return An escaped log field
     */
    public static String escapeLogField(String field) {
        if (field != null) {
            field = field.replaceAll("\\\\", "\\\\\\\\;");
            field = field.replaceAll(":", "\\\\colon;");
        }
        return field;
    }

    /**
     * Unescape a log field.
     *
     * @param field The escaped log field
     * @return the original log field
     */
    public static String unescapeLogField(String field) {

        if (field != null) {
            field = field.replaceAll("\\\\colon;", ":");
            field = field.replaceAll("\\\\\\\\;", "\\\\");
        }
        return field;
    }
}
