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
