# Task 12C — Goong Maps REST v2 (VietLineage)

**STATUS: supplied source patch; NOT YET MERGED OR MAVEN/PG16-VERIFIED.**

Source snapshot: ZIP uploaded after reported Git commit `bf2ca8d`. No `.env`, `application*.yml`, `SecurityConfig`, DB schema, Flyway, Clan/Invitation/Location CRUD, `pom.xml`, or `memory.md` changes in this patch. ZIP only contains NEW source, tests, and this document. Compare against newer HEAD before merge.

## APIs (existing JWT SecurityFilterChain protects every endpoint)

| VietLineage | Official Goong v2 upstream | Parameters |
|---|---|---|
| `GET /api/v1/maps/places/autocomplete` | `/v2/place/autocomplete` | `input` 2–120; optional **paired** `latitude`,`longitude`; `limit` 1–10 (default 5) |
| `GET /api/v1/maps/places/detail` | `/v2/place/detail` | `placeId` 1–1024 (query parameter **not path**: IDs contain `/`, `=`, `+`) |
| `GET /api/v1/maps/geocode` | `/v2/geocode` | `address` 2–255 |
| `GET /api/v1/maps/reverse-geocode` | `/v2/geocode` | `latitude` -90..90, `longitude` -180..180 |

Request examples (use YOUR own access token, never send it to AI/chats):

```powershell
$headers = @{ Authorization = "Bearer <ACCESS_TOKEN>" }
Invoke-RestMethod 'http://localhost:8080/api/v1/maps/places/autocomplete?input=Nha%20tho%20ho&limit=5' -Headers $headers
Invoke-RestMethod 'http://localhost:8080/api/v1/maps/places/detail?placeId=<URL_ENCODED_GOONG_PLACE_ID>' -Headers $headers
Invoke-RestMethod 'http://localhost:8080/api/v1/maps/geocode?address=Hue' -Headers $headers
Invoke-RestMethod 'http://localhost:8080/api/v1/maps/reverse-geocode?latitude=16.4637&longitude=107.5909' -Headers $headers
```

The JSON is `ApiResponse` containing allowlisted `GoongSuggestionResponse` or `GoongPlaceResponse` data. Geocode/reverse return lists (up to 5); place detail returns one place. Invalid input=400, missing/refresh JWT=401, unknown detail=404, local rate cap=429, unconfigured/upstream failure/timeout/provider key rejected=503. `ZERO_RESULTS` geocode/autocomplete -> `[]`. Raw provider response, URL and key never enter the API response.

## Configuration: use actual Goong REST API key (NOT Maptiles key)

Set an environment variable named **`GOONG_REST_API_KEY`** in the IntelliJ Run Configuration (or PowerShell process launching backend), not in Git, not inside API body or a screenshot. A `.env` file by itself is **not** automatically loaded by Spring Boot unless your existing launch method loads it. Key absent => backend still starts, but map API returns 503; no external charge in tests.

```powershell
# For a new backend process launched from THIS shell only:
$env:GOONG_REST_API_KEY = '<YOUR_REST_API_KEY>'
# Do not echo it, git add it, or include it in logs.
```

Optional environment values: `GOONG_PROXY_PER_USER_PER_MINUTE` (default 20), `GOONG_PROXY_GLOBAL_PER_MINUTE` (default 100). This is an **in-JVM** throttle for a single local backend, not a distributed/day quota enforcement or an account billing guarantee. Add shared rate limit and daily quota/alerts for public deployment. Frontend autocomplete must debounce ~400–500 ms and cancel stale searches. No Goong calls in unit tests.

**Maptiles Key** is separate and used only in the **Task 12D frontend map UI**, with domain restriction. No Maptiles key is stored in this backend patch.

## Official documentation used for the exact API paths

- https://help.goong.io/kb/rest-api-v2/autocomplete-rest-api-v2/autocomplete-v2/
- https://help.goong.io/kb/rest-api-v2/place-detail-rest-api-v2/place-detail-place-detail-v2/
- https://help.goong.io/kb/rest-api-v2/geocode-rest-api-v2/geocode-v2/

These docs show v2 URLs, `input`, `place_id`, `address`, `latlng`, `api_key`, `status`, `predictions`, `result`, `results`, and `geometry.location`.

## Safety / scope

- Fixed official HTTPS host; user cannot supply a URL/host, preventing SSRF-through-proxy.
- Bounded timeouts (connect 3s, read 5s), max 10 predictions, max 5 geocode responses, finite coordinates, no silent `0,0` substitution.
- Provider API key is added server-side only and sent as Goong-required query param. Do not turn on HTTP client URL tracing/metrics with raw query labels: Goong mandates key in URL. If outbound request logging elsewhere includes querystrings, redact `api_key` in that infrastructure too.
- Search results from Goong are NOT inserted into the `locations` table. Existing 12B.2 owner-only CRUD is the only way to save a clan location; `PRIVATE` locations are not sent to Goong by the server (the only inputs are explicit query params supplied by the caller). Warn FE not to reverse-geocode private coordinates without owner consent.
- Auth remains required for all map lookups. Guest GET remains backlog.
- No Direct Directions yet (Task 12E); no map renderer/UI (Task 12D).
- All clients share the account quota. In a production setting, audit/secure all other clan-scoped modules (FamilyTree/FamilyMember backlog) before public exposure.

## Tests on Windows (local AI executes, report ACTUAL counts)

```powershell
cd E:\SEP_490
mvn clean verify "-Duser.timezone=UTC"
```

New tests: 10 provider-client mock tests (`GoongMapsServiceImplTest`), 6 real-SecurityFilterChain HTTP tests with mocked Goong (`GoongMapsControllerTest`), 1 limiter test. Existing H2 baseline was reported 336/336; do **not** claim 353/353 until observed. Re-run if known unrelated flaky OTP phone `099` fails, report both executions rather than hiding failure.

Optional PG16 smoke (after HEAD merge, with Docker DB confirmed and with its own test-data backup if required):

```powershell
mvn test "-Dtest=GoongMapsControllerTest" "-Dspring.profiles.active=postgres" "-Dspring.jpa.hibernate.ddl-auto=validate" "-Duser.timezone=UTC"
```

This validates controller/auth against real PG but Goong itself remains mocked; a separately approved, small **manual live Goong request** using your own REST key proves network/API behavior and consumes Goong quota. Do not call live Goong in Maven CI/tests or claim such a test without actual evidence. Do not run V1/migration or change schema.

Update `memory.md` only from actual merge, tests and live-request evidence; no Git commit/push until owner requests.
