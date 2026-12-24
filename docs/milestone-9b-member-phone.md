# Milestone 9b — Member Phone Numbers

Owner request (2026-12-24): each member has a name, an email, a university, and a phone number.
Owner decision (2026-12-25): the phone number is **required**; university stays optional.

## Policy

- `phone` is **required** at registration and on admin member add/edit. This is a breaking change for registration clients: partner teams must send it for every member.
- Members registered before V5 keep a `NULL` phone; an admin must enter one the next time they edit that member.
- Validation: ≤ 30 characters, trimmed, missing or blank → `400 VALIDATION_FAILED`. **No format regex** — international phone formats vary; content correctness is left to organizers. Reversible if stricter validation is wanted.
- Phone numbers are not unique and carry no index.

## Implementation

- **Migration `V5__member_phone.sql`**: adds `phone VARCHAR(30)` and `chk_team_members_phone_required` (not null, not blank), created `NOT VALID` so existing rows do not block the migration.
- **Entity** `TeamMember`: `phone` field + getter; the constructor requires phone; `update(...)` takes phone.
- **DTOs**: `TeamMemberRequest` and `AdminTeamMemberRequest` require `@NotBlank @Size(max = 30) phone`; `AdminTeamMemberResponse` includes `phone`.
- **Services**: registration and admin member add/edit trim phone; audit member snapshots include phone.
- **Admin frontend**: member table shows a Phone column; add/edit forms include a phone input and cannot be saved without it; `MemberPayload`/`TeamMember` types extended.
- No participant-facing or email-template changes (the code email does not include member details).

## Tests

`MemberPhoneIntegrationTest` (6 tests): registration persists trimmed phones; missing, null, blank or oversized phone → `400 VALIDATION_FAILED` for registration and admin add/edit; university stays optional; admin add/update incl. audit snapshot; the database constraint rejects missing or blank phones; registered phones appear in team detail. Existing suites updated for the new record arity. Admin frontend: 3 new tests (phone column display, add-member payload, edit prefill).

## Verification results

| Check | Command | Result |
|---|---|---|
| Backend tests | `cd backend && mvn test` | Passed; **78 tests**, 0 failures |
| Admin lint/test/build | `npm run lint && npm run test && npm run build` | Passed; **25 tests**; 0 lint errors (6 pre-existing fetch-pattern warnings) |

Registration/participant frontends unchanged (registration frontend was removed in M9; the API requires phone).

## Docs synchronized

`api-contract.md`, `api-reference.md`, `database.md` (team_members + migration list), this record.
