-- Documents will replace the "invoice" table (it remains unchanged for the foreseeable future for preservational reasons)
CREATE TABLE migrated_data.documents (
    order_id          bigint       NOT NULL REFERENCES migrated_data."order"(id),
    id                bigint       NOT NULL,
    document_date     date,
    comment           text         NOT NULL DEFAULT '',
    created_at        timestamptz  NOT NULL,
    paperless_id      bigint,
    upload_state      varchar(20)  NOT NULL DEFAULT 'NONE'
                      CHECK (upload_state IN ('NONE', 'PROCESSING', 'COMPLETED', 'FAILED')),
    error_code        varchar(40),   -- no constraint here, because these might be subject to change caused by marginally documented behavior of the paperless API
    result_message    text,
    paperless_task_id varchar(64),
    upload_started_at timestamptz,
    next_poll_at      timestamptz,
    deleted_at        timestamptz,
    version           bigint       NOT NULL DEFAULT 0,
    PRIMARY KEY (order_id, id)
);

CREATE INDEX idx_documents_paperless_id
    ON migrated_data.documents (paperless_id) WHERE paperless_id IS NOT NULL;

CREATE INDEX idx_documents_poll
    ON migrated_data.documents (next_poll_at) WHERE upload_state = 'PROCESSING';

-- Migration of the invoices. Invoice number, amount and cost center are only included in the comment for invoices before 20.12.2025.
INSERT INTO migrated_data.documents
    (order_id, id, document_date, comment, created_at, paperless_id, upload_state, deleted_at)
SELECT i.order_id,
       row_number() OVER (PARTITION BY i.order_id ORDER BY i.created_date, i.id),
       i.date,
       concat_ws(E'\n',
           CASE WHEN o.created_date < DATE '2025-12-20'
                THEN 'Rechnung ' || i.id || ', ' || replace(i.price::text, '.', ',')
                     || ' €, KST ' || i.cost_center_id
           END,
           nullif(i.comment, '')),
       i.created_date,
       i.paperless_id,
       CASE WHEN i.paperless_id IS NOT NULL THEN 'COMPLETED' ELSE 'NONE' END,
       i.deleted_at
FROM migrated_data.invoice i
JOIN migrated_data."order" o ON o.id = i.order_id;
