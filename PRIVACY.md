# Privacy

Chalk Ticket counts how many times each act below happened. That is all it counts. It uses no analytics library.

## What is kept

One document a month in your own account, at `shops/{your account}/usage/{year and month}`, for example
`2026-11`. It holds:

- `month`: the year and month, such as `2026-11`. No day and no time.
- `platform`: `web`, `android`, `ios` or `mixed`.
- `counts`: one whole number for each name in the table below. Nothing else.

The app adds to the counts at most once a minute, and when you leave the page. At most 999 are added to one name at
a time.

## What is never kept

No names. No phone numbers or emails. No notes, lines, prices or ticket numbers. No free text. No device id. No time
of day. No parameter of any kind goes with a count.

## Turning it off

Settings, Share usage counts. While it is off, nothing is counted and nothing is sent. Delete my data removes these
documents with everything else.

## Every name

The app can count only these 48 names. The About page shows the same list.

| Name | What it counts |
| --- | --- |
| `tour_start` | Tour: the first run cards began. |
| `tour_end` | Tour: the first run cards finished. |
| `model_get_start` | Get the model: the device model download began. |
| `model_get_end` | Get the model: the device model download finished. |
| `model_get_fail` | Get the model: the device model download failed. |
| `ticket_new_start` | New ticket: a new ticket began. |
| `ticket_new_end` | New ticket: a new ticket finished. |
| `note_read_start` | Read note: a model read of a fitting note began. |
| `note_read_end` | Read note: a model read of a fitting note finished. |
| `note_read_fail` | Read note: a model read of a fitting note failed. |
| `lines_confirm_start` | Confirm lines: Confirm lines on a fitting began. |
| `lines_confirm_end` | Confirm lines: Confirm lines on a fitting finished. |
| `approve_start` | Approve: the held press that approves a ticket began. |
| `approve_end` | Approve: the held press that approves a ticket finished. |
| `approve_fail` | Approve: the held press that approves a ticket failed. |
| `print_start` | Print or PDF: the print or PDF button began. |
| `print_end` | Print or PDF: the print or PDF button finished. |
| `print_fail` | Print or PDF: the print or PDF button failed. |
| `second_read_start` | Second reader: the second cloud reading after Confirm lines began. |
| `second_read_end` | Second reader: the second cloud reading after Confirm lines finished. |
| `second_read_fail` | Second reader: the second cloud reading after Confirm lines failed. |
| `prices_import_start` | Price list import: a pasted price list read in the cloud began. |
| `prices_import_end` | Price list import: a pasted price list read in the cloud finished. |
| `prices_import_fail` | Price list import: a pasted price list read in the cloud failed. |
| `copy_start` | Customer copy: the Spanish or French copy for a customer began. |
| `copy_end` | Customer copy: the Spanish or French copy for a customer finished. |
| `copy_fail` | Customer copy: the Spanish or French copy for a customer failed. |
| `pickup_start` | Pickup: marking a ticket picked up began. |
| `pickup_end` | Pickup: marking a ticket picked up finished. |
| `backup_save_start` | Save a backup: saving a backup file began. |
| `backup_save_end` | Save a backup: saving a backup file finished. |
| `backup_save_fail` | Save a backup: saving a backup file failed. |
| `backup_open_start` | Open a backup: opening a backup file began. |
| `backup_open_end` | Open a backup: opening a backup file finished. |
| `backup_open_fail` | Open a backup: opening a backup file failed. |
| `link_start` | Link Google: linking a Google account began. |
| `link_end` | Link Google: linking a Google account finished. |
| `link_fail` | Link Google: linking a Google account failed. |
| `delete_start` | Delete my data: Delete my data began. |
| `delete_end` | Delete my data: Delete my data finished. |
| `delete_fail` | Delete my data: Delete my data failed. |
| `pin_shown` | A pin was shown on Review lines. |
| `pin_answered` | A pin was answered. |
| `cloud_429` | The cloud said it had too many requests. |
| `private_on` | Device model only was turned on. |
| `private_off` | Device model only was turned off. |
| `preview_shown` | The What goes up sheet was shown. |
| `preview_refused` | Not now was pressed on the What goes up sheet. |
