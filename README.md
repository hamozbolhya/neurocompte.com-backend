# neurocompte.com-backend

## Accounting journal filters

`GET /app/api/ecritures/filter` accepts the following query parameters:

| Parameter | Behavior |
| --- | --- |
| `cabinetId`, `dossierId` | Required. Results are restricted to both, with the existing dossier access check. |
| `exerciseId` | Optional. Restricts results to that dossier's exercise and its date range. |
| `startDate`, `endDate` | Optional inclusive entry-date boundaries, formatted `yyyy-MM-dd`. Either can be used alone. |
| `journal` | Case-insensitive partial match on the journal name/code, e.g. `AC`. |
| `account` | Case-insensitive partial match on the account number, e.g. `6122`. |
| `label` | Case-insensitive partial match on the line label. |
| `debit`, `credit` | Exact line amounts, using a decimal point and no thousands separators, e.g. `227328.63`. Zero is a valid filter. |
| `page`, `size` | Zero-based page (default `0`) and page size (default `20`). |

Example:

```text
/app/api/ecritures/filter?exerciseId=162&cabinetId=5&dossierId=142&page=0&size=20&startDate=2026-11-01&endDate=2026-11-04&journal=AC&account=6122&label=TOLE&debit=227328.63
```

Filters combine with AND. Account, label, debit, and credit must match the **same line**.
Blank text/amount parameters are ignored. Text searches treat `%` and `_` literally.

The response remains a `Page<EcritureDTO>`, sorted by entry date then entry ID, ascending.
Pagination and `totalElements` count matching **entries**, not lines. With line filters,
each entry's `lines` contains only matching rows; persisted entries are unchanged. Without
line filters, all lines are returned. An out-of-range page returns an empty `content` array.
Invalid dates, amounts, reversed date ranges, or pagination values return HTTP 400.

## Écriture verification

Apply `database/migrations/20261206_ecriture_verification.sql` before deployment.
Existing and new entries start with `status: "UNVERIFIED"`. The migration is rerunnable;
no accounting amounts or piece statuses are changed. This repository uses Hibernate
schema updates, not an automatic migration runner; run this SQL explicitly.

- `GET /app/api/ecritures/ecritures/{id}` preserves its existing response and adds
  `status` (`UNVERIFIED` or `VERIFIED`), `nextEcritureId`, and `isLast`.
- `PATCH /app/api/ecritures/ecritures/{id}/verify` takes no body, marks the entry
  verified, and returns the same detail response. Repeated calls succeed without
  another status transition or verification audit record.

Both endpoints require authentication and access to the entry's dossier; the existing
PACIOLI administrator role retains cross-cabinet access. Forbidden dossier access,
missing entries, and invalid IDs return 403, 404, and 400 respectively. The `/app` prefix
is the configured servlet context, not part of the controller route.

Navigation stays within the current dossier (all exercises and journals), excludes
verified entries and the current entry, and selects the smallest higher ID. If no
higher ID remains, it wraps to the smallest earlier unverified ID. `isLast` means
there is no **other** unverified entry: it can be true while viewing the final entry
before verifying it. When all entries are verified, the result is always
`"nextEcritureId": null, "isLast": true`. Navigation reflects database state at query
time; another user may verify the suggested entry before it is opened.

Example additional response fields:

```json
{
  "status": "VERIFIED",
  "nextEcritureId": 12822,
  "isLast": false
}
```

Editing an entry, adding/updating/deleting its lines, or changing their accounts
resets its status to `UNVERIFIED` in the same transaction. Verification itself
changes only the status and records an audit event; it does not mark the entry as
manually edited or change its piece. Status and navigation fields are read-only in
JSON inputs. The legacy `update-compte` endpoint continues to interpret its ID list
as **line IDs**, and resets the verification of their parent entries.
