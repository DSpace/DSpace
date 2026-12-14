/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.layout;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.dspace.app.rest.DynamicLayoutTabMetadataSecurityRestController;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.authorize.AuthorizeException;
import org.dspace.builder.DynamicLayoutTabBuilder;
import org.dspace.builder.EntityTypeBuilder;
import org.dspace.content.EntityType;
import org.dspace.content.MetadataField;
import org.dspace.content.MetadataSchemaEnum;
import org.dspace.content.service.MetadataFieldService;
import org.dspace.layout.DynamicLayoutTab;
import org.dspace.layout.LayoutSecurity;
import org.dspace.layout.service.DynamicLayoutTabService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

public class DynamicLayoutTabMetadataSecurityRestControllerIT extends AbstractControllerIntegrationTest {

    @Autowired
    private DynamicLayoutTabMetadataSecurityRestController controller;

    @Autowired
    private DynamicLayoutTabService realTabService;

    @Autowired
    private MetadataFieldService metadataFieldService;

    private DynamicLayoutTabService tabService;

    private Object target;

    @Before
    public void injectSpy() {
        target = AopTestUtils.getUltimateTargetObject(controller);
        tabService = spy(realTabService);
        ReflectionTestUtils.setField(target, "tabService", tabService);
    }

    @After
    public void restoreService() {
        ReflectionTestUtils.setField(target, "tabService", realTabService);
    }

    @Test
    public void addMetadatasecurityKeepsAuthorizationErrorsAsForbidden() throws Exception {
        context.turnOffAuthorisationSystem();
        MetadataField isbn = metadataFieldService.findByElement(context, MetadataSchemaEnum.DC.getName(),
            "identifier", "isbn");
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("Tab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Tab header")
            .build();
        context.restoreAuthSystemState();

        doThrow(new AuthorizeException("not allowed")).when(tabService).update(any(), any(DynamicLayoutTab.class));

        String token = getAuthToken(admin.getEmail(), password);
        getClient(token).perform(post("/api/layout/tabs/" + tab.getID() + "/securitymetadata")
                .contentType(MediaType.parseMediaType("text/uri-list"))
                .content("http://localhost/api/core/metadatafields/" + isbn.getID()))
            .andExpect(status().isForbidden());
    }

    @Test
    public void removeMetadatasecurityKeepsAuthorizationErrorsAsForbidden() throws Exception {
        context.turnOffAuthorisationSystem();
        MetadataField isbn = metadataFieldService.findByElement(context, MetadataSchemaEnum.DC.getName(),
            "identifier", "isbn");
        EntityType eType = EntityTypeBuilder.createEntityTypeBuilder(context, "Publication").build();
        DynamicLayoutTab tab = DynamicLayoutTabBuilder.createTab(context, eType, 0)
            .withShortName("Tab")
            .withSecurity(LayoutSecurity.PUBLIC)
            .withHeader("Tab header")
            .addMetadatasecurity(isbn)
            .build();
        context.restoreAuthSystemState();

        doThrow(new AuthorizeException("not allowed")).when(tabService).update(any(), any(DynamicLayoutTab.class));

        String token = getAuthToken(admin.getEmail(), password);
        getClient(token).perform(delete("/api/layout/tabs/" + tab.getID() + "/securitymetadata/" + isbn.getID()))
            .andExpect(status().isForbidden());
    }
}
