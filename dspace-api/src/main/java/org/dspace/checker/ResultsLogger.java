/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.checker;

import java.sql.SQLException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;

import org.apache.logging.log4j.Logger;
import org.dspace.content.Bitstream;
import org.dspace.core.Context;
import org.dspace.core.I18nUtil;

/**
 * <p>
 * Collects results from a Checksum process and outputs them to a Log4j Logger.
 * </p>
 *
 * @author Jim Downing
 * @author Grace Carpenter
 * @author Nathan Sarr
 */
public class ResultsLogger implements ChecksumResultsCollector {
    /**
     * Usual Log4J logger.
     */
    private static final Logger LOG = org.apache.logging.log4j.LogManager.getLogger(ResultsLogger.class);

    /**
     * Blanked off, no-op constructor. Do not use.
     */
    private ResultsLogger() {
    }

    /**
     * Main constructor.
     *
     * @param startDt Date the checking run started.
     */
    public ResultsLogger(Instant startDt) {
        LOG.info(msg("run-start-time") + ": " + DateTimeFormatter.ISO_INSTANT.format(startDt));
    }

    /**
     * Get the i18N string.
     *
     * @param key to get the message.
     * @return the message found.
     */
    protected String msg(String key) {
        return I18nUtil.getMessage("org.dspace.checker.ResultsLogger." + key);
    }

    /**
     * Collect a result for logging.
     *
     * @param context Context
     * @param info    the BitstreamInfo representing the result.
     * @throws SQLException if database error
     * @see org.dspace.checker.ChecksumResultsCollector#collect(org.dspace.core.Context, org.dspace.checker
     * .MostRecentChecksum)
     */
    @Override
    public void collect(Context context, MostRecentChecksum info) throws SQLException {
        Bitstream bitstream = info.getBitstream();

        // A single line per bitstream at INFO level. A full checksum sweep covers
        // every bitstream of the repository (millions on a large one): the detailed
        // block below used to emit 19 INFO lines for each of them, i.e. tens of
        // millions of lines per run, each one paying its own i18n lookup.
        // The detail is still available by setting this logger to DEBUG.
        if (LOG.isInfoEnabled()) {
            LOG.info("{}: {}, {}: {}",
                     msg("bitstream-id"), bitstream.getID(),
                     msg("checksum-comparison-result"), info.getChecksumResult().getResultCode());
        }

        if (LOG.isDebugEnabled()) {
            LOG.debug("******************************************************");
            LOG.debug("{}: {}", msg("bitstream-id"), bitstream.getID());
            LOG.debug("{}: {}", msg("bitstream-info-found"), info.isInfoFound());
            LOG.debug("{}: {}", msg("bitstream-marked-deleted"), bitstream.isDeleted());
            LOG.debug("{}: {}", msg("bitstream-found"), info.isBitstreamFound());
            LOG.debug("{}: {}", msg("to-be-processed"), info.isToBeProcessed());
            LOG.debug("{}: {}", msg("internal-id"), bitstream.getInternalId());
            LOG.debug("{}: {}", msg("name"), bitstream.getName());
            LOG.debug("{}: {}", msg("store-number"), bitstream.getStoreNumber());
            LOG.debug("{}: {}", msg("size"), bitstream.getSizeBytes());
            LOG.debug("{}: {}", msg("bitstream-format"), bitstream.getFormat(context) != null
                ? bitstream.getFormat(context).getID() : "-1");
            LOG.debug("{}: {}", msg("user-format-description"), bitstream.getUserFormatDescription());
            LOG.debug("{}: {}", msg("source"), bitstream.getSource());
            LOG.debug("{}: {}", msg("checksum-algorithm"), info.getChecksumAlgorithm());
            LOG.debug("{}: {}", msg("previous-checksum"), info.getExpectedChecksum());
            LOG.debug("{}: {}", msg("previous-checksum-date"), info.getProcessEndDate() != null
                ? DateTimeFormatter.ISO_INSTANT.format(info.getProcessEndDate()) : "unknown");
            LOG.debug("{}: {}", msg("new-checksum"), info.getCurrentChecksum());
            LOG.debug("{}: {}", msg("checksum-comparison-result"), info.getChecksumResult().getResultCode());
        }
    }
}
