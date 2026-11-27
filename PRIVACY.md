# Privacy

Chalk Ticket keeps your shop's work on your device and in your own account. This page lists every record it keeps,
every field in it, where it is kept, and where the cloud parts run. It also lists the only counts the app makes.

## Your account

The app signs you in with a guest account through Firebase Authentication the first time it opens. If you link a
Google account, Firebase keeps that account's email address and name so you can sign in again. Only you can read or
change your records: the database rules allow each account to reach only its own records.

## Every record and field

| Record | Where | Fields |
| --- | --- | --- |
| Your shop settings: name, unit, money, tax and rush, and the switches. (`shop`) | This device and your account, at `shops/{your account}` | `schemaVersion`, `shopId`, `shopName`, `unit`, `currency`, `taxPct`, `rushPct`, `deviceOnly`, `secondReader`, `shareUsage`, `printName`, `deleting`, `createdAt`, `updatedAt` |
| One garment's ticket. `customerRef` points to a customer on this device; it holds no name. (`ticket`) | This device and your account, at `shops/{your account}/tickets/{ticket}` | `schemaVersion`, `id`, `number`, `garment`, `label`, `dueDate`, `rush`, `state`, `fittingCount`, `currentVersion`, `approvedFittingSeq`, `stale`, `openPins`, `remarks`, `allowances`, `cutChoices`, `paidMinor`, `pickedUpAt`, `customerRef`, `previousTicketId`, `workVersionId`, `currentVersionId`, `createdAt`, `updatedAt`, `createdOn` |
| One fitting. `noteText` is the note you typed. `lines` holds line records. (`fitting`) | This device and your account, at `.../tickets/{ticket}/fittings/{fitting}` | `schemaVersion`, `id`, `seq`, `basedOn`, `mergedFrom`, `noteText`, `readBy`, `readAt`, `status`, `lines`, `remarks`, `dropped`, `removedKeys`, `asymOk`, `secondReader`, `review`, `createdOn`, `confirmedAt`, `createdAt`, `updatedAt` |
| One alteration line, with the words it came from (`inputText`, `quote`). (`line`) | Inside a fitting or a version (`lines`) | `id`, `part`, `op`, `side`, `amount`, `inputText`, `valueConfirmed`, `nm`, `unit`, `basis`, `basisResolved`, `quote`, `quoteStart`, `quoteEnd`, `remark`, `unitConfirmed`, `rangeConfirmed`, `partConfirmed`, `meaningConfirmed`, `allowanceNoticeOk`, `cancelTargets`, `extent`, `measurementScope`, `sourceClauseIds`, `status`, `origin` |
| Which words of the note each line came from. `noteDigest` is a hash, not the note. (`source-review`) | Inside a fitting (`review`) | `noteDigest`, `clauses` |
| An approved price. It never changes after approval. (`version`) | This device and your account, at `.../tickets/{ticket}/versions/{version}` | `schemaVersion`, `id`, `n`, `fittingId`, `basedOnVersion`, `fittingSeq`, `lines`, `remarks`, `currency`, `taxPct`, `rushPct`, `subtotalMinor`, `rushMinor`, `taxMinor`, `totalMinor`, `customerAgreedAt`, `secondReader`, `code`, `ticketSnapshot`, `approvalDigest`, `approvedAt`, `approvedOn` |
| What the printed ticket shows at approval. (`ticket-print-snapshot`) | Inside a version (`ticketSnapshot`) | `number`, `garment`, `label`, `dueDate`, `rush`, `shopName` |
| One price in your price list. (`price-row`) | This device and your account, at `shops/{your account}/priceRows/{row}` | `schemaVersion`, `id`, `label`, `garment`, `part`, `op`, `priceMinor`, `currency`, `chargeScope`, `quote`, `importId`, `origin`, `createdAt`, `updatedAt` |
| A customer's name, phone and email. (`customer`) | This device only. Never sent to your account or to the cloud. In a backup file only when you tick the box | `id`, `name`, `phone`, `email`, `createdAt`, `updatedAt` |
| A cloud request that waits for signal or for its turn. `deviceId` is a random id for this install, so two devices do not run the same request. `approved` says you pressed Send for this request; without it the request never goes up. (`job`) | Your account, at `shops/{your account}/jobs/{job}` | `id`, `kind`, `feature`, `status`, `attempts`, `modelIndex`, `quotaHits`, `nextTryAt`, `claimedBy`, `claimUntil`, `deviceId`, `payload`, `payloadRef`, `bytes`, `lastError`, `result`, `createdAt`, `updatedAt`, `approved` |
| One row for each model call: which side answered, how long it took, how many bytes went up. No prompt and no answer text. (`ledger-entry`) | Your account, at `shops/{your account}/aiRuns/{run}` | `id`, `feature`, `source`, `ok`, `rejectReason`, `failure`, `modelName`, `ms`, `bytesUp`, `at` |
| The usage counts (below). (`usage`) | Your account, at `shops/{your account}/usage/{year and month}` | `schemaVersion`, `month`, `platform`, `counts` |
| Made by Delete my data. It stops an old device from putting deleted data back. (`account-deletion`) | Your account, at `accountDeletions/{your account}` | `schemaVersion`, `state`, `startedAt`, `finishedAt` |
| This install's settings. `consents` holds payload-consent records. `lastPayload` is the last words sent to the cloud, shown in See what goes up. (`device`) | This device only | `schemaVersion`, `deviceId`, `workspaceId`, `tourDone`, `skipPreview`, `consents`, `lastPayload` |
| Your yes to one What goes up sheet. The digests are hashes, not the words. (`payload-consent`) | This device only, inside the device record (`consents`) | `id`, `uid`, `feature`, `inputDigest`, `payloadDigest`, `approvedAt`, `revoked` |
| A backup of your shop. Customers only when you tick the box. (`backup`) | A file you save, where you put it | `schemaVersion`, `app`, `exportedAt`, `includesCustomers`, `shop`, `tickets`, `priceRows`, `customers` |

Customer names, phones and emails never leave the device, except in a backup file you save with the box ticked.

## Where the cloud parts run

- Your records in your account are kept in Cloud Firestore in Google's `nam5` location (several data centers in the
  United States).
- A note, a price list or a customer copy is read in the cloud only when this device has no model of its own, you have
  signal, and you said yes on the **What goes up** sheet, which shows the exact words first. Settings, Device model
  only turns the cloud off.
- The cloud model is Google's Gemini through Firebase AI Logic and the Gemini Developer API. The app may call only
  these models: `gemini-3.5-flash-lite`, `gemini-4-hydrogen`, `gemini-3.8-flash`.
  The Gemini Developer API has no location setting: Google sends each request to an available model anywhere in its
  global pool (https://firebase.google.com/docs/ai-logic/locations, read 18 Nov 2026).
- The app uses the free tier. It shows this warning before you use the cloud: "Cloud model terms: text sent to the
  free cloud tier may be used by Google to improve its products. Check every request before you send it."
- The cloud steps are available to shop owners aged 18 or over in these countries and territories:
  United States, Canada, Australia, New Zealand, Jamaica, Albania, Algeria, American Samoa, Andorra, Angola,
  Anguilla, Antarctica, Antigua and Barbuda, Argentina, Armenia, Aruba, Azerbaijan, The Bahamas, Bahrain,
  Bangladesh, Barbados, Belize, Benin, Bermuda, Bhutan, Bolivia, Bosnia and Herzegovina, Botswana, Brazil, British
  Indian Ocean Territory, British Virgin Islands, Brunei, Burkina Faso, Burundi, Cabo Verde, Cambodia, Cameroon,
  Caribbean Netherlands, Cayman Islands, Central African Republic, Chad, Chile, Christmas Island, Cocos (Keeling)
  Islands, Colombia, Comoros, Cook Islands, Costa Rica, Côte d'Ivoire, Curaçao, Democratic Republic of the Congo,
  Djibouti, Dominica, Dominican Republic, Ecuador, Egypt, El Salvador, Equatorial Guinea, Eritrea, Eswatini,
  Ethiopia, Falkland Islands (Islas Malvinas), Faroe Islands, Fiji, Gabon, The Gambia, Georgia, Ghana, Gibraltar,
  Greenland, Grenada, Guam, Guatemala, Guernsey, Guinea, Guinea-Bissau, Guyana, Haiti, Heard Island and McDonald
  Islands, Honduras, India, Indonesia, Iraq, Isle of Man, Israel, Japan, Jersey, Jordan, Kazakhstan, Kenya,
  Kiribati, Kosovo, Kuwait, Kyrgyzstan, Laos, Lebanon, Lesotho, Liberia, Libya, Madagascar, Malawi, Malaysia,
  Maldives, Mali, Marshall Islands, Mauritania, Mauritius, Mexico, Micronesia, Moldova, Monaco, Mongolia,
  Montenegro, Montserrat, Morocco, Mozambique, Namibia, Nauru, Nepal, New Caledonia, Nicaragua, Niger, Nigeria,
  Niue, Norfolk Island, North Macedonia, Northern Mariana Islands, Oman, Pakistan, Palau, Palestine, Panama, Papua
  New Guinea, Paraguay, Peru, Philippines, Pitcairn Islands, Puerto Rico, Qatar, Republic of the Congo, Rwanda,
  Saint Barthélemy, Saint Helena, Ascension and Tristan da Cunha, Saint Kitts and Nevis, Saint Lucia, Saint Pierre
  and Miquelon, Saint Vincent and the Grenadines, Samoa, San Marino, São Tomé and Príncipe, Saudi Arabia, Senegal,
  Serbia, Seychelles, Sierra Leone, Singapore, Solomon Islands, Somalia, South Africa, South Georgia and the South
  Sandwich Islands, South Korea, South Sudan, Sri Lanka, Sudan, Suriname, Syria, Taiwan, Tajikistan, Tanzania,
  Thailand, Timor-Leste, Togo, Tokelau, Tonga, Trinidad and Tobago, Tunisia, Türkiye, Turkmenistan, Turks and
  Caicos Islands, Tuvalu, U.S. Virgin Islands, Uganda, Ukraine, United Arab Emirates, United States Minor Outlying
  Islands, Uruguay, Uzbekistan, Vanuatu, Vatican City, Venezuela, Vietnam, Wallis and Futuna, Western Sahara,
  Yemen, Zambia, and Zimbabwe.
  Elsewhere the app reads on the device or by hand.
- Firebase App Check checks that each cloud call comes from this app. On the web it uses reCAPTCHA Enterprise.

## What the usage counts keep

One document a month in your own account, at `shops/{your account}/usage/{year and month}`, for example
`2026-11`. It holds:

- `month`: the year and month, such as `2026-11`. No day and no time.
- `platform`: `web`, `android`, `ios` or `mixed`.
- `counts`: one whole number for each name in the table below. Nothing else.

The app adds to the counts at most once a minute, and when you leave the page. At most 999 are added to one name at
a time.

## What the usage counts never hold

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
