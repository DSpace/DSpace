--
-- The contents of this file are subject to the license and copyright
-- detailed in the LICENSE and NOTICE files at the root of the source
-- tree and available online at
--
-- http://www.dspace.org/license/
--

-- Widen the netid columns to fit SAML identifiers. The longest is a formatted persistent name identifier
-- (eduPersonTargetedID): two entity IDs (max. 1024 characters each), an identifier (max. 256) and two separators.
-- This stays below the maximum size of a PostgreSQL index entry, which applies because eperson.netid is unique.
ALTER TABLE eperson ALTER COLUMN netid SET DATA TYPE VARCHAR(2306);
ALTER TABLE registrationdata ALTER COLUMN net_id SET DATA TYPE VARCHAR(2306);
