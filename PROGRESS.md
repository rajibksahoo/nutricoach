# NutriCoach — Design Match Plan

## Who this is for (decided 2026-09-22)

> **NutriCoach is for independent fitness coaches and personal trainers in
> India, who currently run their clients' training over WhatsApp messages and
> spreadsheets.**

That sentence is the filter for every "should I build this?" from here on. If a
feature does not make that coach's week easier, it waits.

**Why this persona and not nutritionists:** the fitness path is the one that
actually works end to end today — exercises → workouts → multi-week programs →
assign to client → client sees it on web and Android → completions come back.
The nutrition *library* (meal plan templates, recipes, ingredients, recipe
books) is four stubs, and reuse is precisely how a nutritionist scales past ten
clients. Option B was sellable in a month; this one is sellable now.

**Update 2026-12-22: the nutrition library is live.** Meal plans moved into the
Library with a new planner: type "2 roti" and press Enter, one day repeats for
the week, portions in roti/katori/pieces, autosave, assign to many clients.
Coaches can add their own foods. **Meals** sit next to them: whole dishes with
ingredients and a recipe (102 built in, plus the coach's own), added to a plan by
name, with ingredients that can be changed for one plan only. A meal *is* the
recipe, so there is no Recipes section; recipe books are still a hidden stub.
The paragraphs around this one describe the September decision.

- [ ] Check the drafted serving weights (1 roti = 40 g, 1 katori dal = 150 g, …) on Library → Foods
- [ ] Check the 40 drafted meals (amounts and recipes) on Library → Meals
- [ ] Check the 62 meals added 2026-12-23 from the "60+ Flexible Dieting Recipes" book (Ekansh Taneja): dishes and
      amounts are from the book, the steps are ours, macros come from our foods
- [ ] Check who can eat what (vegan, veg, egg, non-veg, Jain) on Library → Foods and Meals. The marks were drafted
      2026-12-25 and decide which swaps a vegetarian or Jain client is offered

**What it does not mean:** nutrition is not dropped. The per-client meal plan
builder and AI generation stay, and they are a genuine differentiator against
pure training tools — that is the "meal plans too" line on the landing page.
What is parked is the reusable template layer.

**Already done under this decision** (web `feat/fitness-coach-launch`): landing
hero and feature grid re-aimed at fitness coaches; Library nav filtered to
launched groups only via a `launched` flag on each group in `LibrarySidebar`
(Nutrition / Habits / Forms hidden, routes still resolve); all 16 "coming soon"
controls deleted from the Exercises, Workouts and program-planner screens.

**Revisit this when** you have paying fitness coaches and either they keep
asking for meal-plan templates, or your distribution turns out to be
dietitians. Flip a nav group's `launched` to `true` when its pages are real.

**Still open:** the product is named NutriCoach and now sells to fitness
coaches. Survivable, but it is a live tension, not an oversight.

## One client surface (decided 2026-09-22)

> **The client experience is the web portal (`nutricoach-web/app/(client)/portal/*`).
> WhatsApp carries notifications. The Android app is parked.**

The two surfaces did the same job: 10 portal routes against 11 app screens, for
1,766 lines of TypeScript against 5,886 lines of Kotlin. The only thing the
native app could do that a web page cannot is push — and push was never built
(no FCM, no `google-services.json`). The app had never been released, so
parking it cost nothing: zero users.

**Parity was verified first.** The portal calls every `/api/v1/portal/*`
endpoint the app does, workout completion included, so no client capability was
lost. The backend is untouched by this decision — both surfaces always shared
the same API.

**What would reopen it:** paying coaches asking for a native app, or WhatsApp
delivery proving unreliable enough to be worth replacing (GO-LIVE §4 — WATI
session messages only land inside the 24-hour window after the client last
messaged). If notifications are the real need, an installable PWA with web push
on the existing portal is the cheaper first step, not reviving the Kotlin app.

Recorded in `nutricoach-android/README.md` and the parked banner at the top of
that repo's `CLAUDE.md` (branch `docs/park-android`).

---

> **Note:** the design-match queue below is **complete**. The title of this file
> is historical; the persona statement above is what governs new work.

> **Plan reset (2026-05-08):** the original 30-day MVP plan is archived at the bottom of this file. The single active goal now is to **match the design produced by Claude Design** for the NutriCoach product surface, screen by screen.
>
> Source of truth: `nutricoach-workout-builder/` design bundle (Workout Builder.html + sibling JSX prototypes + `colors_and_type.css`). Implement in `nutricoach-web` (Next.js + Tailwind). Backend (`nutricoach`) only changes if a screen needs an API that does not yet exist — design parity is not blocked on backend work.

---

> **Before going live:** `GO-LIVE.md` lists everything that must change before
> taking a real payment — business details, Razorpay live setup, environment
> variables, the four things never verified outside local dev, and the unfinished
> UI a paying coach would see.

## Billing correctness (2026-12-22)

be `fix/billing-correctness`, web `fix/billing-and-security-updates`.

- **Lapsed coaches** (trial over, payment failed, cancelled and past the paid
  period) keep their data but get a 402 on adding clients and AI. Clients keep
  their portal. The rule is `SubscriptionGate.hasAccess`, exposed to the web app
  as `accessActive` on `GET /billing/status`.
- **Plan changes** retire the old plan only when the new one activates, and late
  webhooks for an old plan no longer affect the coach. Renewals now extend the
  paid period.
- **Invoices** are numbered globally from `invoice_counters` (changeset 032), and
  GST is split out of the amount charged. Razorpay plans must include GST, see
  GO-LIVE §1.4.
- **Downgrades** start when the paid period ends, as the pricing page says. The new
  subscription is created with a future `start_at` (status `SCHEDULED`, changeset
  033) and the old one stops renewing once it is authorised. Razorpay's "update
  subscription" call was not an option: it refuses UPI and e-mandate.

---

## Android app finished, one-off workouts reach clients (2026-12-22)

- be `fix/scheduled-workouts-reach-clients`: a workout the coach put on a single
  date was saved and counted on the coach's Training card but never shown to the
  client. It now is, with the coach's note, on web and Android.
- android `feat/complete-client-app`: sign-in needs only a phone number, every
  control is backed by real data, failed loads say so, chat is live, first unit
  tests, release build shrinks from 20 MB to 2 MB.
- CI is switched off in GitHub's settings for now. Turn it back on before launch:
  `gh workflow enable CI -R rajibksahoo/nutricoach` and the same for `nutricoach-web`.

## Anytime workouts, check-ins without a meal plan (2026-12-22)

Branch `feat/anytime-workouts-and-check-ins` in all three repos.

- "Assign workout" without a date now reaches the client as an **Anytime**
  workout (`GET /portal/workouts/anytime`). It can be done any day, once a day,
  until the coach removes it. A finished one counts on the coach's Training card.
- `check_ins.meal_plan_id` is optional (migration 034), so clients who only train
  can check in. This also repaired the coach's own "Add Check-in" form, which
  never sent a meal plan and so always failed.

## Spring Boot 4.2 (2026-12-22)

be `chore/spring-boot-4`. 3.3 to 4.2.1, supported until December 2027 (3.5 and
4.0 are already out of support or about to be). Brings Jackson 3 (`tools.jackson.*`
imports), Hibernate 7, Spring Security 7, Sentry 8 and springdoc 3. The API
contract is unchanged. Swagger is now on in the local profile only.

## Client page and inbox controls (2026-12-22)

web `feat/finish-client-and-inbox-actions`. Every control now works or is gone:
Message, Assign, limitations, chart range, logging measurements, the Meal Plan tab,
and the inbox's notes and updates. Dates use the local day everywhere (web), and
the server runs on India time.

---

## WhatsApp templates and live chat (2026-12-22)

be `feat/whatsapp-templates-and-live-chat`, web `feat/live-chat`, both on top of
the billing branches above.

- **WhatsApp** now goes out only as approved templates through WATI's v3 API
  (`WhatsAppTemplate`, `WatiService`). The old free-text call could never have
  worked: wrong request format, no country code, and refusals sent with HTTP 200
  counted as success. Failed sends are now kept in `notification_logs`.
- **Chat** refreshes itself every 5 seconds while the tab is visible, on both
  sides. Polling, not SSE: no open connections to manage, and the inbox list is
  now three queries instead of two per client.
- **Open:** delivery receipts (WATI webhooks), and telling a coach about a new
  message when the app is closed.

---

## Quick Status (updated 2026-06-11 after full audit)

| Area | Status |
|------|--------|
| Backend (auth, clients, plans, billing, progress, AI, WhatsApp, messaging, library) | ✅ Built — all 10 modules with integration tests |
| Frontend design tokens (Indigo + Teal, Inter, new radii/shadows) | ✅ Done |
| App shell sidebar | ✅ Done — 212px slate-900 surface with indigo active state |
| Workout Builder screen + modals | ✅ Done |
| Library (section pane + right-pane) | ✅ Done — right-pane migrated to indigo (web PR #36) |
| Clients screen | ✅ Done — design ported, list + sparklines wired to backend |
| Inbox / Messaging screen | ✅ Done — backend shipped (PR #19), InboxScreen wired to `/api/v1/messages` (web PR #37) |
| Polish pass (toasts, focus rings, empty states, hover states) | ✅ Done (web PR #38) |
| Client portal (login, home, meal-plans, chat, check-ins, progress, profile) | ✅ Done — wired to `/api/v1/portal/*` |
| Programs screen (list + 4-week planner + create/edit/assign) | ✅ Done — Claude-design port (be #24, web #43) |
| Android client app (`nutricoach-android`) | ✅ Working end-to-end — all screens + client write-backs (be #29, android #1, 2026-07-08) |
| Dashboard (daily action queue) | ✅ Done — rebuilt on a new `/coach/dashboard/overview` aggregate (be #31, web #50) |
| Revenue path (onboarding, legal/pricing pages, Razorpay Checkout) | ✅ Done — web `feat/billing-legal-onboarding`; **business details in `lib/legal.ts` are still placeholders** |
| Coach-side Training tab (client detail) | ✅ Done — programs + workouts + schedules on one tab (be/web `feat/client-training-assignments`) |
| Programs list Tags + Equipment columns (P3) | ✅ Done — tags input + derived equipment (be/web `feat/program-equipment-tags`) |
| Progress-photos grid (client Overview) | ✅ Done — real thumbnails + View All (be/web `feat/client-progress-photos`); **real image rendering is unverified until prod** |
| Program templates + planner notes + list filters (P5) | ✅ Done — coach-owned templates, not a curated catalogue (be/web `feat/program-templates`) |
| Client-detail cards: Training, Notes, Updates, Limitations | ✅ Done — (be/web `feat/client-detail-data`); **Package / pkgEnd** became the Payments tab on 2026-12-24 |

**The design-match queue is complete**, the Programs screen has shipped, **P1/P2/P4 are done**, the **Dashboard has been rebuilt as a daily action queue**, and the **revenue path (onboarding + legal pages + real Razorpay Checkout) has shipped**. Next work comes from the backlog below. The design-match queue and the unwired-slot list are now clear (**Package / pkgEnd** became client payments, item 16, on 2026-12-24). `Master Planner` used to sit beside it here; that button was deleted on 2026-09-22 rather than specified. The remaining engineering work is **P6, prod-only verification**, and filling in `nutricoach-web/lib/legal.ts` before taking a payment. **Before going live:** fill in the `REPLACE_ME` business details in `nutricoach-web/lib/legal.ts` and have the policy copy reviewed.

- Revenue path (web `feat/billing-legal-onboarding`, frontend-only — `Coach` already had `businessName`/`gstin`) — the first run and the paying path. **Onboarding:** a skippable 3-step setup at `/onboarding` (identity → practice + GSTIN validation → first client); `auth/otp` now routes on the backend's `isNewCoach`, falling back to "no name set" so an interrupted first run resumes. **Legal:** `/terms`, `/privacy`, `/refund`, `/pricing`, `/contact` under a public `(legal)` group with a shared `LegalShell`, linked from the landing footer — Razorpay merchant onboarding and the DPDP Act both require these to be public and consistent. Every business detail lives in `lib/legal.ts` as an explicit `REPLACE_ME` placeholder (`rg REPLACE_ME lib/legal.ts`); **the copy is a draft and is not legal advice.** **Billing:** real in-page Razorpay Checkout via `lib/use-razorpay.ts` (the old flow used `window.open`, which was popup-blocker-prone and gave no success signal) plus `pollUntilActive` — the webhook, not the browser, is the source of truth for activation. One `lib/plans.ts` catalogue now feeds the landing page, `/pricing` and `/billing`, mirroring `SubscriptionGate.clientLimitFor`. Also hardened dev affordances: `IS_DEV_MODE` requires `NODE_ENV !== "production"` **and** the flag, so a stray env var can't ship an "OTP is 111111" banner to real users. 43/43 e2e, tsc + build clean.
  - **Note:** the new-coach redirect broke `auth.spec.ts`, which logs in with a fresh phone and expected `/dashboard`. The spec was the stale side; it now expects `/onboarding`.
- **P4 — hardcoded trial UI.** ✅ **Done.** `ProgramListView`/`ProgramPlannerView` render `TrialChip` fed by a new `lib/use-subscription.ts` hook over `GET /billing/status` (the overview endpoint is dashboard-only). **Caught in review:** the hook derived its day count with `Math.ceil` while `DashboardOverviewService` uses `ChronoUnit.DAYS.between` (truncating), so the same coach read "14 days left" on Programs and "13" on the dashboard. Now floored to match, gated on `status === "TRIAL"`, and reusing `getBillingStatus` from `lib/billing-api.ts` instead of a hand-rolled response type. Guarded by a cross-screen e2e that signs in as a **fresh** coach on purpose — the shared E2E coach's trial expired in July, so both formulas clamp to 0 and the test would have passed either way.

- Coach-side Training tab (be/web `feat/client-training-assignments`) — a coach can attach training three ways (assign a program, assign a workout, schedule a workout for a date) but the client-detail Training tab showed only the dated schedules, so assigning an 8-week program left the tab reading "nothing assigned" while the client's own portal listed the workouts. **Backend:** new `GET /api/v1/library/clients/{clientId}/assignments` (`ClientTrainingService` + `ClientTrainingController`) returning programs and workouts for one client — assignments were previously queryable only *by program* or *by workout*, the wrong axis for a client screen. Both repository finders already existed, so no schema or query work. Unassign reuses the existing per-program/per-workout DELETEs. Assignments whose program or workout was since deleted are dropped rather than rendered nameless. **Names are resolved server-side** — `ScheduleResponse` gained `workoutName` too — which let the frontend delete `workoutNamesCache`, a module-level mutable Map that fetched every workout once per session and never invalidated, so a rename showed stale text until reload. `ClientTrainingIntegrationTest` (6 cases incl. tenant isolation); 282 backend tests green. **Frontend:** `TrainingTab` extracted out of `ClientsScreen.tsx` (985 → 836 lines) into its own file with shared `Card`/`CardTitle`/`iconBtnStyle` in `detail-ui.tsx`; three cards, each hidden when empty, optimistic remove with rollback. 4 new Playwright specs; 47/47 e2e, tsc + build clean, verified by screenshot against the live stack.
  - **Note:** the new integration test first collided with `WorkoutTemplateIntegrationTest` on test phone `9800050001`. That class's `@BeforeEach` deletes its coach without deleting clients first (it never had any), so the leftover client tripped `fk_clients_coach` and failed 4 unrelated tests. Test phone numbers are a shared namespace — `grep -rho "98000[0-9]\{5\}" src/test` before picking one.
  - **Also fixed:** `client-detail.spec.ts` asserted `getByText("Profile")` unscoped, which matches both the sidebar nav link and the Settings panel heading — it tripped strict mode when the panel rendered in time and passed on the *sidebar* when it didn't. Now scoped to `getByRole("main")`.

- P3 — Tags and Equipment columns (be/web `feat/program-equipment-tags`). **Tags** turned out to be half-built: the list already rendered `p.tags` and the backend already accepted tags on create *and* update — but no modal had a tags field, so the column was permanently a dash. Added a chip input to `CreateProgramModal` (Enter or comma commits, Backspace deletes the last chip, case-insensitive dedupe, whitespace normalised) wired through both the library and planner submit paths. **Equipment** is genuinely derived, not stored: one batched native query in `ProgramDayRepository.findEquipmentByProgramIds` walks `program_days → workouts → workout_section_assignments → workout_sections → workout_section_exercises → exercises.equipment`, skipping soft-deleted rows and blank equipment, grouped so the whole list costs one extra query rather than one per row. `ProgramSummaryResponse` gained `equipment`; `ProgramEquipmentIntegrationTest` (6 cases: derivation, dedupe across days, no days, bodyweight/blank, deleted exercise, deleted workout). 288 backend tests green; 4 new Playwright specs, 51/51 e2e, tsc + build clean.
  - **Layout regression caught by looking at it, not by the tests:** the row grid gave Tags **90px** and neither data cell truncated. That was harmless while both columns were dashes; with real values the text spilled over the program name, which was itself starved (`1fr` resolved to ~144px including the cover tile, wrapping "8-Week Hypertrophy" across three lines). Retightened to `1fr 120px 150px 80px 60px 90px 84px` with `gap: 12` and ellipsis truncation on both cells (full value in `title`). Beside the Library section pane this list only gets ~940px — worth remembering before adding another column.

- Progress-photos grid (be/web `feat/client-progress-photos`) — the Progress Photos card on client Overview rendered three grey boxes labelled "progress 1/2/3" and `photos` was hardcoded `[]`, because a `ProgressPhoto` belongs to a *progress log*, not a client, and nothing could ask for a client's photos without walking every log. **Backend:** `GET /api/v1/clients/{clientId}/progress/photos` (`ProgressService.getPhotos`, beside `/chart`) joining `ProgressPhoto` to `ProgressLog` to filter by client and carry each photo's log date back; new `ClientPhotoResponse` (named apart from the log-scoped `PhotoResponse` — springdoc keys components by simple name). `ClientProgressPhotosIntegrationTest` (5 cases incl. excluding another client *of the same coach*, which is the join's real failure mode); 293 tests green. **Frontend:** `components/clients/ProgressPhotos.tsx` — three most recent thumbnails with log dates, **View All** modal grouping every photo by date, and the dead **Compare** button removed rather than left decorative. `ClientDetail.photos` deleted: photos are now fetched per selected client like the chart, so a field permanently set to `[]` was pure cruft. 4 new Playwright specs; 55/55 e2e (three consecutive clean runs), tsc + build clean.
  - **Pre-signed URLs expire after 60 minutes, and local dev never resolves them at all** (`S3Service` returns a `local-dummy-download-url.example.com` host). So a dead image is a normal state: every tile has an `onError` fallback to a labelled placeholder. **Real image rendering is therefore unverified** — it needs the prod bucket; folded into P6 below alongside the CORS check.
  - **Caught by a flaky test, and it was a real defect:** `photos` defaulted to `[]` while the fetch was in flight, so the card flashed "No photos uploaded yet." on every client before the photos arrived. Fixed by keeping `photos` **undefined** until resolved and rendering a distinct loading state — the test only failed under parallel load, but the flash was there for every user.

- P5 — Programs stubs (be/web `feat/program-templates`). Four of the five stubs closed; each turned out to be a different shape.
  - **Per-day notes** — `ProgramDay.notes`, `SetProgramDayRequest.notes` and `setProgramDay(…, notes)` had all existed since the Programs build; only the affordance was missing, so notes could be stored but never written. Added a note editor to the day-card menu and a note indicator on cards. **Caught while wiring it:** the drag/move and paste handlers called `setProgramDay` *without* notes, and that endpoint replaces the row — so once notes existed, dragging a card would have silently erased its note. Both call sites now resend them.
  - **Filter / Tags toolbar** — both buttons now open popovers that filter the loaded list (no new endpoint). Options are derived from the coach's own data rather than a fixed list, so the panel can never offer a value matching nothing. The empty state's "Clear search" now clears filters too, which would otherwise have been a dead end.
  - **Save to Library** — **deleted rather than built.** A planner day stores a `workoutId` picked from the coach's library, so the workout is *already* in the library; the action had no meaning. What it was reaching for is the template feature below.
  - **Explore Templates** — built as **coach-owned templates, not the curated global catalogue** the banner implied. Mirroring `workout_templates` (global, no `coach_id`, seeded) would have needed someone to author credible training blocks before the feature did anything; letting a coach flag a program they already built is useful on day one and covers the missing "duplicate program" action too. Backend: `is_template` on `programs` (changeset 025), `GET /programs?templates=`, `PUT /programs/{id}/template`, `POST /programs/{id}/instantiate` deep-copying the program and its days. 300 backend tests green.
  - **`Master Planner` is still a `coming soon` toast** — deliberately untouched, see the backlog note.
  - **MapStruct silently mapped `isTemplate` to false.** Lombok names the getter `isTemplate()`, so the bean property is `template` while the DTO component is `isTemplate` — no match, no warning, just `false` on every response. Fixed with an explicit `@Mapping(target = "isTemplate", source = "program.template")`. Watch for this on any other boolean DTO field.
  - **`uniquePhone()` in the e2e helpers was a bare millisecond timestamp**, so parallel workers could mint the same phone and race the unique-phone constraint — surfacing as an occasional `demo-login failed: 500` once the suite passed ~60 tests. Now timestamp + random suffix. 61/61 green across three consecutive runs.

- Client-detail cards (be/web `feat/client-detail-data`) — four of the five unwired slots on the Clients screen, each a different shape.
  - **Training stats** — real planned-vs-completed over 7 and 30 days, next week, and the last completion. This was blocked when the screen was designed and became cheap once completions, schedules and program assignments all landed. The date-range expansion was **extracted out of `PortalWorkoutService.listUpcoming`** into a shared `plannedBetween`, which is the same walk bounded to a range — so the coach's Training card and the client's own workout list can never disagree about what was planned.
  - **Notes** — new `client_notes` table (changeset 026) + CRUD + inline add/edit/delete. A note is addressed through its client, so the service checks the note actually belongs to that client; otherwise one coach's note id could be edited under a different client of theirs.
  - **Updates feed** — **derived at read time, no `activity_log` table.** Unions messages, check-ins, progress logs, workout completions and the join event. The alternative (a table written from every mutation path) touches five modules and is easy to leave half-wired; this costs a handful of small indexed reads per view and cannot drift from the truth. Filter menu is wired to the types the feed can actually contain.
  - **Limitations** — **a fix, not a feature.** The design shows a date per entry, but `health_conditions` is a plain `string[]`, so the UI filled in the *client's join date*. A coach reading "Shoulder impingement · 12 Mar" would think that was when it was recorded. The date is simply gone now; promoting to a dated table stays available if it ever matters.
  - Also removed the **`Check Result`** button on the Training card — never wired, and a dead button beside real numbers reads worse than no button.
  - **`Logged weight 72.50 kg`** — `weight_kg` is `numeric(5,2)`, so both this feed and the dashboard's rendered the trailing zero. Now formatted through `common/util/Measures.formatKg`; fixing only the new feed would have made two views disagree about the same event.
  - **Self-inflicted:** inserting the new method above `listUpcoming` stranded its `@Transactional`, giving one method two and the other none. Lombok then stopped processing and ~40 errors appeared in unrelated files (`BillingService` "cannot find symbol: log"). When Lombok symbols vanish en masse, look for an annotation error, not a real break.
- 313 backend tests green (13 new); 66/66 e2e (6 new), tsc + build clean.

---

## Design source

Canonical bundle (extracted, do not check in):
`C:\Users\rajib\AppData\Local\Temp\design\nutricoach-workout-builder\`

| File | Implements |
|------|------------|
| `project/Workout Builder.html` | App shell + screen wiring |
| `project/colors_and_type.css` | Brand tokens, Inter font stack |
| `project/shared.jsx` | AppSidebar, Toast, helpers, palettes |
| `project/clients.jsx` | Clients screen |
| `project/inbox.jsx` | Messaging / Inbox screen |
| `project/library.jsx` + `workouts.jsx` | Library screen + Workouts tab |
| `project/builder-screen.jsx` + `builder.jsx` | Workout Builder canvas |
| `project/workout-editor.jsx` | Workout Editor modal |
| `project/exercise-modal.jsx` | Exercise create/edit modal |
| `project/workout-create-modals.jsx` | Create-chooser + template picker |
| `project/modals.jsx` | Assign + Schedule modals |
| `project/tweaks-panel.jsx` | Dev-only — **skip** |

Three chat transcripts live alongside (`chats/chat1.md` … `chat3.md`) — re-read before iterating on a screen so the user's intent stays intact.

---

## Implementation queue (in order)

Each item lands on its own `feat/design-…` branch. After PR + review the next item starts.

1. **Design tokens** (`feat/design-tokens`)
   - Inter (self-host or `next/font/google`), Inter Display, Inter XL fallbacks
   - Move palette in `globals.css` from emerald to indigo `#4F46E5` + teal `#14B8A6`
   - Replicate full token set from `colors_and_type.css` as CSS variables
   - Update `lib/utils.ts`/Tailwind config if any tokens are referenced through Tailwind utility shortcuts
   - Refresh `Button`, `Card`, `Badge`, `Input`, `Spinner` to consume new tokens
2. **App shell** (`feat/design-app-shell`)
   - Port `AppSidebar` from `shared.jsx` to `components/layout/Sidebar.tsx`
   - Update sidebar nav items + active state to match design (indigo accent, slate-900 surface)
3. **Workout Builder screen** (`feat/design-workout-builder`)
   - Replace `app/(dashboard)/workout-builder/_components/builder-screen.tsx` and `builder.tsx`-equivalents with the design's `builder-screen.jsx` + `builder.jsx`
   - Keep wiring to existing backend APIs where present; mock the rest with the design's static fixtures until APIs land
4. **Workout Editor modal** (`feat/design-workout-editor`) — `workout-editor.jsx`
5. **Exercise modal** (`feat/design-exercise-modal`) — `exercise-modal.jsx`
6. **Create-workout modals** (`feat/design-create-workout-modals`) — `workout-create-modals.jsx`
7. **Assign + Schedule modals** (`feat/design-assign-schedule-modals`) — `modals.jsx`
8. **Library screen** (`feat/design-library`) — `library.jsx` + `workouts.jsx`; the design's outer chrome is a **232px grouped section pane** (not tabs), already matching the existing `/library/*` route group. The redesign work here is the right-pane content: Everfit-style table, filter chips, bulk-action bar.
9. **Clients screen** (`feat/design-clients`) — `clients.jsx`
10. **Inbox / Messaging screen** (`feat/design-inbox`) — `inbox.jsx`
11. **Polish pass** — toast, focus rings, empty states, keyboard hints, hover states audited against the prototypes

---

## Working rules

- **Match the visual output, not the prototype's structure.** The prototypes are React + inline styles loaded by Babel-standalone; production code stays Next.js + TypeScript + Tailwind, with design tokens in CSS variables and component primitives in `components/ui/*`.
- **One screen per branch.** Open a PR per branch and wait for explicit approval before merging.
- **No backend changes** unless a screen needs an endpoint that does not exist. If one does, note it here and call it out in the PR.
- **Skip the Tweaks panel.** It is a design-time dev affordance and should not ship.
- **Don't render the prototype in a browser** unless explicitly asked — read HTML/CSS/JSX directly per the bundle README.

---

## Done

- Design tokens (`feat/design-tokens`) — Indigo + Teal palette, JetBrains Mono added.
- App shell (`feat/design-app-shell`) — sidebar at 212px with indigo active state.
- Workout Builder canvas (`feat/design-workout-builder`) — already ported; redundant tokens stripped from `workout-builder.css`, font binaries deleted, route opted into fullBleed.
- Workout Editor modal (`feat/design-workout-editor`) — already ported; entrance animations added.
- Library section pane (`feat/design-library-and-modal-polish`) — restored to match `library.jsx` `navGroups`: 232px white surface, four uppercase group headers (Fitness / Nutrition / Habits / Forms), indigo active state, violet `NEW` pill. Modal animations (`exercise`, `create-workout`, `assign`, `schedule`) revived from broken `fadeIn`/`slideUp` references to the actual `wb-fadeIn`/`wb-slideUp` keyframes.
- Clients + Inbox screens (`feat/design-clients-and-inbox`) — ported `clients.jsx` (sub-pane + tabbed detail with Overview/Metrics, sparkline charts, status pills, profile card, updates feed) and `inbox.jsx` (3-pane: conversations + thread bubbles + profile/notes/updates). Replaced the old `(list)` route group + `ClientsSidebar`. Added `/clients` and `/messages` to the dashboard `fullBleed` paths.
- Clients backend wiring (`feat/clients-backend-wiring`) — `ClientsScreen` now fetches `GET /api/v1/clients` on mount and lazy-loads `GET /api/v1/clients/{id}/progress/chart` for the selected client; Weight + Body Fat sparklines come from real progress logs. Mapper in `lib/clients-api.ts` handles status enum, goal label, deterministic avatar tone, joined date, and limitations from `healthConditions`. Falls back to the design fixture in dev when the API URL is unset / returns empty / errors.
- Programs (`feat/programs-design-match`, be #24 / web #43) — Program Library list (gradient/initial cover tiles, weeks, row actions) + in-page **1/2/4-week drag/drop planner** (move + Shift-copy, Add Week, per-day workout picker, exercise-line card previews) + **Create/Edit modal** with cover-image upload via the existing S3 presign flow + **Assign-to-clients** modal. Backend `Program` gained `weeks`/`modality`/`experienceLevel`/`tags`/`cover_*` (weeks authoritative, `duration_days = weeks*7`); new `client_program_assignments` table + `ProgramAssignmentService`. Rendered from both `/library/programs` and `/library/fitness/programs`; old `programs/[id]` detail routes removed. Backend 206 tests green; frontend typecheck + build pass.
- Program → client visibility (`feat/programs-assign-to-client`) — **P1 closed** via a **derive-live** approach (no materialized schedule rows): `PortalWorkoutService` expands each active `ClientProgramAssignment` into dated upcoming workouts (start date + dayNumber − 1, today onward) with exercise-line previews; exposed at `GET /api/v1/portal/workouts` (`ClientWorkoutController`, role CLIENT). Frontend: `lib/client-workouts-api.ts`, new `/portal/workouts` page (grouped-by-date list + empty state), "Today's Workout" card on the portal home, "Workouts" tab in `ClientNav`. `PortalWorkoutIntegrationTest` (4 cases) green; frontend tsc cle- Program Calendar card menu (`feat/program-calendar-card-menu`, frontend-only) — the planner workout-card ••• button (in `ProgramPlannerView.tsx`), previously a one-click delete, is now a **meatballs menu**: hover shows a black "More Options" tooltip; click opens **Save to Library / Copy / Delete**. Save → green top-right toast ("Workout saved to Library", UI-only — no save-as-template endpoint yet). Copy → toast + click-to-paste mode where hovering any day cell reveals a blue **Paste** button that writes the workout to that day via `setProgramDay`. Delete → confirm dialog ("Are you sure…") with Cancel + red **OK** routed to the existing `removeDay`. `Esc` cancels paste/dialog; the existing Shift-drag copy/move flow is untouched. Verified via headless-Chrome screenshots of all five states; tsc clean.

- Android client wave (2026-07-08, be #29 / android #1 / #30) — turned the read-mostly Android app into a **working client app**, built by parallel Opus subagents per `architect-parallel-dispatch`. **Backend** (`feat/portal-client-writes`): `POST /api/v1/portal/check-ins` (client-supplied `coachNotes` stripped) and `POST /api/v1/portal/progress` reusing existing services; workout completion via changeset 024 `client_workout_completions` + idempotent `POST /api/v1/portal/workouts/complete` + `completed` flag on `GET /portal/workouts` (260 tests green). **Android** (`feat/fitcoach-app`): Meal Plans list + detail (consuming the previously unused endpoints), Mark-done on the Today hero + Done pills on Coaching, real Task card (last-7-days check-ins) + check-in form overlay (meal-plan picker, adherence slider), Log-weight dialog on You with chart refresh, Settings Profile/About subviews, `nutricoach://join?coach=` deep-link prefill. Every flow verified on the emulator against the live backend with DB-row checks. Deferred to a later wave: push/FCM, meal logging + macro-goal sync, Google Fit steps, streaks (still stubs per `DESIGN_SPEC.md`). Also merged #30 fixing CLAUDE.md's stale React-Native mobile row.

- Dashboard revamp (be #31 / web #50) — replaced the four vanity counters + recent-clients list with a **one-window daily action queue**. Backend: new `GET /api/v1/coach/dashboard/overview` (`DashboardOverviewService`) aggregating counts, a prioritised action queue (unanswered messages → overdue check-ins → expiring plans → no plan → onboarding), today's sessions/check-ins, roster + tier limit, subscription/trial and an activity feed. Built server-side because every signal was previously per-client only (~3 requests × roster from the browser); it now runs ~10 coach-scoped queries flat, using new `GROUP BY` aggregates (`findUnreadConversations`, `findLastCheckInPerClient`) and loading the roster once into a map. Overdue reuses `CheckInReminderScheduler`'s 7-day rule; the cap comes from `SubscriptionGate.clientLimitFor` (now public) so the reported and enforced limits can't drift. Old `/coach/dashboard` kept but `@Deprecated` — no contract break. `DashboardOverviewIntegrationTest` (16 cases incl. tenant isolation) green; full suite 276 green. Frontend: `lib/dashboard-api.ts` typed off the regenerated `types/api.ts`, `components/dashboard/*`, `/dashboard` added to `fullBleed`. The queue **groups by client** (one row per person, top-priority reason leading, others as secondary pills) — showing one client under several reasons read as noise. Also extracted the duplicated `Spark`/`Delta`/`ClientAvatar`/`StatusPill` into `components/ui/` (Clients + Inbox now import them) and replaced two hardcoded values with real data: the sidebar's fake `badge: 3` and the trial chip's copy. 5 new Playwright specs; 24/24 e2e, tsc + build clean.
  - **Note:** `DashboardOverviewResponse.RecentClient` had to be renamed `RosterClient` — it collided with the deprecated `DashboardResponse.RecentClient` in the OpenAPI component namespace, so springdoc emitted only one schema and the generated client type silently lost `createdAt`. Watch for this whenever two nested DTO records share a simple name.

---

## Decisions (locked 2026-05-08)

- **Library:** adopt the design's **232px grouped section pane** — Fitness / Nutrition / Habits / Forms as uppercase group headers with items underneath each (matches `library.jsx` `navGroups`). _Earlier note here said "top tabs" — that was a misread of the design from only `shared.jsx`; corrected 2026-05-09 after the implementation didn't match._
- **Fonts:** load Inter via `next/font/google`. No self-hosted TTFs. Inter Display / Inter XL fall back to Inter weights — close enough at our scale.
- **Brand migration:** **per-screen**. Each redesign branch migrates its own screen from emerald to indigo. No global flag-day rewrite. `globals.css` keeps both palettes available until the queue is done.

---

## Backlog: competing with Everfit (audit 2026-12-23)

Written from the code on `master` in all three repos and Everfit's own feature
and pricing pages. This is the active backlog; the 2026-06-11 one below it is
mostly closed. Numbers are stable IDs, so keep them when items are reordered.

**Workout experience (1 to 8): built 2026-12-23** on `feat/workout-logging` in all
three repos, merged. All 187 built-in exercises have a video since 2026-12-24
(`feat/exercise-videos`). They are YouTube videos made by other people, so one can
disappear; a coach can always use their own exercise with their own video.

**Check-ins and progress (9 to 11): built 2026-12-23** on `feat/check-ins-forms-habits`
in all three repos, merged. Before going live they
need the S3 bucket's CORS rule and two more WhatsApp templates (see `GO-LIVE.md`).

**Notifications (13): built 2026-12-24** on `feat/push-notifications` in all three repos.
Browser push for coaches and clients (`/api/v1/push`, `/api/v1/portal/push`, table
`push_devices`), switched on in Profile. Clients get push where it is on and WhatsApp
otherwise; the 7 am workout reminder and the coach's "New message" alert are push only.
Design: `docs/designs/2026-12-23-push-notifications.md`. Still open:

- Server keys, and a Firebase project before Android can receive anything (`GO-LIVE.md` §1.7).
- Never tried on a real iPhone, in Firefox, or on Android with a real Firebase project.

**Photos, videos and voice notes in chat (12): built 2026-12-24** on `feat/chat-attachments` in all
three repos, merged the same day. One file per message, uploaded
straight to storage. Design and limits: `docs/designs/2026-12-24-chat-attachments.md`. Checked in
Chrome and on the Android emulator against a local S3 server that verifies signatures; never tried on
a real iPhone, in Firefox, or with the real bucket.

**Coaches collecting payment from clients (16): built 2026-12-24** on `feat/client-payments` in all
three repos. Clients pay the coach's own UPI ID; the coach confirms by hand and repeating payments renew
themselves. Design and limits: `docs/designs/2026-12-24-client-payments.md`. No real UPI app has been
tried yet, and the new WhatsApp template needs approval (GO-LIVE §1.6).

**Coach app on a phone, group messages and saved replies (14, 15, 21): built 2026-12-24** on
`feat/coach-on-phone` in the backend and web repos. Design and limits:
`docs/designs/2026-12-24-coach-on-phone.md`. Never tried on a real iPhone or a real Android phone.

**Client import and groups (27): built 2026-12-24** on `feat/groups-automation-pdf-food` in the backend and
web repos. Clients, Import takes cells pasted from Excel or Google Sheets, or a CSV file, and shows what will
happen to every row before anything is saved. Groups filter the client list and pick people for a group
message, a form or a habit. A new client now becomes `ACTIVE` when they first sign in or are given a workout,
program or meal plan, so they no longer miss the check-in and habit reminders. Design and limits:
`docs/designs/2026-12-24-client-import-and-groups.md`.

**Workouts without internet and exercise swap (38, 39): built 2026-12-25** on `feat/offline-workouts-and-swap`
in all three repos. Design and limits: `docs/designs/2026-12-25-offline-workouts-and-swap.md`. Not tried on a real
iPhone or a real Android phone.

**Check-in review (36): built 2026-12-25** on `feat/check-in-review` in all three repos. Design and limits:
`docs/designs/2026-12-25-check-in-review.md`. Changeset 051 adds two columns to `check_ins`.

### Suggested order (decided 2026-12-25)

Replanned after reading the "2027 AI-Native Fitness Coaching App" deck. Its strongest ideas are workouts without
signal, swapping an exercise and AI that saves the coach time. Its React Native and Supabase stack is ignored: ours
is built. 1 to 16, 21 and 27 are done, except trying 15 on a real iPhone.

Before the first beta coaches:

1. ~~Workouts without internet: 38.~~ Built, see above.
2. ~~Exercise swap: 39.~~ Built, see above.
3. ~~Check-in review: 36.~~ Built, see above.

During the beta, before the public launch:

4. ~~AI program builder: 33.~~ Built, see `docs/designs/2026-12-26-ai-coach-tools.md`.
5. ~~AI check-in summary and draft reply: 40.~~ Built, same note.
6. ~~Clients who are slipping: 37.~~ Built, same note.
7. **Coach's logo and colours: 23**, together with the pricing change below.
8. **Data export: 41.**

After launch: 42, 22, 43. Move 22 up if the first coaches train people in person and sell session packs. Wait until
coaches ask: 26, 29 and everything under "Later". Built 2026-12-26, ahead of this order: 17, 18, 19, 20, 24, 25, 28, 34.

**Pricing, with 23:** every feature on every plan, with a monthly AI allowance that grows with the plan. Today AI meal
plans are blocked on Starter. AI programs and replies are on every plan with a daily limit until then.

**Start now, they take weeks of waiting:** the outside approvals and accounts in `GO-LIVE.md`.

The evidence for this order is thin: one deck, software vendors' blogs and reviews. Show 36 to three to five trainers
before building 4 to 8, and ask what took the most time last week and why their last client left. Their answers
outweigh this list.

### Must have

**Workouts**

- [x] **1. Exercise videos and instructions for clients.** Video, rest and notes are saved, but `ClientWorkoutLineResponse` only carries name, sets and target. Section names are dropped too. Web portal and Android.
- [x] **2. Set-by-set logging.** Weight, reps and effort per set. `client_workout_completions` only stores that a workout was done.
- [x] **3. Exercise history and personal bests**, for client and coach. Needs 2.
- [x] **4. Guided workout screen with a rest timer.** Web portal and Android.
- [x] **5. Built-in exercise library.** A new coach starts with zero exercises: the 10 seeded ones are local-only or added by a manual script. Everfit has 1,000+ with videos.
- [x] **6. Supersets, circuits, intervals, AMRAP/EMOM, tempo and RPE** in the workout builder. It has sets, reps, time, rest and weight.
- [x] **7. Completing a missed workout.** `PortalWorkoutService.listUpcoming` starts at today, so yesterday's workout disappears and cannot be marked done.
- [x] **8. Changing a program for one client.** Assignments read the program live, so an edit changes it for everyone assigned. Meal plans already copy on assign.

**Check-ins and progress**

- [x] **9. Progress photos uploaded by the client.** Front, side or back, from the portal and the app. Shrunk first, and the location data is dropped.
- [x] **10. Custom check-in and intake forms**, including a health questionnaire in our own words (the official PAR-Q+ is copyrighted). "Yes" answers are pointed out to the coach.
- [x] **11. Habits and tasks** (steps, water, sleep) with streaks and an optional 7 pm WhatsApp reminder. Numbers are typed in; reading them from the phone is separate work.

**Communication and access**

- [x] **12. Photos, videos and voice notes in chat.** Videos up to 100 MB, voice notes up to 5 minutes.
- [x] **13. Notifications.** Push, workout reminders, and an alert to the coach when a client writes. Android push needs a Firebase project.
- [x] **14. Coach app on a phone.** Every coach screen fits a phone, with a bar at the bottom in place of the sidebar. Arrows replace dragging in the workout builder; the program planner has Copy and Paste.
- [ ] **15. iPhone access.** Mostly covered by 13: the portal and the coach app can be added to the Home Screen. Room for the notch and home bar, and no zoom on fields. Left: try it on a real iPhone. There is no iOS app.

**Money**

- [x] **16. Coaches collecting payment from clients.** To the coach's own UPI ID, with packages, renewals and overdue reminders. The coach confirms each payment by hand. Covers the unwired Package / pkgEnd fields listed further down.

### Should have

- [x] **38. Workouts without internet.** They open, can be logged and finished with no signal, and are sent later. Web portal and Android.
- [x] **39. Exercise swap.** The client picks another exercise for the same muscles when a machine is taken or it hurts, and the coach sees what was done instead.
- [x] **36. Check-in review.** One queue of submitted check-ins with the answers, weight change, photos and workouts done. The coach replies and the next one opens. The client gets a notification about the reply, but not on WhatsApp.
- [x] **37. Clients who are slipping.** The dashboard points out clients who missed at least 2 workouts and half their plan in 7 days, or did nothing for 7 days. "Message" opens the chat with a draft. Hidden for 3 days after any message from the coach. Web only.
- [x] **33. AI program builder.** The coach types or pastes a plan in their own words and gets a program to correct before anything is saved. Text only, up to 12 weeks, 10 a day. Not tried with a real OpenAI key yet.
- [x] **40. AI check-in summary and draft reply.** Inside check-in review, only when the coach asks; the coach edits and sends. 50 a day. Not tried with a real OpenAI key yet.
- [ ] **41. Data export.** A coach can take their clients and history with them.
- [x] **17. Food logging by clients.** Tick off planned meals, add anything else by search or by typing it in. The coach sees each day against the plan in the Food Journal tab. Web portal and Android.
- [x] **18. Food swaps.** The client swaps a planned food for a similar one with about the same calories, for that day only. Foods without a diet mark are never offered to a client with a diet restriction. Allergies are only a reminder.
- [x] **19. Steps and sleep** from Health Connect, on Android only. Read when the app opens; they fill in matching habits. No iPhone: a web page cannot read Apple Health.
- [x] **20. Welcome series and scheduled messages.** The series counts from the client's first sign-in and is off until the coach turns it on. "Send later" sits in the inbox.
- [x] **21.** Broadcast messages and saved replies
- [ ] **22.** Session booking with Google Calendar sync and session credits
- [ ] **23.** Coach's logo and colours in the client app
- [x] **24. Streaks, badges and workout ratings.** Weeks in a row with a workout, six badges, and 1 to 5 stars with a note after a workout.
- [x] **25. Weights from the client's max, and automatic progression.** "75% of max" shows each client their own kg. An exercise can also go up by a set amount once every set reached its target.
- [ ] **26.** Custom metrics beyond weight, body fat, waist, chest and hip
- [x] **27.** Bulk client import and client groups
- [x] **28. Printing plans.** A clean page for meal plans, workouts and programs; the browser saves it as a PDF.
- [ ] **29.** Hindi and regional languages in the app
- [x] **34. Food from a photo or a barcode.** The client agrees once, the photo goes to OpenAI and is not kept, and they correct the guess before saving. 10 photos a day per client. Barcodes come from Open Food Facts, which has few Indian products. Accuracy has never been checked with a real key, see `GO-LIVE.md` §4.
- [ ] **42.** Public page for a coach, to share on Instagram and WhatsApp
- [ ] **43.** Logging sets by voice

### Later, only if paying coaches ask

- [ ] **30.** Group chat, community forum, challenges and leaderboards
- [ ] **31.** On-demand workout and video library
- [ ] **32.** Team members and roles
- [ ] **35.** White-label app, public API and coach marketplace

---

## Backlog (audit 2026-06-11)

### Shipped since last update
Messaging is **done**: `messaging/` module (entity/repo/service/mapper, `MessageController` at `/api/v1/messages/*` + `ClientMessagingController` at `/api/v1/portal/messages`, changeset `015-create-messages.xml`, `MessagingIntegrationTest`) and `InboxScreen` is wired via `lib/messaging-api.ts` (web PR #37). The original messaging proposal that lived here is obsolete and was removed. **WhatsApp notification on in-app send shipped 2026-09-22** (be #40, `ClientMessageNotifier`): a coach's message pings the client, throttled to one ping per thread the client has caught up on, with a 24h nudge for a cold thread. Note it has never actually been delivered — see GO-LIVE §4. Still open from the original proposal: mark-as-read endpoint (no controller exposes one), WATI inbound webhook, real-time delivery (polling/SSE).

### Backend exists, UI missing (frontend-only work, highest value first)
1. ~~**Schedule/assignment visibility in the client experience**~~ ✅ **Done** — the client-detail Training tab now shows all three sources (assigned programs, assigned workouts, dated schedules) with inline unassign. See the shipped log above.
2. ~~**Progress-photos grid on Clients screen**~~ ✅ **Done** — new all-photos-per-client endpoint + real thumbnails and a View All modal. See the shipped log above.

> Shipped since the 2026-06-11 audit: **Programs screen** (be #24 / web #43), **library row actions** for workouts (edit / duplicate / assign / delete in `app/(dashboard)/library/workouts/page.tsx`), **P1 — assigned programs reach the client portal** (`feat/programs-assign-to-client`), and **P2 — assign-modal parity for programs** (`feat/assign-program-modal-parity`). All removed from this list.

### Known gaps / follow-ups from the Programs work (recommended next, in order)
- **P1 — "Assign Program" reaches the client.** ✅ **Done** (`feat/programs-assign-to-client`) — taken via derive-live rather than materializing `client_workout_schedules`: `PortalWorkoutService` + `GET /api/v1/portal/workouts` + portal `/portal/workouts` page. If a coach-facing calendar or per-day completion tracking is later needed, revisit materialization.
- **P2 — Assign-Program modal parity.** ✅ **Done** (`feat/assign-program-modal-parity`, web-only — the backend endpoints already existed). `AssignProgramModal` takes a `programId` prop, fetches assignees on open via new `listProgramAssignments`/`unassignProgram` in `lib/programs-api.ts`, and renders a "Currently assigned (N)" block with inline remove (optimistic + rollback, no confirm dialog, matching `AssignWorkoutModal`). The row subtitle adds `Starts {date}` — programs carry `startDate`, workouts don't. Already-assigned clients are **disabled** in the picker with an `ASSIGNED` pill, because backend `assign` is idempotent: re-selecting them would silently no-op rather than update their start date.
- **P3 — Real data in empty columns.** ✅ **Done** — Tags are now settable and Equipment is derived; see the shipped log above. (The Live Sync column, which never did anything, was removed on 2026-12-24.)
- **P4 — Replace hardcoded trial UI.** ✅ **Done** — see the shipped log above (`lib/use-subscription.ts` + `TrialChip`, day-count formula reconciled with the backend).
- **P5 — Wire/scope remaining stubs.** ✅ **Done** — per-day notes, Filter/Tags and coach-owned templates shipped; see the log above. The last open item, `Master Planner`, closed 2026-09-22: it was never defined anywhere in the repo or the design bundle, so the button was **deleted** rather than specified (web #61, 0 references remain). If the feature is ever wanted it starts from a blank page, not from this stub.
- **P6 — Prod-only verification.** Manually confirm planner drag/drop (move + Shift-copy); confirm the prod S3 bucket CORS allows browser `PUT` for cover uploads (local dev uses the `local-` dummy-URL bypass); **confirm progress photos actually render** — pre-signed `GET` URLs never resolve locally, so the photo grid has only ever been seen in its placeholder state.

### Other unwired Client fields
The redesigned `/clients` screen has visual slots for several things the backend doesn't track yet. Decide per-field whether to build the backend or drop the slot:

- ~~**Notes**~~ ✅ **Done** — `client_notes` table + CRUD + an editable card.
- ~~**Limitations / injuries**~~ ✅ **Resolved as a fix, not a feature** — still `clients.health_conditions`, but the UI no longer invents a date. Revisit only if dated injury history is genuinely wanted.
- ~~**Progress photos**~~ ✅ **Done** — all-photos-per-client endpoint + grid.
- ~~**Updates feed**~~ ✅ **Done** — derived at read time, **no `activity_log` table**.
- ~~**Training stats**~~ ✅ **Done** — the assignment story landed, so this became cheap.
- ~~**Package / pkgEnd**~~ ✅ **Done** — client payments (item 16), in their own tables and separate from the coach's own subscription.

Until each is implemented, the design's empty-state placeholders ("No notes yet", "No photos uploaded yet", "Not tracked", etc.) carry the screen.

---

## Archived: original 30-day MVP plan

The original 30-day plan that drove backend implementation is preserved at `PROGRESS.archive.md` for historical reference. Backend status as of the reset:

- Week 1 (scaffold + auth + schema): complete
- Week 2 (clients + meal plans + dashboard): backend complete
- Week 3 (progress + billing + WhatsApp): backend complete
- Week 4 (AI + branding + launch): partially complete (Day 22, 24, 26 done; 23 partial; 25, 27, 28, 29, 30 deferred until design parity is reached)

Backend modules and integration tests remain green and are not part of this redesign queue.