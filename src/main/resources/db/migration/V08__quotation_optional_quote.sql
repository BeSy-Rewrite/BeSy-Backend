-- Allow quotations that are only listed as references (supplier made no actual quote)

-- 1) New flag; existing rows are all real quotes
ALTER TABLE migrated_data.quotation
    ADD COLUMN IF NOT EXISTS has_quote boolean NOT NULL DEFAULT true;

-- 2) Price and date are only required if a real quote exists
ALTER TABLE migrated_data.quotation
    ALTER COLUMN price      DROP NOT NULL,
    ALTER COLUMN quote_date DROP NOT NULL;

-- 3) Keep data consistent: a quote needs date and price, a reference must have neither
ALTER TABLE migrated_data.quotation
    ADD CONSTRAINT quotation_quote_data_check CHECK (
        (has_quote     AND price IS NOT NULL AND quote_date IS NOT NULL)
     OR (NOT has_quote AND price IS NULL     AND quote_date IS NULL)
    );
