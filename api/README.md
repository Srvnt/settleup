# settleup API

A REST API for saving trips and settling them in the fewest transfers. It's built with **Spring Boot 4.2 on Java 27** and stores data in PostgreSQL. Logins are handled by an external identity provider: the API only checks the JWT the browser sends.

```
Browser (GitHub Pages)  ──Bearer JWT──►  Spring Boot API  ──►  PostgreSQL
                                          │ verifies the token's signature
Identity provider ── issues the JWT ──────┘ against the provider's public keys
```

## Endpoints

| method | path | auth | what it does |
|---|---|---|---|
| `GET` | `/api/trips` | yes | your trips: name, number of expenses, total |
| `POST` | `/api/trips` | yes | save a new trip → `201` with a `Location` header |
| `GET` | `/api/trips/{id}` | yes | one trip with all its expenses |
| `PUT` | `/api/trips/{id}` | yes | replace a trip; send `version` to avoid overwriting newer changes |
| `DELETE` | `/api/trips/{id}` | yes | delete a trip → `204` |
| `GET` | `/api/trips/{id}/settlement?strategy=auto\|exact\|greedy` | yes | settle a saved trip |
| `POST` | `/api/settlement` | no | settle expenses without saving anything |
| `GET` | `/actuator/health` | no | health check for the hosting platform |

Example trip:

```json
{
  "name": "Flat share, October",
  "currency": "EUR",
  "expenses": [
    {"description": "Internet", "paidBy": "Aino", "amount": "150.00", "splitBetween": "Aino;Ben;Chloe;Dev;Emil"},
    {"description": "Concert ticket", "paidBy": "Aino", "amount": "30.00", "splitBetween": "Ben"}
  ]
}
```

Amounts are sent as strings (`"12.50"`), never as JSON numbers, so they can't pick up floating-point rounding errors. `splitBetween` uses the same format as the CLI and the website: `A;B` splits equally, `A*2;B` is weighted, and `A=10;B=5` gives exact amounts.

## Design decisions

- **Bearer tokens, not session cookies.** The website and the API are on different domains, and browsers increasingly block cookies across domains. The API is a stateless OAuth2 resource server. It stores no passwords and keeps no sessions, so there is no CSRF exposure.
- **Users can only see their own trips.** Every query is filtered by the JWT's user ID (`sub`). Another user's trip returns `404`, not `403`, so the API doesn't reveal that the trip exists. An integration test checks this for every endpoint.
- **Optimistic locking.** Each trip has a version number. A `PUT` that sends an outdated version gets `409 Conflict` instead of quietly overwriting someone else's edit.
- **Errors that say how to fix the problem.** All errors use RFC 9457 `application/problem+json`. Invalid expenses are reported per row, for example: `{"row": 1, "message": "amount '12.345' has more than 2 decimal places"}`.
- **One algorithm in three languages.** The Java engine in `engine/` is a port of the Python reference. `tools/generate_fixtures.py` writes 300 random cases from the Python engine, and the Java tests require identical transfers for both strategies.
- **Schema managed by migrations.** Flyway owns the database schema, and Hibernate only checks that it matches (`ddl-auto: validate`).

## Running it

You need Docker. A local JDK is optional.

```bash
docker compose up --build        # Postgres + API on http://localhost:8080
./mvnw verify                    # tests, if you have JDK 27 (uses Testcontainers, needs Docker)
```

Configuration comes from environment variables:

| variable | example |
|---|---|
| `DATABASE_URL` | `jdbc:postgresql://host:5432/settleup` |
| `DATABASE_USER` / `DATABASE_PASSWORD` | |
| `JWT_ISSUER_URI` | `https://<project>.supabase.co/auth/v1` |
| `JWT_JWK_SET_URI` | `https://<project>.supabase.co/auth/v1/.well-known/jwks.json` |
| `JWT_AUDIENCE` | `authenticated` (Supabase's default) |
| `CORS_ALLOWED_ORIGINS` | `https://srvnt.github.io` |
| `PORT` | `8080` |

## Tests

44 tests in total:

- **Engine (33):** amount parsing, rounding of uneven splits, per-row errors, a cross-check against the Python reference, and property tests on random inputs.
- **Integration (11):** run against a real PostgreSQL 18 in Testcontainers. They cover authentication, isolation between users, optimistic locking, validation errors, the public settlement endpoint, CORS, and the health check.
