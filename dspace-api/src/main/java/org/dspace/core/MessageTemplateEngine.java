/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.context.ITemplateContext;
import org.thymeleaf.dialect.AbstractProcessorDialect;
import org.thymeleaf.engine.AttributeName;
import org.thymeleaf.exceptions.TemplateEngineException;
import org.thymeleaf.model.IAttribute;
import org.thymeleaf.model.IProcessableElementTag;
import org.thymeleaf.processor.AbstractProcessor;
import org.thymeleaf.processor.IProcessor;
import org.thymeleaf.processor.element.IElementTagProcessor;
import org.thymeleaf.processor.element.IElementTagStructureHandler;
import org.thymeleaf.processor.element.MatchingAttributeName;
import org.thymeleaf.processor.element.MatchingElementName;
import org.thymeleaf.standard.StandardDialect;
import org.thymeleaf.standard.expression.IStandardExpressionParser;
import org.thymeleaf.standard.expression.StandardExpressions;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.StringTemplateResolver;

/**
 * Renders the plain text templates of {@link Email} and {@link LDN} messages with
 * <a href="https://www.thymeleaf.org/">Thymeleaf</a>, in its {@code TEXT} template mode.
 * <p>
 * Every template can use two variables:
 * <ul>
 *   <li>{@code params}: the arguments added to the message, indexed by number in the
 *       order they were added. Example: {@code [(${params[0]})]}</li>
 *   <li>{@code config}: the DSpace configuration properties named in
 *       {@code message.templates.allowed-config}, indexed by name.
 *       Example: {@code [(${config.get('dspace.name')})]}</li>
 * </ul>
 * <p>
 * A template can set message headers with an element carrying attributes in the {@code mail}
 * namespace. The attribute name is the header name and its value is a Thymeleaf standard
 * expression. Example: {@code [# mail:subject="|${config.get('dspace.name')}: Account Registration|" /]}
 * <p>
 * As with Velocity, which DSpace used before, a line that holds nothing but element tags or
 * parser-level comments (opened with {@code /*[-} and closed with {@code -]*}&#47;) is left out of
 * the output entirely, so templates can keep their comments and conditional blocks on lines of
 * their own.
 * <p>
 * Thymeleaf restricts what template expressions can do: they cannot create objects, call static
 * methods or reach reflection members such as {@code Class.forName()}.
 */
final class MessageTemplateEngine {
    /** Namespace of the attributes that set message headers. */
    static final String HEADER_PREFIX = "mail";

    /** Context variable collecting the headers set by a template. Not a valid expression name. */
    private static final String HEADERS_VARIABLE = MessageTemplateEngine.class.getName() + ".headers";

    private static final TemplateEngine TEMPLATE_ENGINE = createTemplateEngine();

    private MessageTemplateEngine() { }

    /**
     * Render a message template.
     *
     * @param template the template text.
     * @param params the arguments of the message, available to the template as {@code params}.
     * @return the rendered text and the headers set by the template.
     * @throws TemplateEngineException if the template is invalid or could not be rendered.
     */
    static RenderedMessage render(String template, List<Object> params) {
        Map<String, String> headers = new HashMap<>();
        Context context = new Context();
        // Pass a restricted (via configuration) list of resolved Configuration keys and values, for
        // template lookup
        context.setVariable("config", Utils.getAllowedTemplateConfig());
        context.setVariable("params", Collections.unmodifiableList(params));
        context.setVariable(HEADERS_VARIABLE, headers);
        String text = TEMPLATE_ENGINE.process(removeDirectiveLines(template), context);
        return new RenderedMessage(text, Collections.unmodifiableMap(headers));
    }

    /**
     * The result of rendering a message template.
     *
     * @param text the rendered text.
     * @param headers the headers set by the template, by name.
     */
    record RenderedMessage(String text, Map<String, String> headers) { }

    /**
     * Remove the line breaks of lines that contain only element tags (such as
     * {@code [# th:if="..."]} or {@code [/]}) and parser-level comments, along with the
     * whitespace around them. A comment or tag may span several lines.
     *
     * @param template the template text.
     * @return the template without the line breaks of directive-only lines.
     */
    static String removeDirectiveLines(String template) {
        StringBuilder result = new StringBuilder(template.length());
        int lineStart = 0;
        while (lineStart < template.length()) {
            StringBuilder directives = new StringBuilder();
            int position = skipBlanks(template, lineStart);
            int directiveEnd;
            while ((directiveEnd = findDirectiveEnd(template, position)) >= 0) {
                directives.append(template, position, directiveEnd);
                position = skipBlanks(template, directiveEnd);
            }
            if (!directives.isEmpty()
                    && (position == template.length() || template.charAt(position) == '\n')) {
                result.append(directives);
                lineStart = position + 1;
            } else {
                int lineEnd = template.indexOf('\n', position);
                lineEnd = lineEnd < 0 ? template.length() : lineEnd + 1;
                result.append(template, lineStart, lineEnd);
                lineStart = lineEnd;
            }
        }
        return result.toString();
    }

    private static int skipBlanks(String template, int position) {
        while (position < template.length() && " \t\r".indexOf(template.charAt(position)) >= 0) {
            position++;
        }
        return position;
    }

    /**
     * Find the end of the element tag or parser-level comment starting at a position.
     *
     * @param template the template text.
     * @param position where the tag or comment would start.
     * @return the position after the tag or comment, or -1 if there is none at this position.
     */
    private static int findDirectiveEnd(String template, int position) {
        if (template.startsWith("/*[-", position)) {
            int commentEnd = template.indexOf("-]*/", position);
            return commentEnd < 0 ? -1 : commentEnd + 4;
        }
        if (template.startsWith("[#", position) || template.startsWith("[/", position)) {
            char quote = 0;
            for (int i = position + 2; i < template.length(); i++) {
                char c = template.charAt(i);
                if (quote != 0) {
                    if (c == quote) {
                        quote = 0;
                    }
                } else if (c == '"' || c == '\'') {
                    quote = c;
                } else if (c == ']') {
                    return i + 1;
                }
            }
        }
        return -1;
    }

    private static TemplateEngine createTemplateEngine() {
        StringTemplateResolver templateResolver = new StringTemplateResolver();
        templateResolver.setTemplateMode(TemplateMode.TEXT);

        TemplateEngine templateEngine = new TemplateEngine();
        templateEngine.setTemplateResolver(templateResolver);
        templateEngine.addDialect(new HeaderDialect());
        return templateEngine;
    }

    /**
     * Dialect providing the {@code mail:*} header attributes.
     */
    private static final class HeaderDialect extends AbstractProcessorDialect {
        HeaderDialect() {
            super("DSpace message headers", HEADER_PREFIX, StandardDialect.PROCESSOR_PRECEDENCE);
        }

        @Override
        public Set<IProcessor> getProcessors(String dialectPrefix) {
            return Set.of(new HeaderProcessor(dialectPrefix));
        }
    }

    /**
     * Evaluates the {@code mail:*} attributes of an element into message headers and removes the
     * element from the output.
     */
    private static final class HeaderProcessor extends AbstractProcessor implements IElementTagProcessor {
        private final String dialectPrefix;

        HeaderProcessor(String dialectPrefix) {
            super(TemplateMode.TEXT, StandardDialect.PROCESSOR_PRECEDENCE);
            this.dialectPrefix = dialectPrefix;
        }

        @Override
        public MatchingElementName getMatchingElementName() {
            return null;
        }

        @Override
        public MatchingAttributeName getMatchingAttributeName() {
            return MatchingAttributeName.forAllAttributesWithPrefix(getTemplateMode(), dialectPrefix);
        }

        @Override
        @SuppressWarnings("unchecked")
        public void process(ITemplateContext context, IProcessableElementTag tag,
                            IElementTagStructureHandler structureHandler) {
            Map<String, String> headers = (Map<String, String>) context.getVariable(HEADERS_VARIABLE);
            IStandardExpressionParser parser = StandardExpressions.getExpressionParser(context.getConfiguration());
            for (IAttribute attribute : tag.getAllAttributes()) {
                AttributeName name = attribute.getAttributeDefinition().getAttributeName();
                if (dialectPrefix.equals(name.getPrefix())) {
                    Object value = parser.parseExpression(context, attribute.getValue()).execute(context);
                    headers.put(name.getAttributeName(), value == null ? null : value.toString());
                }
            }
            structureHandler.removeElement();
        }
    }
}
