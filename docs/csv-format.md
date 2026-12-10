# CSV format

A subscriber can receive its list as XML, as CSV, or both (the formats ticked on the subscriber). The list and version
screens also offer CSV downloads. CSV is written by `GroupCsv`, from the same stored records as the XML, so both hold
the same data.

## What the file is

One **ZIP** per list or version, with one CSV for each group and one for each related table:

| File | Holds | Columns |
| --- | --- | --- |
| `<group>.csv` | the group's records | the key (named like the XML attribute, e.g. `person_id`), then the list's columns of the root table |
| `<group>_<element>.csv` | the rows of a related table | the key, the ids of the rows above it (for deeper tables), the row's own id when its table has one, then the list's columns of the table |

`<element>` is the XML element name of the related table (e.g. `person_address`). Join a related file back to its group
on the key column, and to the row above on that row's id column.

Rules: comma separated, UTF-8 without a byte order mark, a header row in every file (also an empty one), values quoted
when they hold a comma, a quote or a line break (RFC 4180, quotes doubled), lines end with CRLF. Empty values are
empty cells. A column name that would repeat gets the ending `_row`.

## Sending

A send creates one file per subscriber and format: a subscriber with XML and CSV gets two (the send's counters count
files). The XML file is `<subscriber>_v<N>_<time>.xml`, the CSV file the same name ending `.zip`. Each is delivered,
archived, hashed and listed in History like an XML file, and a failed one is retried in its own format
(`ver_export_job_subscriber.format_type`).

## Upgrade

`db/oracle/upgrade/3-job-file-format.sql` adds `format_type` (default `XML`) to `ver_export_job_subscriber` for an
existing database.
