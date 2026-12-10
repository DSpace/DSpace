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
-- both columns with UUID columns, which dropped the indexes xml_workflow_migration.sql had
-- created on them, and did not recreate them. A fresh DSpace 10 database runs that same
-- chain and also ends up with neither index. Installations whose XML workflow tables were
-- first created by the V6 migration already have both indexes; IF NOT EXISTS leaves them.
--
-- Lookups by item (XmlWorkflowItemDAO.findByItem: authorization of bundles and bitstreams
-- of installed items, pool/claimed task and version endpoints, discovery indexing) and by
-- collection (collection deletion, foreign key checks) otherwise scan the whole table.
-----------------------------------------------------------------------------------

CREATE INDEX IF NOT EXISTS cwf_workflowitem_item_fk_idx ON cwf_workflowitem(item_id);
CREATE INDEX IF NOT EXISTS cwf_workflowitem_coll_fk_idx ON cwf_workflowitem(collection_id);
