# Claims Portal (Angular)

The web app for claimants, claims staff and supervisors. See the main [README](../README.md#frontend) for what each person can do.

```bash
npm install
npm start      # http://localhost:4200, with /api proxied to http://localhost:8080 (proxy.conf.json)
npm test
npm run build
```

## Layout

| Path | What |
|------|------|
| `src/app/core/` | `AuthService` (sign-in, token in sessionStorage, refresh before expiry), the interceptor that adds the token and signs out on 401, route guards, `ApiService` (one method per endpoint), and API types (`models.ts`) |
| `src/app/shared/` | Formatting helpers and the status badge |
| `src/app/pages/login/` | Sign-in |
| `src/app/pages/claimant/` | My claims, make a claim |
| `src/app/pages/staff/` | Work queue |
| `src/app/pages/supervisor/` | Claims load board |
| `src/app/pages/claim/` | The claim page for everyone. What it shows and which actions it offers depend on the person. |

Standalone components, signals and lazy-loaded routes. No UI library: styles are in `src/styles.css`.
