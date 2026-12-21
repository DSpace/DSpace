/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.List;
import java.util.Map;

import org.dspace.AbstractDSpaceTest;
import org.dspace.core.MessageTemplateEngine.RenderedMessage;
import org.junit.Test;
import org.thymeleaf.exceptions.TemplateEngineException;

/**
 * Tests for {@link MessageTemplateEngine}.
 */
public class MessageTemplateEngineTest extends AbstractDSpaceTest {

    @Test
    public void testRenderParamsAndConfig() {
        RenderedMessage message = MessageTemplateEngine.render(
                "Hello [(${params[0]})], welcome to [(${config.get('dspace.name')})].", List.of("John"));

        assertEquals("Hello John, welcome to "
                + kernelImpl.getConfigurationService().getProperty("dspace.name") + ".", message.text());
    }

    @Test
    public void testParamsAreNotEvaluated() {
        RenderedMessage message = MessageTemplateEngine.render(
                "Title: [(${params[0]})]", List.of("[(${config.get('mail.admin')})] #set($x = 1) [/]"));

        assertEquals("Title: [(${config.get('mail.admin')})] #set($x = 1) [/]", message.text());
    }

    @Test
    public void testConditionalBlocks() {
        String template = "Start\n"
                + "[# th:if=\"${params[0] != ''}\"]\n"
                + "Message: [(${params[0]})]\n"
                + "[/]\n"
                + "End\n";

        assertEquals("Start\nMessage: hi\nEnd\n", MessageTemplateEngine.render(template, List.of("hi")).text());
        assertEquals("Start\nEnd\n", MessageTemplateEngine.render(template, List.of("")).text());
    }

    @Test
    public void testHeaders() {
        RenderedMessage message = MessageTemplateEngine.render(
                "[# mail:subject='|About \"${params[0]}\"|' mail:charset=\"'UTF-8'\" /]\nBody\n", List.of("it"));

        assertEquals("Body\n", message.text());
        assertEquals(Map.of("subject", "About \"it\"", "charset", "UTF-8"), message.headers());
    }

    @Test
    public void testRemoveDirectiveLines() {
        String template = "/*[- A comment\n"
                + "     over two lines -]*/\n"
                + "  [# th:if=\"${a[0] == ']'}\"]  \n"
                + "Text [# th:if=\"${b}\"]inline[/] text\n"
                + "[/][# th:if=\"${c}\"]\r\n"
                + "[(${d})]\n"
                + "[/]";

        assertEquals("/*[- A comment\n"
                + "     over two lines -]*/"
                + "[# th:if=\"${a[0] == ']'}\"]"
                + "Text [# th:if=\"${b}\"]inline[/] text\n"
                + "[/][# th:if=\"${c}\"]"
                + "[(${d})]\n"
                + "[/]", MessageTemplateEngine.removeDirectiveLines(template));
    }

    @Test
    public void testExpressionsCannotInstantiateObjects() {
        assertThrows(TemplateEngineException.class, () -> MessageTemplateEngine.render(
                "[(${new java.lang.ProcessBuilder('id').start()})]", List.of()));
    }

    @Test
    public void testExpressionsCannotCallStaticMethods() {
        assertThrows(TemplateEngineException.class, () -> MessageTemplateEngine.render(
                "[(${@java.lang.Runtime@getRuntime()})]", List.of()));
        assertThrows(TemplateEngineException.class, () -> MessageTemplateEngine.render(
                "[(${T(java.lang.Runtime).getRuntime()})]", List.of()));
    }

    @Test
    public void testExpressionsCannotUseReflection() {
        assertThrows(TemplateEngineException.class, () -> MessageTemplateEngine.render(
                "[(${params.getClass().forName('java.lang.Runtime')})]", List.of()));
        assertThrows(TemplateEngineException.class, () -> MessageTemplateEngine.render(
                "[(${params.getClass().getClassLoader()})]", List.of()));
    }

    @Test
    public void testParamsCannotBeModified() {
        assertThrows(TemplateEngineException.class, () -> MessageTemplateEngine.render(
                "[(${params.add('x')})]", List.of()));
    }
}
