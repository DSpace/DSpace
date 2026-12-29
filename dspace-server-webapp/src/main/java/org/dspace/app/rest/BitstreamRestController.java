/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.dspace.app.rest.utils.ContextUtil.obtainContext;
import static org.dspace.app.rest.utils.RegexUtils.REGEX_REQUESTMAPPING_IDENTIFIER_AS_UUID;
import static org.springframework.web.bind.annotation.RequestMethod.PUT;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.core.Response;
import org.apache.catalina.connector.ClientAbortException;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.dspace.app.requestitem.RequestItem;
import org.dspace.app.requestitem.service.RequestItemService;
import org.dspace.app.rest.converter.ConverterService;
import org.dspace.app.rest.exception.DSpaceBadRequestException;
import org.dspace.app.rest.model.BitstreamRest;
import org.dspace.app.rest.model.hateoas.BitstreamResource;
import org.dspace.app.rest.utils.ContextUtil;
import org.dspace.app.rest.utils.HttpHeadersInitializer;
import org.dspace.app.rest.utils.Utils;
import org.dspace.authorize.AuthorizeException;
import org.dspace.content.Bitstream;
import org.dspace.content.BitstreamFormat;
import org.dspace.content.service.BitstreamFormatService;
import org.dspace.content.service.BitstreamService;
import org.dspace.core.Context;
import org.dspace.disseminate.service.CitationDocumentService;
import org.dspace.eperson.EPerson;
import org.dspace.services.ConfigurationService;
import org.dspace.services.EventService;
import org.dspace.storage.bitstore.RangeReadableBitStore.RangeReader;
import org.dspace.usage.UsageEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.rest.webmvc.ResourceNotFoundException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PostAuthorize;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/**
 * This is a specialized controller to provide access to the bitstream binary
 * content
 *
 * The mapping for requested endpoint try to resolve a valid UUID, for example
 * <pre>
 * {@code
 * https://<dspace.server.url>/api/core/bitstreams/26453b4d-e513-44e8-8d5b-395f62972eff/content
 * }
 * </pre>
 *
 * @author Andrea Bollini (andrea.bollini at 4science.it)
 * @author Tom Desair (tom dot desair at atmire dot com)
 * @author Frederic Van Reet (frederic dot vanreet at atmire dot com)
 */
@RestController
@RequestMapping("/api/" + BitstreamRest.CATEGORY + "/" + BitstreamRest.PLURAL_NAME
    + REGEX_REQUESTMAPPING_IDENTIFIER_AS_UUID)
public class BitstreamRestController {

    private static final Logger log = org.apache.logging.log4j.LogManager
            .getLogger(BitstreamRestController.class);

    // Bound the number of backend GETs triggered by one request.
    private static final int MAX_NATIVE_RANGES = 16;

    //Most file systems are configured to use block sizes of 4096 or 8192 and our buffer should be a multiple of that.
    private static final int BUFFER_SIZE = 4096 * 10;

    @Autowired
    private BitstreamService bitstreamService;

    @Autowired
    BitstreamFormatService bitstreamFormatService;

    @Autowired
    private EventService eventService;

    @Autowired
    private CitationDocumentService citationDocumentService;

    @Autowired
    private ConfigurationService configurationService;

    @Autowired
    private RequestItemService requestItemService;

    @Autowired
    ConverterService converter;

    @Autowired
    Utils utils;

    /**
     * Retrieve bitstream. An access token (created by request a copy for some files, if enabled) can optionally
     * be used for authorization instead of current user/group.
     * <P>
     * Authorization behavior is controlled by the configuration property
     * {@code core.authorization.bitstream.author.bypass-restrictions}. When enabled (true), authors/submitters
     * can download restricted bitstreams even if they lack explicit READ permissions. When disabled (false - default),
     * normal authorization rules apply to all users including authors.
     *
     * @param uuid bitstream ID
     * @param accessToken request-a-copy access token (optional)
     * @param response HTTP response
     * @param request HTTP request
     * @return response entity with bitstream content
     * @throws IOException if an I/O error occurs
     * @throws SQLException if database error occurs
     * @throws AuthorizeException if user lacks permission and author bypass is disabled
     */
    @PreAuthorize("T(org.apache.commons.lang3.StringUtils).isNotBlank(#accessToken)" +
        " || hasPermission(#uuid, 'BITSTREAM', 'READ')")
    @RequestMapping( method = {RequestMethod.GET, RequestMethod.HEAD}, value = "content")
    public ResponseEntity retrieve(@PathVariable UUID uuid,
                                   @Parameter(value = "accessToken", required = false) String accessToken,
                                   HttpServletResponse response,
                                   HttpServletRequest request) throws IOException, SQLException, AuthorizeException {
        // Any non-null access token will skip the preauthorize check above so we can
        // quickly check here to see if the feature is even enabled. If it is not, throw
        // an authorize exception.
        if (StringUtils.isNotBlank(accessToken) && !requestACopyEnabled()) {
            throw new AuthorizeException("Access by token is not allowed");
        }
        // Obtain context
        Context context = ContextUtil.obtainContext(request);
        // Find bitstream
        Bitstream bit = bitstreamService.find(context, uuid);

        // If an access token is found, immediately authenticate it if request a copy is enabled
        // Even if EPerson is not null and has access, we will treat this token as the primary means of
        // authorizing bitstream download access
        boolean authorizedByAccessToken = false;
        // There may be a way of checking enabled in preauth
        if (StringUtils.isNotBlank(accessToken) && requestACopyEnabled()) {
            RequestItem requestItem = requestItemService.findByAccessToken(context, accessToken);
            // Try authorize by token. An AuthorizeException will be thrown if the token is invalid, expired,
            // for the wrong bitstream, or does not match (see RequestItemService)
            requestItemService.authorizeAccessByAccessToken(context, requestItem, bit, accessToken);
            authorizedByAccessToken = true;
            log.debug("Authorize access by token={} bitstream={}", accessToken, bit.getID());
        }
        // If an authorization error was encountered it will be rethrown by the above method even if the eperson
        // could technically READ the bitstream normally. This is for consistency and clarify of usage - if we
        // want a fallback we will need to reauthenticate as otherwise any eperson could have supplied a non-blank
        // access token here

        if (bit == null || bit.isDeleted()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        // Get EPerson
        EPerson currentUser = context.getCurrentUser();

        // Get bitstream metadata
        Long lastModified = bitstreamService.getLastModified(bit);
        BitstreamFormat format = bit.getFormat(context);
        String mimetype = format.getMIMEType();
        String name = getBitstreamName(bit, format);
        if (StringUtils.isBlank(request.getHeader("Range"))) {
            //We only log a download request when serving a request without Range header. This is because
            //a browser always sends a regular request first to check for Range support.
            eventService.fireEvent(
                new UsageEvent(
                    UsageEvent.Action.VIEW,
                    request,
                    context,
                    bit));
        }

        // Begin actual bitstream delivery
        try {
            // Check if a citation coverpage is valid for this download
            long filesize = bit.getSizeBytes();
            Boolean citationEnabledForBitstream = citationDocumentService.isCitationEnabledForBitstream(bit, context);

            // Generate a special bitstream resource stream depending on whether we are accessing by token
            // or eperson / group access
            org.dspace.app.rest.utils.BitstreamResource bitstreamResource;
            // Check configuration to determine if authors can bypass authorization for restricted bitstreams
            boolean skipAuth = configurationService.getBooleanProperty(
                    "core.authorization.bitstream.author.bypass-restrictions", false);
            if (authorizedByAccessToken) {
                // Get input stream using temporary privileged context
                bitstreamResource = new org.dspace.app.rest.utils.BitstreamResourceAccessByToken(name, uuid,
                                currentUser != null ? currentUser.getID() : null,
                                context.getSpecialGroupUuids(), citationEnabledForBitstream, accessToken);
            } else {
                // Get input stream using default user/group authorization
                bitstreamResource =
                        new org.dspace.app.rest.utils.BitstreamResource(name, uuid,
                                currentUser != null ? currentUser.getID() : null,
                                context.getSpecialGroupUuids(), citationEnabledForBitstream, skipAuth);
            }

            // The database connection is still needed below to check whether the assetstore supports native
            // range retrieval. Each branch below completes the context before the data is streamed, so that the
            // connection doesn't stay open during download/streaming.

            // Set http headers
            HttpHeadersInitializer httpHeadersInitializer = new HttpHeadersInitializer()
                    .withBufferSize(BUFFER_SIZE)
                    .withFileName(name)
                    .withChecksum(bitstreamResource.getChecksum())
                    .withLength(bitstreamResource.contentLength())
                    .withMimetype(mimetype)
                    .with(request)
                    .with(response);

            // Set last modified in headers
            if (lastModified != null) {
                httpHeadersInitializer.withLastModified(lastModified);
            }

            // Determine if we need to send the file as a download or if the browser can open it inline.
            // By default, all files will be downloaded as that is more secure. File formats will only be opened inline
            // if they are listed in the "webui.content_disposition_inline" config and size is less than the
            // configured "webui.content_disposition_threshold" (default = 8MB)
            long dispositionThreshold = configurationService.getLongProperty("webui.content_disposition_threshold",
                                                                             8388608);
            if (checkFormatForContentDispositionInline(format) &&
                filesize <= dispositionThreshold) {
                httpHeadersInitializer.withDisposition(HttpHeadersInitializer.CONTENT_DISPOSITION_INLINE);
            } else {
                httpHeadersInitializer.withDisposition(HttpHeadersInitializer.CONTENT_DISPOSITION_ATTACHMENT);
            }

            // Send the data
            if (httpHeadersInitializer.isValid()) {
                HttpHeaders httpHeaders = httpHeadersInitializer.initialiseHeaders();
                // HEAD requests do not require an S3 input stream.
                if (RequestMethod.HEAD.name().equals(request.getMethod())) {
                    log.debug("HEAD request - no response body");
                    context.complete();
                    return ResponseEntity.ok().headers(httpHeaders).build();
                }
                String rangeHeader = request.getHeader(HttpHeaders.RANGE);
                // Native range retrieval for supported assetstores. Requests authorized by access token, with
                // citation cover page or with the author bypass enabled keep using the default mechanism below,
                // because native range retrieval always performs a regular READ authorization check.
                if (RequestMethod.GET.name().equals(request.getMethod())
                    && !authorizedByAccessToken
                    && !skipAuth
                    && !Boolean.TRUE.equals(citationEnabledForBitstream)
                    && StringUtils.isNotBlank(rangeHeader)
                    && bitstreamService.supportsRange(bit)) {

                    // Evaluate before parsing Range: a failed If-Range also suppresses a possible 416.
                    String ifRange = request.getHeader(HttpHeaders.IF_RANGE);
                    if (ifRange != null) {
                        Enumeration<String> validators = request.getHeaders(HttpHeaders.IF_RANGE);
                        boolean single = validators != null && validators.hasMoreElements()
                            && ifRange.equals(validators.nextElement()) && !validators.hasMoreElements();
                        if (!single || !matchesIfRange(ifRange, httpHeaders.getFirst(HttpHeaders.ETAG))) {
                            context.complete();
                            log.debug("If-Range mismatch or unusable validator: full response for {}", uuid);
                            // A Resource response would let Spring MVC apply the original Range again.
                            try (InputStream input = bitstreamResource.getInputStream()) {
                                copyDownloadHeaders(httpHeaders, response);
                                response.setStatus(HttpServletResponse.SC_OK);
                                response.setContentLengthLong(filesize);
                                OutputStream output = response.getOutputStream();
                                input.transferTo(output);
                                output.flush();
                            }
                            return null;
                        }
                        log.debug("If-Range strong ETag matched for {}", uuid);
                    }

                    List<HttpRange> ranges;
                    try {
                        ranges = HttpRange.parseRanges(rangeHeader);
                    } catch (IllegalArgumentException e) {
                        context.complete();
                        return ResponseEntity.status(416).header(HttpHeaders.CONTENT_RANGE, "bytes */" + filesize)
                                             .build();
                    }
                    List<ByteSpan> spans = new ArrayList<>();
                    if (filesize > 0 && ranges.size() <= MAX_NATIVE_RANGES) {
                        for (HttpRange range : ranges) {
                            long start = range.getRangeStart(filesize);
                            long end = range.getRangeEnd(filesize);
                            if (start >= 0 && start <= end && end < filesize) {
                                spans.add(new ByteSpan(start, end));
                            }
                        }
                    }
                    if (spans.isEmpty()) {
                        context.complete();
                        return ResponseEntity.status(416).header(HttpHeaders.CONTENT_RANGE, "bytes */" + filesize)
                                             .build();
                    }
                    if (spans.size() == 1) {
                        ByteSpan span = spans.get(0);
                        sendNativeRange(context, bit, span.start(), span.length(), filesize, httpHeaders, response);
                    } else {
                        sendNativeMultipart(context, bit, spans, filesize, httpHeaders, response);
                    }
                    return null;
                }
                // Spring determines the final length when converting a Resource to regions.
                if (StringUtils.isNotBlank(rangeHeader)) {
                    httpHeaders.remove(HttpHeaders.CONTENT_LENGTH);
                }
                // Existing DSpace download mechanism.
                context.complete();
                return ResponseEntity.ok().headers(httpHeaders).body(bitstreamResource);
            }
            context.complete();

        } catch (ClientAbortException ex) {
            log.debug("Client aborted the request before the download was completed. " +
                          "Client is probably switching to a Range request.", ex);
        }
        return null;
    }

    /**
     * Stream a single byte range directly from a range-aware assetstore
     * (see {@link org.dspace.storage.bitstore.RangeReadableBitStore}) as a
     * {@code 206 Partial Content} response. The context is always completed by this method,
     * so that the database connection is released before the data is streamed to the client.
     *
     * @param context   DSpace context, completed by this method
     * @param bitstream the bitstream to stream
     * @param offset    zero-based position of the first byte to send
     * @param length    number of bytes to send
     * @param totalSize total size of the bitstream in bytes, used for the {@code Content-Range} header
     * @param headers   response headers prepared for the download; {@code Content-Length} and
     *                  {@code Content-Range} are replaced by range specific values
     * @param response  the HTTP response to write to
     * @throws IOException        if reading from the assetstore or writing the response fails,
     *                            including a premature end of the range stream
     * @throws SQLException       if database error
     * @throws AuthorizeException if the current user is not allowed to READ the bitstream
     */
    private void sendNativeRange(Context context, Bitstream bitstream, long offset, long length, long totalSize,
                                 HttpHeaders headers, HttpServletResponse response)
        throws IOException, SQLException, AuthorizeException {

        long end = offset + length - 1;
        log.debug("Native range retrieval: bitstream={}, offset={}, length={}, totalSize={}", bitstream.getID(),
                  offset, length, totalSize);

        InputStream rangeStream;
        try {
            rangeStream = bitstreamService.retrieveRange(context, bitstream, offset, length);
        } finally {
            // Release the database connection before streaming, also if the retrieval failed.
            context.complete();
        }

        try (InputStream input = rangeStream) {
            copyDownloadHeaders(headers, response);
            response.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
            response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes " + offset + "-" + end + "/" + totalSize);
            response.setContentLengthLong(length);
            OutputStream output = response.getOutputStream();
            copyRange(input, output, length, new byte[BUFFER_SIZE]);
            output.flush();
        }
    }

    private record ByteSpan(long start, long end) {
        long length() {
            return end - start + 1;
        }
    }

    private static void copyRange(InputStream input, OutputStream output, long remaining, byte[] buffer)
        throws IOException {
        while (remaining > 0) {
            int read = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
            if (read < 0) {
                throw new EOFException("Unexpected end of S3 range stream");
            }
            output.write(buffer, 0, read);
            remaining -= read;
        }
    }

    /**
     * Stream one authorized range at a time. Count the same framing bytes that we write.
     */
    private void sendNativeMultipart(Context context, Bitstream bitstream, List<ByteSpan> spans, long size,
                                     HttpHeaders headers, HttpServletResponse response)
        throws IOException, SQLException, AuthorizeException {
        final RangeReader reader;
        final UUID id;
        try {
            id = bitstream.getID();
            reader = bitstreamService.prepareRangeReader(context, bitstream);
        } finally {
            // Complete even if authorization or store resolution fails, before any S3 GET or client write.
            context.complete();
        }

        String boundary = "dspace-" + UUID.randomUUID();
        String type = headers.getFirst(HttpHeaders.CONTENT_TYPE);
        if (StringUtils.isBlank(type) || type.contains("\r") || type.contains("\n")) {
            type = "application/octet-stream";
        }
        byte[] closing = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII);
        long length = closing.length;
        List<byte[]> prefixes = new ArrayList<>();
        for (ByteSpan span : spans) {
            String delimiter = prefixes.isEmpty() ? "--" : "\r\n--";
            byte[] prefix = (delimiter + boundary + "\r\nContent-Type: " + type
                + "\r\nContent-Range: bytes " + span.start() + "-" + span.end() + "/" + size + "\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII);
            prefixes.add(prefix);
            length = Math.addExact(Math.addExact(length, prefix.length), span.length());
        }

        byte[] buffer = new byte[BUFFER_SIZE];
        for (int i = 0; i < spans.size(); i++) {
            ByteSpan span = spans.get(i);
            log.debug("Native multipart retrieval: bitstream={}, offset={}, length={}, totalSize={}",
                      id, span.start(), span.length(), size);
            try (InputStream input = reader.open(span.start(), span.length())) {
                if (i == 0) {
                    copyDownloadHeaders(headers, response);
                    response.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
                    response.setContentType("multipart/byteranges; boundary=" + boundary);
                    response.setContentLengthLong(length);
                }
                OutputStream output = response.getOutputStream();
                output.write(prefixes.get(i));
                copyRange(input, output, span.length(), buffer);
            }
        }
        OutputStream output = response.getOutputStream();
        output.write(closing);
        output.flush();
    }

    /**
     * RFC 9110 section 13.1.5 requires strong comparison. A timestamp alone cannot establish
     * that this asset was never modified twice in one second, so fail closed for HTTP dates.
     * Compare against exactly the quoted ETag used when writing the response.
     */
    private static boolean matchesIfRange(String validator, String etag) {
        if (StringUtils.isBlank(etag)) {
            return false;
        }
        String tag = validator.trim();
        if (tag.length() < 2 || tag.charAt(0) != '"' || tag.charAt(tag.length() - 1) != '"') {
            return false;
        }
        return tag.equals(quoteETag(etag));
    }

    /**
     * Copy all headers from the given {@link HttpHeaders} to the given {@link HttpServletResponse}
     * @param headers
     * @param response
     */
    private static void copyDownloadHeaders(HttpHeaders headers, HttpServletResponse response) {
        headers.forEach((name, values) -> {
            if (HttpHeaders.ETAG.equalsIgnoreCase(name)) {
                // Written without Spring, so quote the ETag ourselves
                values.forEach(value -> response.addHeader(name, quoteETag(value)));
            } else if (!HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(name) &&
                !HttpHeaders.CONTENT_RANGE.equalsIgnoreCase(name)) {
                values.forEach(value -> response.addHeader(name, value));
            }
        });
    }

    /**
     * Add quotes to the ETag if missing.
     */
    private static String quoteETag(String etag) {
        if (etag.startsWith("\"") || etag.startsWith("W/\"")) {
            return etag;
        }
        return "\"" + etag + "\"";
    }

    /**
     * Get the name for attachment disposition headers
     * @param bit bitstream
     * @param format bitstream format
     * @return name
     */
    private String getBitstreamName(Bitstream bit, BitstreamFormat format) {
        String name = bit.getName();
        if (name == null) {
            // give a default name to the file based on the UUID and the primary extension of the format
            name = bit.getID().toString();
            if (format != null && format.getExtensions() != null && format.getExtensions().size() > 0) {
                name += "." + format.getExtensions().get(0);
            }
        }
        return name;
    }

    /**
     * Check for a success or other non-error response message
     * @param response HTTP resposnse
     * @return success or redirection code indication as boolean
     */
    private boolean isNotAnErrorResponse(HttpServletResponse response) {
        Response.Status.Family responseCode = Response.Status.Family.familyOf(response.getStatus());
        return responseCode.equals(Response.Status.Family.SUCCESSFUL)
            || responseCode.equals(Response.Status.Family.REDIRECTION);
    }

    /**
     * Check if a Bitstream of the specified format should be opened inline (i.e. "content-disposition: inline")
     * instead of the default behavior of always downloading (i.e. "content-disposition: attachment").
     * <P>
     * NOTE that downloading via "attachment" is more secure, as the user's browser will not attempt to process or
     * display the file. But, downloading via "inline" may be seen as more user-friendly for common formats.
     * @param format BitstreamFormat
     * @return true if format is configured to be opened inline ("inline"). false if always download ("attachment")
     */
    private boolean checkFormatForContentDispositionInline(BitstreamFormat format) {
        // Undefined or Unknown formats should ALWAYS be downloaded for additional security.
        if (format == null || format.getSupportLevel() == BitstreamFormat.UNKNOWN) {
            return false;
        }

        // Return false for BANNED inline formats. Some formats, especially XML / HTML / Javascript based formats,
        // when loaded inline may be susceptible to XSS attacks. Therefore, we will refuse to allow those formats to be
        // displayed inline for security purposes.
        // NOTE: "+xml" in this list will match any MIME Type that ends in "+xml", as those are XML-based formats.
        List<String> bannedInlineFormats = List.of("text/html", "text/javascript", "text/xml", "application/xml",
                                             "+xml");
        for (String bannedInlineFormat : bannedInlineFormats) {
            // If our format MIME Type contains one of the banned inline formats, we refuse to display it inline
            if (format.getMIMEType().contains(bannedInlineFormat)) {
                return false;
            }
        }

        // Load formats configured to allow inline display
        List<String> formats = List.of(configurationService.
                                                     getArrayProperty("webui.content_disposition_inline"));

        // See if the passed in format's MIME type or file extension is listed.
        boolean inline = formats.contains(format.getMIMEType());
        if (!inline) {
            for (String ext : format.getExtensions()) {
                if (formats.contains(ext)) {
                    inline = true;
                    break;
                }
            }
        }
        return inline;
    }

    /**
     * Quick check to see if request a copy is enabled. If not, for safety, we'll deny any downoads
     * @return true or false
     */
    private boolean requestACopyEnabled() {
        // If the feature is not enabled, throw exception
        if (configurationService.getProperty("request.item.type") != null) {
            return true;
        }
        return false;
    }

    /**
     * This method will update the bitstream format of the bitstream that corresponds to the provided bitstream uuid.
     *
     * @param uuid The UUID of the bitstream for which to update the bitstream format
     * @param request  The request object
     * @return The wrapped resource containing the bitstream which in turn contains the bitstream format
     * @throws SQLException       If something goes wrong in the database
     */
    @RequestMapping(method = PUT, consumes = {"text/uri-list"}, value = "format")
    @PreAuthorize("hasPermission(#uuid, 'BITSTREAM','WRITE')")
    @PostAuthorize("returnObject != null")
    public BitstreamResource updateBitstreamFormat(@PathVariable UUID uuid,
                                                   HttpServletRequest request) throws SQLException {

        Context context = obtainContext(request);

        List<BitstreamFormat> bitstreamFormats = utils.constructBitstreamFormatList(request, context);

        if (bitstreamFormats.size() > 1) {
            throw new DSpaceBadRequestException("Only one bitstream format is allowed");
        }

        BitstreamFormat bitstreamFormat = bitstreamFormats.stream().findFirst()
                .orElseThrow(() -> new DSpaceBadRequestException("No valid bitstream format was provided"));

        Bitstream bitstream = bitstreamService.find(context, uuid);

        if (bitstream == null) {
            throw new ResourceNotFoundException("Bitstream with id: " + uuid + " not found");
        }

        bitstream.setFormat(context, bitstreamFormat);

        context.commit();

        BitstreamRest bitstreamRest = converter.toRest(context.reloadEntity(bitstream), utils.obtainProjection());
        return converter.toResource(bitstreamRest);
    }
}
