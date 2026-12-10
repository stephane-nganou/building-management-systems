-- Spanish beside English, French and German (BM-56). Like them, a missing
-- text falls back to English.
alter table announcement add column message_es varchar(1000);
