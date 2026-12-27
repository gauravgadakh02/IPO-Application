-- Single-process teaching store. A lock on one desk serializes commands sharing its balance.
CREATE TABLE IF NOT EXISTS desk (
    id UUID PRIMARY KEY
);
CREATE TABLE IF NOT EXISTS application_form (
    application_id UUID PRIMARY KEY,
    desk_id UUID NOT NULL REFERENCES desk(id),
    symbol VARCHAR(16) NOT NULL,
    route VARCHAR(16) NOT NULL,
    lots INT NOT NULL CHECK (lots > 0),
    limit_paise BIGINT,
    UNIQUE (desk_id, symbol),
    UNIQUE (desk_id, application_id)
);
-- Append one row for every accepted command. The Java state machine replays these in order.
CREATE TABLE IF NOT EXISTS journal (
    seq BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    desk_id UUID NOT NULL,
    application_id UUID NOT NULL,
    request_key VARCHAR(80) NOT NULL,
    action VARCHAR(36) NOT NULL,
    allotted_shares INT,
    final_price_paise BIGINT,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (desk_id, request_key),
    FOREIGN KEY (desk_id, application_id) REFERENCES application_form(desk_id, application_id)
);
CREATE INDEX IF NOT EXISTS journal_desk_seq ON journal (desk_id, seq);
