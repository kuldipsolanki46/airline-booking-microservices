# Aero frontend
Dependency-free HTML/CSS/JavaScript UI for the existing Spring Boot API. Serve it from the same origin as the API (no CORS or Node build needed).

Copy index.html, style.css and app.js into src/main/resources/static/ in the backend. Add the following matcher BEFORE anyRequest().authenticated() in SecurityConfig:

```java
.requestMatchers(HttpMethod.GET, "/", "/index.html", "/style.css", "/app.js").permitAll()
```

Restart ./run.sh or rebuild Docker Compose. Open http://localhost:8080/ (not file://). The existing Dockerfile copies src/ so the UI is packaged automatically. HTTPS is required for crypto.randomUUID on public hosts.

Customer: register, sign in, search flights, reserve 1–9 seats, view and cancel bookings. Admin: sign in with an existing ADMIN account, create/edit/delete flights and list bookings. Registering never grants admin privileges. Create sample flights using the admin UI. No payment or real ticket issuance. Prices are displayed as INR by convention; backend has no currency field. Dates are displayed as supplied by the server, without timezone conversion.

Tokens are kept in memory, refreshed on 401 with a single shared refresh request, and cleared on logout or page reload. Booking retry reuses its key while the dialog remains open and payload is unchanged; closing/reopening or reloading loses that key. Do not retry an uncertain booking after reopening without checking My bookings first. No localStorage credentials.

The API is not mocked. JS syntax checked if Node is available; live end-to-end testing requires the running backend. Verify customer and admin flows before public deployment.
