# Book Farm Villa — Mobile Backend Plan

Branch: `feature/mobile-app-backend`. Website and mobile app share one backend
and one database. Existing tables/APIs are the source of truth; nothing
existing is renamed, deleted, or broken. New code is added only where the
mobile app genuinely needs something the website backend does not have.

## API inventory (reuse vs new)

### Reused as-is by the mobile app (no new endpoint needed)

| API | Purpose | Auth |
|---|---|---|
| `GET /api/v2/properties/cards` | Property list cards (ACTIVE only, no contact details) | Public |
| `GET /api/v2/properties/cities` | City filter | Public |
| `GET /api/v2/properties` | Property search (public view for non-staff) | Public |
| `GET /api/v2/properties/{id}` | Property detail (public view, ACTIVE only) | Public |
| `GET /api/properties/**`, `GET /api/vendors/**`, `GET /api/amenities/**` | Legacy public reads | Public |
| `GET /api/reviews/property/**`, `GET /api/reviews/vendor/**` | Reviews | Public |
| `POST /api/reservations/quote`, `POST /api/reservations` | Price quote + reservation | Public |
| `POST /api/leads`, `POST /api/partners` | Enquiry / partner interest | Public |
| `POST /api/auth/login` | Email/password login (staff/admin) | Public |
| `GET/POST/PUT/DELETE /api/bookings/**` | Booking management | ADMIN/STAFF only — app customer bookings need a new scoped API later |

Property list/detail for mobile therefore needs **no** `/api/mobile/properties`
duplicate: `/api/v2/properties/**` already serves ACTIVE listings with a public
view that hides contact details, with pagination, filters, and caching.

### New in this slice

| API | Purpose | Auth |
|---|---|---|
| `POST /api/mobile/auth/otp/request` | Start mobile OTP login `{phone}` | Public, rate-limited |
| `POST /api/mobile/auth/otp/verify` | Verify OTP `{phone, otp, name?, dateOfBirth?}`, returns existing `AuthResponse` + JWT | Public, rate-limited |
| `GET /api/mobile/bookings` | Own bookings only (JWT user id) | Authenticated |
| `GET /api/mobile/bookings/{id}` | Own booking only; another customer's id returns 404 | Authenticated |
| `POST /api/mobile/bookings` | Create booking via existing `ReservationService` pricing/flow, linked to logged-in user | Authenticated |
| `GET /api/mobile/partner/properties` | Properties owned by logged-in partner only | Authenticated |
| `GET /api/mobile/partner/bookings` | Bookings on logged-in partner's properties only | Authenticated |

## Database reuse

- `users` table reused for mobile customers: lookup by existing `phone`
  column (`UserRepository.findByPhone` added — query only, no schema change).
- New mobile users are created as `GUEST` with the phone number, a placeholder
  unique email (`<phone>@mobile.bookfarmvilla.local`, never mailed to) because
  `users.email` is NOT NULL unique, and a random encoded password.
- OTP slice: no table/column changed.
- Slice 1 (customer bookings): `V19__mobile_booking_customer_link.sql` adds
  nullable `bookings.customer_user_id` -> `users(id)` `ON DELETE SET NULL`
  plus an index. Existing admin/website bookings keep NULL and are
  unchanged; they do not appear in the app until the team backfills the link
  (no phone-number matching is done, to avoid exposing a booking to whoever
  controls a recycled/mistyped number). Mobile-created bookings are linked
  automatically. Customer name/phone come from the logged-in user, never the
  request body. Response is a customer-safe DTO (no commission, GSTIN,
  internal notes, or transaction reference). No cancel endpoint: cancellation
  stays via support ticket (later slice), team cancels.
- Properties, vendors, partners, bookings, reviews, amenities keep using the
  existing tables, so website and app see the same records.
- Slice 2 (Partner Mode): there was **no** property-to-owner link before
  (`properties` had no vendor/partner/user column, `partners` is only a
  public enquiry table, `vendors` are not linked to properties).
  `V20__mobile_property_owner_link.sql` adds nullable
  `properties.owner_user_id` -> `users(id)` `ON DELETE SET NULL` plus an
  index, so one login works for customer + Partner Mode. Existing listings
  keep NULL and are unchanged; a partner sees a property/bookings only after
  the team assigns `owner_user_id` (admin assignment UI/API is a later
  slice - until then assignment is a manual DB update by the team).
  Partner booking DTO includes customer name/phone for hosting, excludes
  commission/earnings and internal notes until the money slice. Partner
  property DTO excludes the original property name (team-only).

## OTP: demo now, real later

- Demo OTP comes from `app.mobile.otp.demo-code` in `application.yml`
  (placeholder default `1234`, override with Render env `MOBILE_OTP_DEMO_CODE`).
- Challenges live in memory: 5-minute expiry, max 5 verify attempts, max 5
  requests per phone per 10 minutes.
- Before real launch: generate a random OTP, send via WhatsApp (Meta Cloud
  API) / SMS, remove the demo code, and move challenge storage out of memory
  if the backend ever runs more than one instance.

## Caching notes

- Existing Caffeine cache (`CacheConfig`) and public cache headers already
  cover property reads; mobile reuses them through `/api/v2/properties/**`.
- Booking availability/status must never be served from stale cache — keep
  reservation/booking reads uncached, as today.
- Never cache per-user data under a shared key.

## What remains (later slices, new tables only where unavoidable)

1. ~~Customer-scoped booking APIs~~ Done in Slice 1 (above); cancel via
   support ticket still to come with item 5.
2. ~~Partner mode reads~~ Done in Slice 2 (above). Still to come: admin
   assignment of `properties.owner_user_id`, partner add/edit property,
   check-in/check-out.
3. Money system (does not exist in website backend): commission split,
   partner withdrawal/locked amounts, payouts — new tables linked to
   `bookings`/`users`, added by backward-compatible Flyway migrations.
4. Refer & Earn, creator coupons, listing-partner 1% — new tables linked to
   `users`/`properties`.
5. Support tickets — new table linked to `users`/`bookings`.
6. Push notifications (FCM token per user — new column or small table) and
   real WhatsApp OTP.
7. Date of birth storage for 18+ compliance (validated in this slice when
   supplied; not yet persisted — needs one nullable column migration).
8. Payment gateway (Razorpay) webhook + refund automation, last stage.

## Rules kept

- No existing API, table, column, or response shape changed.
- Config in existing `application.yml`, placeholders only, no secrets committed.
- Work stays on `feature/mobile-app-backend`; merge to master only after review.
