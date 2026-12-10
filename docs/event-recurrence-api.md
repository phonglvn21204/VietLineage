# Event recurrence — first business slice

Owner/active manager only. All calls are scoped to the selected clan. Base: /api/v1/clans/{clanId}/event-recurrences.

POST /preview and POST base (create series + initial drafts) take JSON:
```json
{"event":{"name":"Họp dòng họ","type":"CLAN_MEETING","startTime":"2027-01-10T08:00:00"},"pattern":"WEEKLY","interval":1,"endCondition":"AFTER_COUNT","maxOccurrences":4,"through":"2027-02-10"}
```
Patterns WEEKLY, MONTHLY, YEARLY_SOLAR, YEARLY_LUNAR. Solar input is the first/anchor date in Vietnam wall-clock time. For lunar pattern specify leapPolicy (LEAP_ONLY, REGULAR_MONTH, BOTH) and day30Policy (EXACT_ONLY, LAST_DAY); leap policy applies to leap-month anchor. End condition NEVER (no count or end date), UNTIL_DATE (untilDate inclusive), AFTER_COUNT (maxOccurrences 1–100). Interval 1–52. The through date is an inclusive generation horizon up to 2098-12-31; each call generates at most 100 real slots. Monthly day 29/30/31 clamps to month end without changing anchor. Solar Feb 29 skips non-leap years. Lunar day 30 may skip or clamp depending on policy.

Preview returns {slots:[{index,date}],hasMore}. Create/generate return {series,eventIds,hasMore}. GET base?page=0&size=20 returns series page. POST /{id}/generate accepts {expectedVersion,through}; series is row-locked and cursor + drafts commit atomically. Stale version returns 409. POST /{id}/stop accepts {expectedVersion}; prevents further generation, preserves existing drafts/history. Existing event update/publish/cancel endpoints continue to operate on individual occurrences. No finance, donation, notification rules, or media are copied. No automatic publish.

POST /{id}/edit-future accepts {expectedVersion,name,description,time,durationMinutes}. Updates the template and future unchanged drafts with no dependent records/references, under series/event locks. Existing published/cancelled, individually modified, referenced or financially linked events are preserved. Past events remain untouched. Response contains series, updatedDrafts, preservedOccurrences. Scope is title, description, Vietnam wall-clock time and duration only; calendar anchor/pattern/interval cannot be changed in-place. For a different recurrence rule stop the previous series and create a new one after reviewing existing occurrences.

Known scope limits: no scheduler; create-series retry idempotency not yet implemented (generation within a series is protected); template related member/location/responsible references rejected until their deletion/privacy lifecycle is integrated. Individual event editing can use existing validated references. No DB execution in connector environment. Unit/integration tests added but not run. Do not merge/deploy before isolated Maven/Postgres tests.
