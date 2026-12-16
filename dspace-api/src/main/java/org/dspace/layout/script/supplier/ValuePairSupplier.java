/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout.script.supplier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.dspace.content.authority.service.ChoiceAuthorityService;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Supplies the allowed sub-types for the {@code valuepair} render type: the names
 * of all the choice authorities known to the {@link ChoiceAuthorityService}.
 * The list is computed on every call, so it always reflects the current configuration.
 * <p>
 * It is wired as the {@code subTypes} of the {@code valuepairRenderValidator} bean in
 * {@code dynamic-layout-tool-render-validation.xml}, and is used by
 * {@link org.dspace.layout.script.service.impl.DynamicLayoutToolRenderValidatorImpl}
 * to check the sub-type of a {@code valuepair} field in the dynamic layout tool.
 *
 * @author Mohamed Eskander (mohamed.eskander at 4science.it)
 */
public class ValuePairSupplier implements Supplier<List<String>> {

    @Autowired
    private ChoiceAuthorityService choiceAuthorityService;

    @Override
    public List<String> get() {
        return new ArrayList<>(choiceAuthorityService.getChoiceAuthoritiesNames());
    }
}
