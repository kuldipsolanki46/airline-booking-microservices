# AERO React frontend

A responsive React/Vite interface for the **microservices branch** of AERO.
It uses your real API Gateway at port 8080, not sample data.
Search flights, register/login, book seats, see real booking statuses,
cancel bookings, and manage flights as an administrator. The architecture tab
describes the implementation; it is not a live telemetry dashboard.

## Develop locally
Run API Gateway on port 8080 (including via Kubernetes port-forward).
In this folder:
```bash
npm ci
npm run dev
```
Visit http://localhost:5173. Vite proxies /api to port 8080.
Use Node.js 20.19+ or 22.12+ (Node 22 LTS recommended).

## Build and serve from the API Gateway
From the repository root:
```bash
cd frontend
npm ci
npm run build
cd ..
mkdir -p api-gateway/src/main/resources/static
cp -a frontend/dist/. api-gateway/src/main/resources/static/
```
The built index.html replaces the previous landing page. Other old static
files can remain until you verify the new interface; the new index does not
reference them. Do not put Node modules in Git. The supplied package-lock.json pins the build dependencies. Commit it along
with the source. A prebuilt dist/ is included in the ZIP if you want to skip
Node installation for the initial deployment.
Rebuild the gateway image, load it into kind, and restart its deployment:
```bash
docker compose --env-file .env.microservices -f compose.microservices.yaml build api-gateway
kind load docker-image aero-microservices-api-gateway:latest --name aero
kubectl -n aero rollout restart deployment/api-gateway
kubectl -n aero rollout status deployment/api-gateway --timeout=180s
kubectl -n aero port-forward svc/api-gateway 8080:8080
```
Restart any old port-forward before using the new one. Ensure the gateway's
security/routing configuration serves / and /assets/** if applicable.
Then visit http://localhost:8080.

## Notes
- Auth is stored in memory; reload requires sign-in. Refresh tokens rotate automatically.
- Booking retries reuse the same idempotency key while the reservation dialog is open.
- Pending bookings displayed in My trips refresh every five seconds.
- The previous monolith live deployment is not changed by these commands.
- Admin account creation/role assignment remains the backend's responsibility.
- Prices, available seats, and statuses come from the backend. No payment processing.
- The backend remains authoritative for access control, seat inventory, pricing, validation,
  and booking outcomes. Internal service endpoints are not exposed.
