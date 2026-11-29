--
-- Add deleted_at column to invoices table for soft deletion
--

ALTER TABLE migrated_data."invoice" ADD COLUMN IF NOT EXISTS deleted_at timestamp(6) with time zone DEFAULT NULL;
