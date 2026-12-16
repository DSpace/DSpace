/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.xoai.data;

import com.lyncode.xoai.dataprovider.core.Set;
import org.dspace.content.Collection;
import org.dspace.content.Community;

/**
 * @author Lyncode Development Team (dspace at lyncode dot com)
 */
public class DSpaceSet extends Set {
    private static final String DefaultName = "undefined";

    private DSpaceSet(String setSpec, String setName) {
        super(setSpec, setName);
    }

    public static String checkName(String name) {
        if (name != null && !name.trim().equals("")) {
            return name;
        }
        return DefaultName;
    }

    public static Set newDSpaceCommunitySet(String handle, String name) {

        return new Set("com_" + handle.replace('/', '_'), checkName(name));
    }

    public static Set newDSpaceCollectionSet(String handle, String name) {
        return new Set("col_" + handle.replace('/', '_'), checkName(name));
    }

    public static DSpaceSet newDSpaceDDCSet(String ddc) {
        return new DSpaceSet("ddc:" + ddc, "DDC " + ddc);
    }

    public DSpaceSet(Community c) {
        super("com_" + c.getHandle().replace('/', '_'), checkName(c.getName()));
    }

    public DSpaceSet(Collection c) {
        super("col_" + c.getHandle().replace('/', '_'), checkName(c.getName()));
    }


    @Override
    public int hashCode() {
        return getSetSpec().hashCode();
    }

    @Override
    public boolean equals(Object o) {
        if (o == this) {
            return true;
        }
        if (!(o instanceof DSpaceSet)) {
            return false;
        }
        DSpaceSet other = (DSpaceSet) o;
        return getSetSpec().equals(other.getSetSpec());
    }
}
