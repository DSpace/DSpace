--
-- The contents of this file are subject to the license and copyright
-- detailed in the LICENSE and NOTICE files at the root of the source
-- tree and available online at
--
-- http://www.dspace.org/license/
--

-----------------------------------------------------------------------------------
-- Index the item_id and collection_id columns of cwf_workflowitem.
--
-- The V6.0 UUID migration (V6.0_2015.08.11__DS-2701_Xml_Workflow_Migration.sql) replaced
-- both columns with UUID columns and recreated only the collection index on H2. Kept in
-- step with the PostgreSQL migration of the same version; IF NOT EXISTS leaves existing
-- indexes alone.
-----------------------------------------------------------------------------------

CREATE INDEX IF NOT EXISTS cwf_workflowitem_item_fk_idx ON cwf_workflowitem(item_id);
CREATE INDEX IF NOT EXISTS cwf_workflowitem_coll_fk_idx ON cwf_workflowitem(collection_id);
