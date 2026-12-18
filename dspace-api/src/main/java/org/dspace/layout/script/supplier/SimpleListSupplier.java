/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.layout.script.supplier;

import java.util.List;
import java.util.function.Supplier;

/**
 * Supplies a fixed list of allowed sub-types, as configured in Spring.
 * <p>
 * It is used in {@code dynamic-layout-tool-render-validation.xml} to define the
 * valid sub-types of the {@code dynamicref}, {@code identifier} and {@code link}
 * render types (beans {@code dynamicrefSubTypes}, {@code identifierSubTypes} and
 * {@code linkSubTypes}). Each list is injected into a
 * {@link org.dspace.layout.script.service.impl.DynamicLayoutToolRenderValidatorImpl}
 * that validates the sub-type of a field in the dynamic layout tool.
 *
 * @author Mohamed Eskander (mohamed.eskander at 4science.it)
 */
public class SimpleListSupplier implements Supplier<List<String>> {
    private final List<String> subTypes;
    /**
     * Creates a supplier returning the given list of values.
     *
     * @param subTypes the values to supply
     */
    public SimpleListSupplier(List<String> subTypes) {
        this.subTypes = subTypes;
    }

    @Override
    public List<String> get() {
        return subTypes;
    }
}
