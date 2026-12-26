# Go-Live Checklist

Everything that must change before NutriCoach takes a real payment from a real
coach. Written 2026-09-18, last checked against `master` in all three repos on
2026-12-23. Notifications added 2026-12-24.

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

The app reads steps and sleep from Health Connect, so Google Play asks two extra things before it
accepts a release: fill in the **Health apps declaration** in the Play Console (steps and sleep,
read only, shown to the client and their coach, and used to fill in habits), and link a privacy policy
that covers them. `/privacy` has that text; have the lawyer in §1.2 read it.

### 1.6 WhatsApp templates must be approved

WhatsApp only lets a business start a conversation with a pre-approved template.
Create these seven in WATI (category **Utility**, language **English**) and wait for
approval. The names and `{{variables}}` must match exactly; the source of truth is
`WhatsAppTemplate.java`. Until a template is approved, its messages fail and are
logged as `FAILED`.

| Name | Body |
|---|---|
| `nutricoach_portal_invite` | Hi {{name}}! Your coach has set up your NutriCoach account. Sign in at {{link}} using this mobile number to see your plans and log progress. |
| `nutricoach_meal_plan_share` | Hi {{name}}! Your coach has shared a new meal plan with you: {{plan}}. Sign in to NutriCoach to see it. |
| `nutricoach_check_in_reminder` | Hi {{name}}! Your weekly check-in is due. Log it on NutriCoach so your coach can track your progress. |
| `nutricoach_new_message` | Hi {{name}}! You have a new message from your coach on NutriCoach. Open {{link}} to read and reply. |
| `nutricoach_form_request` | Hi {{name}}! Your coach has sent you a form to fill in on NutriCoach. Open {{link}} to answer it. |
| `nutricoach_habit_reminder` | Hi {{name}}! You still have something to tick off on NutriCoach today. Open {{link}} to log it. |
| `nutricoach_payment_reminder` | Hi {{name}}! A reminder about your coaching payment of {{amount}}, due {{date}}. Open {{link}} to see how to pay your coach. |

WhatsApp also requires that people have agreed to be messaged, so coaches should
have each client's OK before adding their number.

### 1.7 Notifications need keys

Without them everything still works, but the Notifications switch is hidden and
clients get WhatsApp only. Coaches then get no alert at all when a client writes.

**Browsers.** Run `npx web-push generate-vapid-keys` once and set `VAPID_PUBLIC_KEY`
and `VAPID_PRIVATE_KEY` on the backend. Keep the pair: changing it later turns
notifications off for everyone who had them on.

**Android app.**

1. Create a free project at console.firebase.google.com and add an Android app with
   the package name `com.nutricoach.client`.
2. Put the downloaded `google-services.json` in `nutricoach-android/app/` and rebuild.
3. In Project settings → Service accounts, generate a private key. Set
   `FIREBASE_SERVICE_ACCOUNT` on the backend to that file's contents, as JSON or
   base64. This one is a secret: never commit it.

On an iPhone, notifications only work after the site is added to the Home Screen
(iOS 16.4 or later). The page says so.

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
VAPID_PUBLIC_KEY  VAPID_PRIVATE_KEY   # browser notifications, see §1.7
VAPID_SUBJECT                   # mailto: or https: address; defaults to PORTAL_URL
FIREBASE_SERVICE_ACCOUNT        # Android notifications, see §1.7
OPENAI_MODEL                    # defaults to gpt-6-luna; change it when OpenAI retires that model
OPEN_FOOD_FACTS_USER_AGENT      # barcode lookups: "YourApp/1.0 (contact address)", they ask apps to say who they are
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

- **CI is switched off** in GitHub's settings since 2026-12-22, for both repos. Turn
  it back on before launch: `gh workflow enable CI -R rajibksahoo/nutricoach`, and
  the same for `nutricoach-web`. It then runs on every push
  (`.github/workflows/ci.yml`): backend tests plus a boot of the production image,
  and the web build plus the e2e suite against backend `master`. **Deployment is
  still manual.**
- **Backend image:** `Dockerfile` at the backend root. It listens on `$PORT` and
  answers `/actuator/health`, so Railway can use it as is. The web app needs no
  image on Vercel.
- **Observability is configured but unproven.** Sentry (both repos) and PostHog
  (web) are wired and inert until their keys are set. Nothing has ever reported
  a real event, so treat the first deploy as the test: throw one error and
  confirm it lands.
- **S3 bucket** in `ap-south-1` (Mumbai) for DPDP data residency. CORS must allow
  browser `PUT` (program covers, progress photos, chat files) and `GET` (progress photos)
  from the frontend origin.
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
- **Food photos.** Local runs return a canned answer and send nothing. With a real key, try ten
  plates you have weighed (dal, sabzi, biryani, a thali) before telling clients about it, and look at the
  cost per photo in OpenAI's dashboard. The same key now runs meal plan generation on GPT-6 Luna, so generate a plan too.
- **AI programs and suggested replies.** Local runs return a canned answer. With a real key, paste three real plans
  (one messy, one of 12 weeks) and compare every exercise, set and week with the original. Then ask for replies to ten
  check-ins, with one that mentions pain and one in Hindi or Hinglish: no medical advice, nothing made up.
- **Barcode scanning with a camera.** Typing the number under the barcode was checked against the live
  Open Food Facts; pointing a phone at a pack was not. Try the web portal and the Android app.
- **Steps and sleep from a real phone.** On the emulator, which has no steps or sleep, only turning it on and
  off was checked.
- **Printed plans on paper.** Checked as a PDF from Chrome only.

---

- **Chat files on real devices.** Photos, videos and voice notes were sent and played on
  2026-12-24 in desktop Chrome and on the Android emulator, against a local S3 server.
  Try each kind from a real iPhone to the coach's browser and back: iPhones record in
  different formats, and some of their videos may not play in every desktop browser.

- **The coach app on a real phone.** Checked at phone sizes in a desktop browser on 2026-12-24.
  On an iPhone, look at the notch, the home bar, and the message box while the keyboard is open.

- **Notifications on real devices.** Browser push was delivered for real in desktop
  Chrome on 2026-12-24. An iPhone, Firefox and Android with a real Firebase project
  are untested. Turn it on in Profile, have the other side send a message, and check
  that tapping the notification opens the chat.

---

## 5. Unfinished UI a paying coach will see

Nothing visible is left. The empty **Live Sync** column was removed from the Programs
list on 2026-12-24 (web, `fix/unread-badge-and-live-sync`).

Everything unfinished is hidden from the menus by a flag in
`nutricoach-web/lib/features.ts`: Recipe Books, Metric Groups, and the Food Journal
tab on a client. Leave those flags off until the pages are real.

---

## 6. Suggested order

1. Fill in `lib/legal.ts`, get the policies reviewed (§1.1, §1.2)
2. Create the Razorpay live plans and wire the webhook (§1.4), and generate the
   notification keys (§1.7)
3. Set up hosting + all environment variables, confirm both dev-mode flags are
   off (§1.3, §2)
4. Turn CI back on (§3)
5. Deploy, then work through §4 — the things nobody has seen work

Related: `PROGRESS.md` (feature history and open backlog), and P6 in that file,
which tracks the §4 items.
