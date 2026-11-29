ALTER TABLE migrated_data.item
    DROP CONSTRAINT item_vat_type_check;

UPDATE migrated_data.item
SET vat_type = UPPER(vat_type)
WHERE vat_type IN ('netto', 'brutto');

ALTER TABLE migrated_data.item
    ALTER COLUMN vat_type SET DEFAULT 'NETTO';

ALTER TABLE migrated_data.item
    ADD CONSTRAINT item_vat_type_check
        CHECK (vat_type IN ('NETTO', 'BRUTTO'));
