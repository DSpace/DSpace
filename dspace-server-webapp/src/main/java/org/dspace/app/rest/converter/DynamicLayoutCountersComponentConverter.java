/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.converter;

import java.util.List;
import java.util.stream.Collectors;

import org.dspace.app.rest.model.DynamicLayoutSectionRest;
import org.dspace.app.rest.model.DynamicLayoutSectionRest.DynamicLayoutCountersComponentRest;
import org.dspace.app.rest.model.DynamicLayoutSectionRest.DynamicLayoutCountersComponentRest.CounterSettingsRest;
import org.dspace.layout.DynamicLayoutCountersComponent;
import org.dspace.layout.DynamicLayoutCountersComponent.CounterSettings;
import org.dspace.layout.DynamicLayoutSectionComponent;
import org.springframework.stereotype.Component;

/**
 * converter for component {@link DynamicLayoutCountersComponent}
 *
 * @author Corrado Lombardi (corrado.lombardi at 4science.it)
 *
 */
@Component
public class DynamicLayoutCountersComponentConverter implements DynamicLayoutSectionComponentConverter {
    @Override
    public boolean support(DynamicLayoutSectionComponent component) {
        return component instanceof DynamicLayoutCountersComponent;
    }

    @Override
    public DynamicLayoutSectionRest.DynamicLayoutSectionComponentRest convert(DynamicLayoutSectionComponent component) {
        DynamicLayoutCountersComponent counters = (DynamicLayoutCountersComponent) component;
        List<CounterSettingsRest> settings = counters.getCounterSettingsList().stream()
            .map(this::convertCounterSetting)
            .collect(Collectors.toList());
        return new DynamicLayoutCountersComponentRest(counters.getStyle(), settings);
    }

    private CounterSettingsRest convertCounterSetting(CounterSettings setting) {
        return new CounterSettingsRest(setting.getDiscoveryConfigurationName(), setting.getIcon(),
            setting.getLabel(), setting.getLink());
    }
}
