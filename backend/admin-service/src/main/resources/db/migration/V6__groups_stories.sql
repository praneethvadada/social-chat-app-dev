-- Third ingestion cursor: group reports from chats-service (metadata-only snapshots, no messages).
INSERT INTO report_ingest_cursor (id, last_source_id) VALUES (3, 0);
