# neurocompte.com-backend

## Accounting journal filters

`GET /api/ecritures/filter` accepts the following query parameters:

| Parameter | Behavior |
| --- | --- |
| `cabinetId`, `dossierId` | Required. Results are restricted to both, with the existing dossier access check. |
| `exerciseId` | Optional. Restricts results to that dossier's exercise and its date range. |
| `startDate`, `endDate` | Optional inclusive entry-date boundaries, formatted `yyyy-MM-dd`. Either can be used alone. |
| `journal` | Case-insensitive partial match on the journal name/code, e.g. `AC`. |
| `account` | Case-insensitive partial match on the account number, e.g. `6122`. |
| `label` | Case-insensitive partial match on the line label. |
| `debit`, `credit` | Exact line amounts, using a decimal point and no thousands separators, e.g. `227328.63`. Zero is a valid filter. |
| `status` | Optional: `VERIFIED` (validée), `UNVERIFIED` (non validée). Omit for all entries. |
| `page`, `size` | Zero-based page (default `0`) and page size (default `20`). |

Example:

```text
/api/ecritures/filter?exerciseId=162&cabinetId=5&dossierId=142&page=0&size=20&startDate=2026-11-01&endDate=2026-11-04&journal=AC&account=6122&label=TOLE&debit=227328.63
```

Filters combine with AND. Account, label, debit, and credit must match the **same line**.
Blank text/amount parameters are ignored. Text searches treat `%` and `_` literally.

The response remains a `Page<EcritureDTO>`, sorted by entry date then entry ID, ascending.
Pagination and `totalElements` count matching **entries**, not lines. With line filters,
each entry's `lines` contains only matching rows; persisted entries are unchanged. Without
line filters, all lines are returned. An out-of-range page returns an empty `content` array.
Invalid dates, amounts, reversed date ranges, or pagination values return HTTP 400.

## Écriture validation

Apply `database/migrations/20261206_ecriture_verification.sql` before deployment.
Existing and new entries start with `status: "UNVERIFIED"`. The migration is rerunnable;
no accounting amounts or piece statuses are changed. This repository uses Hibernate
schema updates, not an automatic migration runner; run this SQL explicitly.

- `GET /api/ecritures/ecritures/{id}` preserves its existing response and adds
  `status` (`UNVERIFIED` or `VERIFIED`), `nextEcritureId`, and `isLast`.
- `PATCH /api/ecritures/ecritures/{id}/verify` takes no body, marks the entry
  verified, and returns the same detail response. Repeated calls succeed without
  another status transition or verification audit record.

- `PATCH /api/ecritures/ecritures/{id}/unverify` takes no body, resets the status
  to `UNVERIFIED`, and returns the same detail/navigation response. Repeated calls
  are safe and do not create another transition or audit event.

All three endpoints require authentication and access to the entry's dossier; the existing
PACIOLI administrator role retains cross-cabinet access. Forbidden dossier access,
missing entries, and invalid IDs return 403, 404, and 400 respectively. The deployment context/proxy prefix (for example `/app`) is not part of the
controller route; use the existing API base URL and add the prefix only once.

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


## Filtered export

`GET /api/ecritures/export` returns JSON accounting lines (`EcritureExportDTO[]`),
which the frontend turns into an Excel file. `dossierId` is required;
`exerciseId`, `journalId`, `startDate`, `endDate`, and `status` are optional.
`endDate` defaults to today. Dates use `yyyy-MM-dd`.
Use `status=VERIFIED` for validated entries, `status=UNVERIFIED` for unvalidated
entries, or omit `status` for all. The filter is applied by the backend before export.

## Swagger / OpenAPI

Start the backend normally with Java 17 and its existing environment configuration.
Springdoc generates the specification from the controllers and DTOs; no separate
Swagger server or manual spec synchronization is required.

Append these paths to the **same backend base URL** used by the frontend:

| Resource | Path |
| --- | --- |
| Interactive Swagger UI | `/swagger-ui/index.html` (or `/swagger-ui.html`) |
| OpenAPI JSON | `/v3/api-docs` |
| OpenAPI YAML | `/v3/api-docs.yaml` |

For a backend exposed at `https://your-host/app`, the UI is
`https://your-host/app/swagger-ui/index.html`. For a direct local backend at
`http://localhost:8080`, use `http://localhost:8080/swagger-ui/index.html`.
No `/app` prefix is hardcoded into the spec. The server URL is inferred from the
request. A reverse proxy that strips a prefix must forward the external host,
scheme and prefix, with Spring's forwarded-header handling configured for that
trusted proxy; check the generated server URL before using **Try it out**.

1. Open **Authentification → POST /auth/login** and submit your email/password.
2. Copy the raw JWT returned by the API.
3. Click **Authorize** and paste only the token (without `Bearer `).
4. Use the documented endpoints with IDs from a dossier you can access.

The documentation is public; business APIs retain their existing authentication
and dossier permissions. Swagger does not persist authorization across reloads.
The three auth operations explicitly override the global bearer requirement.
Existing error responses vary between plain text, JSON objects, and empty bodies;
the spec does not invent a uniform error envelope.

Validation uses the API values `VERIFIED` and `UNVERIFIED`, displayed as
**Validée** and **Non validée**. PATCH `/verify` and `/unverify` take no body.
`status`, `nextEcritureId` and `isLast` are response-only fields. Always use the
returned next ID, independently of journal filters, and fetch the target's fresh
details. `isLast=true` alone does not mean the current entry has been validated.
Save or discard local edits before navigating or validating. Previous navigation
is client-side history within the dossier; there is no previous-ID API field.

Documentation defaults live in `src/main/resources/openapi.properties` and can
be overridden through normal Spring configuration, including
`SPRINGDOC_API_DOCS_ENABLED=false` and `SPRINGDOC_SWAGGER_UI_ENABLED=false`.

### Documentation checks and generated files

```sh
./mvnw -Dtest=OpenApiDocumentationTest test
```

This isolated test loads all controllers and the production security chain with
mocked business dependencies. It needs no database, external service or real login.
It checks public docs versus protected APIs, JWT metadata, success/error responses,
read-only navigation fields, status filters, multipart uploads, and context prefixes.
It writes shareable specifications to `target/openapi/neurocompte.json` and
`target/openapi/neurocompte.yaml`. These build artifacts use the test server URL;
the running backend generates the URL appropriate to its environment.
