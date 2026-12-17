/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.model;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

/**
 * A row of a {@link DynamicLayoutTabRest} resource.
 *
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 *
 */
public class DynamicLayoutRowRest {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Size(max = 255)
    private String style;

    @Valid
    private List<DynamicLayoutCellRest> cells = new ArrayList<>();

    /**
     * Returns the style.
     */
    public String getStyle() {
        return style;
    }

    /**
     * Sets the style.
     */
    public void setStyle(String style) {
        this.style = style;
    }

    /**
     * Returns the cells.
     */
    public List<DynamicLayoutCellRest> getCells() {
        return cells;
    }

    /**
     * Sets the cells.
     */
    public void setCells(List<DynamicLayoutCellRest> cells) {
        this.cells = cells;
    }

}
