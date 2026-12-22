# Go-Live Checklist

Everything that must change before NutriCoach takes a real payment from a real
coach. Written 2026-09-18 against `master` in all three repos.

Every item below was verified against the code, not assumed. Where something is
**unverifiable locally**, it says so rather than pretending it passed.

---

## 1. Blockers — the product is wrong or unsafe without these

### 1.1 Business identity is still placeholder text

`nutricoach-web/lib/legal.ts` holds **10 `REPLACE_ME` values**. Razorpay merchant
onboarding and the DPDP Act 2023 both require these to be real, public and
consistent with your registration.

| Field | What it needs |
|---|---|
| `legalEntityName` | Registered entity, e.g. "Acme Wellness Technologies Pvt Ltd" |
| `registeredAddress` | Full registered address incl. PIN |
| `gstin` | 15-character GSTIN as printed on invoices |
| `cin` | CIN / LLPIN, or blank for a proprietorship |
| `supportEmail` | Monitored support address |
| `grievanceEmail` | Grievance officer's address (DPDP requirement) |
| `grievanceOfficer` | Grievance officer's name |
| `supportPhone` | Reachable Indian number |
| `jurisdictionCity` | City whose courts have jurisdiction |
| `policiesLastUpdated` | The date you publish the policies |

Find them with `rg REPLACE_ME lib/legal.ts`.

**Safety net that already exists:** `LegalShell` calls
`hasUnreplacedPlaceholders()` and renders a visible draft banner on every policy
page while any placeholder remains. So shipping with these unset is loud, not
silent — but it is still shipping a draft.

### 1.2 The policy copy has not been reviewed by a lawyer

`/terms`, `/privacy`, `/refund` are a starting draft written to the shape
Razorpay expects. They are **not legal advice**. Get your own counsel to read
them before you accept money.

### 1.3 `MSG91_DEV_MODE` must be false in production

This is the single most dangerous environment variable in the system. When true
it enables **both**:

- `POST /api/v1/auth/demo-login` — issues a valid coach JWT for any phone number
  with no OTP at all (`AuthService.demoLogin`)
- the universal OTP `111111`, for **both** coach login and the client portal
  (`AuthService`, `ClientAuthService`)

It defaults to `false` in `application.yml` and the endpoint returns 403 when
off, so the default is safe. The risk is someone setting it in a hosting
dashboard to debug and leaving it on. **Verify it is unset in prod after every
deploy.**

### 1.4 Razorpay must be live, not dev

- `RAZORPAY_DEV_MODE` unset/false — when true the backend skips real Razorpay
  calls and returns a dummy checkout URL
- `RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET` — live keys
- `RAZORPAY_WEBHOOK_SECRET` — the webhook is the **only** source of truth for
  subscription activation; if it is wrong, payments succeed and nobody is
  activated
- `RAZORPAY_PLAN_ID_STARTER` / `_PROFESSIONAL` / `_ENTERPRISE` — three plans must
  actually exist in the Razorpay dashboard, priced **including 18% GST**:
  **₹1,178.82 / ₹2,948.82 / ₹5,898.82** (₹999 / ₹2,499 / ₹4,999 plus GST).
  Razorpay charges exactly the plan price and nothing adds GST for you
- Register the webhook URL in the Razorpay dashboard and point it at the
  deployed backend

Pre-GST prices live in `nutricoach-web/lib/plans.ts` and `BillingService.PRICES`.
If Razorpay charges anything other than that plus 18%, the backend logs an error
("Check the plan's price") on the first payment, but still issues the invoice.

### 1.5 Android — finished, not released

The web portal covers clients at launch, so this can follow later. It needs a
signing key and a Google Play developer account, and a release build
refuses to run without `-PnutricoachApiUrl=https://your-api-host/`.

### 1.6 WhatsApp templates must be approved

WhatsApp only lets a business start a conversation with a pre-approved template.
Create these four in WATI (category **Utility**, language **English**) and wait for
approval. The names and `{{variables}}` must match exactly; the source of truth is
`WhatsAppTemplate.java`. Until a template is approved, its messages fail and are
logged as `FAILED`.

| Name | Body |
|---|---|
| `nutricoach_portal_invite` | Hi {{name}}! Your coach has set up your NutriCoach account. Sign in at {{link}} using this mobile number to see your plans and log progress. |
| `nutricoach_meal_plan_share` | Hi {{name}}! Your coach has shared a new meal plan with you: {{plan}}. Sign in to NutriCoach to see it. |
| `nutricoach_check_in_reminder` | Hi {{name}}! Your weekly check-in is due. Log it on NutriCoach so your coach can track your progress. |
| `nutricoach_new_message` | Hi {{name}}! You have a new message from your coach on NutriCoach. Open {{link}} to read and reply. |

WhatsApp also requires that people have agreed to be messaged, so coaches should
have each client's OK before adding their number.

---

## 2. Environment variables

### Backend (`nutricoach`) — every one is required, none have safe defaults

```
DATABASE_URL  DATABASE_USERNAME  DATABASE_PASSWORD
JWT_SECRET                      # base64-encoded 256-bit key
MSG91_AUTH_KEY  MSG91_TEMPLATE_ID
WATI_API_ENDPOINT  WATI_API_TOKEN
PORTAL_URL                      # the web app's address, WITHOUT /portal, e.g. https://app.example.com
RAZORPAY_KEY_ID  RAZORPAY_KEY_SECRET  RAZORPAY_WEBHOOK_SECRET
RAZORPAY_PLAN_ID_STARTER  RAZORPAY_PLAN_ID_PROFESSIONAL  RAZORPAY_PLAN_ID_ENTERPRISE
S3_BUCKET_NAME  AWS_ACCESS_KEY_ID  AWS_SECRET_ACCESS_KEY
CORS_ALLOWED_ORIGINS            # the real frontend origin, not a wildcard
OPENAI_API_KEY
```

Optional but strongly recommended:

```
SENTRY_DSN                      # unset = Sentry off and you fly blind on 500s
SENTRY_ENVIRONMENT              # defaults to "production"
```

Leave `MSG91_DEV_MODE` and `RAZORPAY_DEV_MODE` **unset** — both default to false.

`PORTAL_URL` has no default on purpose. Unset, the "send portal invite" action
fails with a clear error, and the WhatsApp ping a client gets when their coach
messages them falls back to "open the app" with no link. Neither is silent, but
both are worse than setting it.

JWT expiry is 72 hours in `application.yml` (local dev uses 720 to avoid
re-login). No change needed.

### Frontend (`nutricoach-web`)

```
NEXT_PUBLIC_API_URL=https://<your-backend>     # required; wrong value 404s every request
NEXT_PUBLIC_RAZORPAY_KEY_ID=rzp_live_...       # without it, Billing refuses to open checkout
```

Optional but strongly recommended:

```
NEXT_PUBLIC_POSTHOG_KEY=phc_...                # product analytics; EU cloud
NEXT_PUBLIC_POSTHOG_HOST=https://eu.i.posthog.com
NEXT_PUBLIC_SENTRY_DSN=https://...             # browser error monitoring
SENTRY_ORG  SENTRY_PROJECT  SENTRY_AUTH_TOKEN  # build-time source map upload
```

Both analytics and browser Sentry require `NODE_ENV=production` **and** their
key, so a dev build sends nothing even if the keys leak into `.env.local`. The
three `SENTRY_*` build vars are optional: without them the build still succeeds,
you just get minified stack traces.

`NEXT_PUBLIC_DEV_MODE` must be **unset**. `IS_DEV_MODE` also requires
`NODE_ENV !== "production"`, so a production build cannot show the "OTP is
111111" banner even if the flag is set — but unset it anyway.

Everything `NEXT_PUBLIC_*` is inlined into the browser bundle. Never put the
Razorpay **secret** or the webhook secret here.

---

## 3. Infrastructure

- **CI runs on every push** (`.github/workflows/ci.yml` in both repos): backend
  tests plus a boot of the production image, and the web build plus the e2e suite
  against backend `master`. **Deployment is still manual.**
- **Backend image:** `Dockerfile` at the backend root. It listens on `$PORT` and
  answers `/actuator/health`, so Railway can use it as is. The web app needs no
  image on Vercel.
- **Observability is configured but unproven.** Sentry (both repos) and PostHog
  (web) are wired and inert until their keys are set. Nothing has ever reported
  a real event, so treat the first deploy as the test: throw one error and
  confirm it lands.
- **S3 bucket** in `ap-south-1` (Mumbai) for DPDP data residency. CORS must allow
  browser `PUT` (program cover uploads) and `GET` (progress photos) from the
  frontend origin.
- **Database** is Supabase Postgres. Liquibase runs on boot; changesets `013`,
  `020` and `023` are demo data marked `context="local"`. Until 2026-12-22 no
  context was configured, so they **would have run in production**; now
  `application.yml` sets one and CI checks a fresh database has no clients. Any
  database deployed to before then needs its demo coach and clients removed.

---

## 4. Never verified outside local dev

These are not known failures. They are things nobody has ever seen work.

- **Progress photos rendering.** `S3Service` returns
  `https://local-dummy-download-url.example.com/...` in local dev, which never
  resolves. The photo grid has only ever been observed in its placeholder
  fallback state. Whether a real photo displays is untested.
- **Program cover uploads.** Same dummy-URL bypass locally; the browser `PUT`
  against real S3 CORS has never run.
- **The Razorpay webhook → activation round trip.** Local dev skips real
  Razorpay calls entirely, so activation has only been exercised against the
  dev-mode stub.
- **Planner drag/drop** (move and Shift-copy) — verified by hand locally, worth
  one pass on the deployed build.
- **Any WhatsApp message actually arriving.** Every local run uses a `local-`
  token, which logs the message instead of sending it. The request format is
  tested against WATI's published v3 API, but no real one has been made. **Verify
  this first after deploying: it is the retention loop.** Send yourself a portal
  invite, then look for `FAILED` rows in `notification_logs`. `SENT` means WATI
  accepted the message; only WATI's dashboard shows whether it was delivered.

---

## 5. Unfinished UI a paying coach will see

This is the honest state of the product surface, not a bug list.

- **8 Library sub-pages are placeholder stubs**: `/library/forms`, `/habits`,
  `/ingredients`, `/meal-plans`, `/nutrition`, `/recipes`, `/sections`,
  `/tasks`. Each renders a "coming soon" description. They are reachable from
  the Library section pane.
- **16 buttons show a "coming soon" toast** rather than doing anything —
  concentrated in the Exercises and Workouts library screens (tag browser, AI
  suggestions, bulk actions, share, row actions) plus `Master Planner` on the
  program planner.
- **One client-detail tab** ("part of the broader client roadmap") is a stub.
- **Live Sync** column on the Programs list is decorative by design.
- **Package / pkgEnd** slot on client detail is unwired — it needs a per-client
  billing model, which does not exist (subscriptions are coach-tier).

Decide per item whether to finish it, hide it, or leave it visibly labelled.
Eight dead nav entries is a lot for a product someone is paying ₹999+/month for.

---

## 6. Suggested order

1. Fill in `lib/legal.ts`, get the policies reviewed (§1.1, §1.2)
2. Create the Razorpay live plans and wire the webhook (§1.4)
3. Set up hosting + all environment variables, confirm both dev-mode flags are
   off (§1.3, §2)
4. Deploy, then work through §4 — the four things nobody has seen work
5. Decide what to do about §5 before inviting the first paying coach

Related: `PROGRESS.md` (feature history and open backlog), and P6 in that file,
which tracks the §4 items.
