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
| `GET /api/mobile/partner/earnings` | Own earnings + summary (available/locked/paid/pending) | Authenticated |
| `GET/PUT /api/mobile/partner/payout-details` | Own payout destination (bank/UPI), masked in response | Authenticated |
| `POST /api/mobile/partner/payouts` | Request payout from available balance only | Authenticated |
| `GET /api/mobile/partner/payouts` | Own payout requests, account details masked | Authenticated |
| `GET /api/admin/payouts?status=` | Admin payout queue, full account details | ADMIN only |
| `POST /api/admin/payouts/{id}/paid` | Mark payout paid (optional remark) | ADMIN only |
| `POST /api/admin/payouts/{id}/failed` | Mark payout failed (remark compulsory) | ADMIN only |
| `GET /api/mobile/referral` | Own referral code, limit, joined count, pending/available earnings, listing income separately | Authenticated |
| `POST /api/mobile/referral/apply-code` | Friend applies a referral code (sign-up / before first booking) | Authenticated |
| `POST /api/mobile/referral/coupon/validate` | Check a creator coupon (does not consume it) | Authenticated |
| `PUT /api/admin/referral/users/{userId}/settings` | Set referral limit / unlimited / creator flag / earning percent | ADMIN only |
| `POST/GET /api/admin/referral/coupons`, `POST /api/admin/referral/coupons/{id}/deactivate` | Create/list/deactivate creator coupons | ADMIN only |
| `PUT /api/admin/referral/properties/{propertyId}/listing-referrer` | Attach/clear a property's listing referrer (1% every booking) | ADMIN only |
| `POST /api/mobile/support/tickets` | Raise a support ticket `{mode, topic, message, bookingId?}`; topic `CANCELLATION` = customer mode + own CONFIRMED booking compulsory | Authenticated |
| `GET /api/mobile/support/tickets?mode=CUSTOMER\|PARTNER` | Own tickets for that mode only (lists separate even for same login) | Authenticated |
| `POST /api/mobile/support/tickets/{id}/reopen` | Own resolved ticket back to RECEIVED, resolver cleared | Authenticated |
| `GET /api/admin/support/tickets?status=&mode=` | Admin support queue with raiser name/phone | ADMIN/STAFF |
| `POST /api/admin/support/tickets/{id}/in-progress` | RECEIVED -> IN_PROGRESS | ADMIN/STAFF |
| `POST /api/admin/support/tickets/{id}/resolved` | -> RESOLVED, records resolving admin id + name | ADMIN/STAFF |
| `GET /api/admin/properties/waiting` | Waiting-for-approval queue (`PENDING_APPROVAL` listings) | ADMIN only |
| `POST /api/admin/properties/{id}/approve` | Approve waiting listing -> `ACTIVE` (website + app) | ADMIN only |
| `POST /api/admin/properties/{id}/reject` | Reject waiting listing -> `REJECTED`, data retained | ADMIN only |

## Admin (2026-12-24, corrected same day)

Nitin's decision: Admin changes go on the **official BookFarmVilla Admin
page (website frontend, Utkarsh)** only. The backend-hosted `/admin` page
built earlier that day was removed before deploy (controller, static
`admin.html`, and its security permit rule); it must not be deployed.
The waiting/approve/reject APIs above stay for the official frontend.
`ListingStatus` gained `PENDING_APPROVAL` and `REJECTED` (status column is
VARCHAR(20), no migration needed; existing ACTIVE/INACTIVE rows
unchanged). Partner add-property creates listings as `PENDING_APPROVAL`
so they land in Waiting Approval.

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
- Slice 4 (Refer & Earn): `V22__mobile_refer_and_earn.sql` adds five new
  tables - `referral_profiles` (one generated code per user, default limit
  5 referred people, default 2% earning; creators unlimited with an
  admin-set percent), `referral_joins` (one referrer per person, never
  self), `creator_coupons` (admin-created, creator name/mobile/code,
  default Rs 1000 discount, optional user limit, default 2% earning,
  active flag), `coupon_redemptions` (unique per coupon+customer and per
  booking) and `referral_earnings` (one row per booking+source:
  REFERRAL / CREATOR_COUPON / LISTING) - plus nullable
  `properties.listing_referrer_user_id` / `listing_referrer_phone`,
  attached by admin only. The existing website lead-referral table
  `referrals` is a different feature and is untouched. Earning base is
  the venue amount excluding GST and coupon/discount (venue = amount +
  discount - GST), so a creator coupon's discount, applied after GST,
  never reduces the base: venue Rs 10000 earns referrer/creator Rs 200 at
  2% and listing referrer Rs 100 at 1%. Referral earning is only on the
  referred friend's FIRST confirmed booking and never on one's own
  booking/code/coupon; applying a code after already booking, twice, or
  past the referrer's limit is blocked. Creator coupons are one use per
  customer with an optional cap on how many customers may redeem; own
  coupon blocked (by linked user or matching mobile). Listing referral
  pays 1% on EVERY booking of that property. Earnings stay pending until
  checkout/completion: `available_at` is modelled from check-out date at
  end time (default 11:00 AM IST) + 12 hours like Slice 3 (booking
  statuses are PENDING / CONFIRMED / CANCELLED / COMPLETED and there is
  no checkout action yet); a booking marked COMPLETED releases earnings
  immediately, cancelled bookings count towards no balance.
  `MobileReferralService.recordBookingEarning(booking)` is idempotent
  per (booking, source) and hooked into `BookingService.confirmPayment`
  and into admin booking update when status becomes COMPLETED (catches
  bookings confirmed by status edit). Available referral/creator/listing
  earnings join the Slice 3 payout balance in `PartnerMoneyService`
  (pending counts as locked), so the existing payout-details +
  payout-request flow withdraws them - no separate referral wallet; the
  referral summary's available amount is gross, before payout requests
  deduct. Not wired yet: the mobile booking request carries no coupon
  code, so coupon redemption (`MobileReferralService.redeemCoupon`) must
  be called from the booking flow once it accepts one - until then
  validate works but no redemption/creator earning is created from the
  app. A creator/listing referrer known only by mobile earns once a user
  with that number exists (resolved at booking time; a later
  recordBookingEarning call, e.g. on COMPLETED, picks it up).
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
- Slice 3 (money system): `V21__mobile_money_system.sql` adds three new
  tables only — `partner_earnings` (one row per booking, `booking_id`
  UNIQUE), `payout_details` (one row per user), `payout_requests`
  (account details snapshotted at request time). Money base is the venue
  amount excluding GST and coupon/discount: `bookings.amount` is stored as
  venue − discount + GST, so venue = amount + discount − GST. Split of the
  venue amount: 20% partner withdrawal share (opens 7 days before the
  check-in date at 2:00 PM IST), 10% company commission, 10% locked until
  checkout/completion + 12 hours. Booking has no checkout timestamp or
  partner check-out action yet, so `locked_opens_at` is modelled from
  `check_out_date` at `end_time` (default 11:00 AM IST) + 12 hours and
  availability is time-based; cancelled bookings' earnings count towards
  no balance. Balances are computed, never stored: available = unlocked
  earning parts − REQUESTED payouts − PAID payouts, so a FAILED payout
  (remark compulsory, enforced in service and DB check) returns its amount
  automatically. Payout creation locks the user row, so simultaneous
  requests cannot overdraw. Full account number/UPI appears only in the
  admin payout DTO (ADMIN role only, not STAFF); partner DTOs mask it.
  Earnings are created by `PartnerMoneyService.createForBooking(booking)`
  (idempotent per booking; no-op when the property has no assigned owner),
  hooked into the existing `BookingService.confirmPayment` — the point
  where the advance is verified. Bookings confirmed by directly editing
  status in admin update do not create an earning yet (backfill/manual
  call needed). Note: the split is 20/10/10 of the venue amount per the
  app rule and is not tied to `bookings.advance_amount` (advance is
  40% everywhere per Nitin's decision 2026-12-24:
  `ReservationService.ADVANCE_PERCENTAGE` changed 30 -> 40, so website
  quote/submit and mobile bookings, which delegate to it, all charge
  40% advance; existing bookings keep their stored advance amount).
  Refund/clawback after a partner has already withdrawn is not handled
  yet; it belongs with the cancellation/refund slice.
- Slice 5 (support tickets): `V23__mobile_support_tickets.sql` adds one
  new table only — `support_tickets` (user, `mode` CUSTOMER/PARTNER so
  the same login's customer and partner lists stay separate, topic,
  message, nullable booking link, status RECEIVED/IN_PROGRESS/RESOLVED,
  `resolved_at`, `resolved_by_user_id` + `resolved_by_name` snapshot,
  created/modified). Cancellation stays ticket-only: topic
  `CANCELLATION` requires CUSTOMER mode and the customer's own CONFIRMED
  booking id (`bookings.customer_user_id` = caller, status CONFIRMED);
  partner-mode cancellation, a missing booking, another customer's
  booking, or a non-confirmed booking are all rejected, and raising the
  ticket never cancels the booking — the team cancels from the existing
  admin booking flow. A booking linked to any other topic must also be
  the caller's own (customer mode) or on the partner's own property
  (partner mode). Admin queue is ADMIN/STAFF (like bookings); resolving
  records who resolved it, re-resolving is a no-op so the original
  resolver and deletion clock are kept, and the owner can reopen
  RESOLVED -> RECEIVED. Resolved tickets auto-delete 72 hours after
  `resolved_at`: `SupportTicketService.cleanupResolvedTickets()` does
  the delete, but the project has **no scheduler** (no
  `@EnableScheduling` anywhere), so nothing calls it automatically yet —
  wire it to an hourly `@Scheduled` job when scheduling is added; until
  then resolved tickets remain until it is run. Open tickets are never
  auto-deleted.

### Migrations added by this branch (Flyway, additive only)

| Version | File | Change |
|---|---|---|
| V19 | `V19__mobile_booking_customer_link.sql` | Nullable `bookings.customer_user_id` -> `users(id)` + index (Slice 1) |
| V20 | `V20__mobile_property_owner_link.sql` | Nullable `properties.owner_user_id` -> `users(id)` + index (Slice 2) |
| V21 | `V21__mobile_money_system.sql` | New tables `partner_earnings`, `payout_details`, `payout_requests` (Slice 3) |
| V22 | `V22__mobile_refer_and_earn.sql` | New tables `referral_profiles`, `referral_joins`, `creator_coupons`, `coupon_redemptions`, `referral_earnings`; nullable `properties.listing_referrer_user_id`/`listing_referrer_phone` (Slice 4) |
| V23 | `V23__mobile_support_tickets.sql` | New table `support_tickets` (Slice 5) |

OTP auth (first commit) needed no migration. Hibernate stays
`ddl-auto: validate`, so every entity matches its migration exactly.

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

## What remains (later work, not in Slices 1-5)

All five mobile slices are now committed on this branch: OTP auth,
customer bookings, Partner Mode reads, partner money/payouts,
Refer & Earn + creator coupons + listing 1%, and support tickets.
Still to do before/at launch:

1. **FCM push notifications** - no FCM token storage or sender yet
   (needs a small token table/column per user + Firebase send code;
   booking-confirmed, partner new-booking, ticket-status pushes).
2. **Real WhatsApp OTP** - demo code + in-memory challenges today
   (see OTP section above); Meta Cloud API send, random code, remove
   demo code, shared challenge storage if multi-instance.
3. **Razorpay** - payment gateway order/webhook + refund automation,
   last stage (advance payment is still the website/manual flow).
4. **DOB column** - date of birth is validated 18+ at OTP sign-up when
   supplied but not persisted; needs one nullable column migration on
   `users`.
5. **Advance % - resolved 2026-12-24** - Nitin decided 40% advance
   everywhere (20% partner withdrawal + 10% company + 10% locked of
   venue amount). `ReservationService.ADVANCE_PERCENTAGE` changed
   30 -> 40; website quote/submit and mobile bookings (which delegate
   to ReservationService) now charge 40%. No API shape change;
   existing bookings keep their stored advance amount.
6. **Coupon in the mobile booking request** - `MobileBookingRequest`
   carries no coupon code, so creator-coupon redemption
   (`MobileReferralService.redeemCoupon`) is not yet called from app
   booking creation; validate works, redemption/creator earning from
   the app does not. Also: referral code field in OTP sign-up
   (apply-code endpoint covers it meanwhile).
7. **Admin owner assignment** - no API/UI yet to set
   `properties.owner_user_id` (Partner Mode) or backfill
   `bookings.customer_user_id`; both are manual DB updates by the team
   until an admin assignment endpoint is added. (Listing-referrer
   assignment does have an admin endpoint, Slice 4.)
8. Smaller leftovers: partner add/edit property + check-in/check-out
   actions (locked-earnings unlock is time-modelled until then),
   earning backfill for bookings confirmed outside
   `BookingService.confirmPayment`, refund/clawback when a booking is
   cancelled after partner withdrawal, and scheduling
   `SupportTicketService.cleanupResolvedTickets()` (no
   `@EnableScheduling` in the project yet, so the 72-hour resolved
   ticket auto-delete does not run on its own).

## Rules kept

- No existing API, table, column, or response shape changed.
- Config in existing `application.yml`, placeholders only, no secrets committed.
- Work stays on `feature/mobile-app-backend`; merge to master only after review.

## Update 2026-12-24 evening — Partner add/edit property

- `POST /api/mobile/partner/properties` (JWT): partner submits from
  Partner Mode; saved `PENDING_APPROVAL` (Waiting for Approval on the
  official Admin page), `owner_user_id` = logged-in partner, public
  title = next auto code for the type (Farmhouse/Villa/HH/Wedding Lawn
  + number), original name in `original_property_name` (admin-only).
  Reuses `PropertyService.create`; no schema change.
- `PUT /api/mobile/partner/properties/{id}`: own property only (other
  partner's = 404); code kept, status kept, REJECTED edit resubmits to
  Waiting for Approval.
- `POST /api/mobile/partner/uploads/signature?resourceType=image|video`:
  signed Cloudinary upload for partner photos (folder
  `partner-properties/...`), reusing `CloudinaryUploadService`.
- App: `appbackend295/ApiClient.kt` wires Partner Mode submit (photos
  uploaded first, then property with imageUrls; photo failure still
  submits without photos) and edit. Earlier app stub sent nothing, so
  submissions never reached Admin.
- Tests added to `MobilePartnerServiceTest` (waiting status + auto code
  + owner; other partner edit = not found). NOT run — Maven Central
  blocked on assistant VM; server `mvn test` still owed.
- Needs: Nitin push bundle, Sachin deploy, then Partner Mode submit ->
  Admin Waiting for Approval -> Approve -> live on website + app.

## Update 2026-12-24 night — Push notifications (FCM)

- New table `device_tokens` (V24): one row per device FCM token, unique
  token, belongs to one user; re-registering after another login moves it.
- `POST /api/mobile/notifications/token` (JWT): app registers its FCM
  token after login (`appbackend299/ApiClient.kt`; MainActivity already
  fetched/stored the token, the old `sendFcmToken` stub now sends it, and
  OTP verify re-registers the saved token).
- `PushNotificationService`: FCM HTTP v1 with the existing app channel
  `bookfarmvilla_alerts_v2`, HIGH priority, data payload with `type` +
  id. No new dependency (JDK RS256 JWT -> OAuth2 -> FCM v1). Dead tokens
  (404/UNREGISTERED) are deleted.
- Events: booking confirmed (admin `confirmPayment`, first time only) ->
  customer "Booking confirmed" + property owner "New booking received";
  mobile booking created -> property owner "New booking received";
  support ticket In Progress / Resolved -> ticket owner; payout Paid /
  Failed (with remark) -> partner.
- Config: `FIREBASE_SERVICE_ACCOUNT_JSON` server env var only
  (`app.notifications.firebase-service-account-json` placeholder in
  application.yml). Empty = sending is a safe no-op with a warning log;
  booking/ticket/payout flows are unaffected. The JSON value must never
  be committed or sent in chat.
- Tests: `PushNotificationServiceTest` (register, token moves user,
  unknown user rejected, no-config no-op); existing service tests updated
  with the new constructor dependency. NOT run — Maven Central blocked
  on assistant VM; server `mvn test` still owed.
- Needs: Sachin set `FIREBASE_SERVICE_ACCOUNT_JSON` on the server (from
  Firebase console > Project settings > Service accounts, same project
  as the app's google-services.json) + deploy latest
  `feature/mobile-app-backend`; Nitin paste `appbackend299/ApiClient.kt`,
  login once (token registers), then test booking/ticket/payout pushes.

## Update 2026-12-24 night — BFV Listing Partner backend

- Listing partner account = existing `users` row with new role
  `LISTING_PARTNER` (mobile in existing `phone` column). New Flyway
  `V25__listing_partner_app.sql`: `users.account_closed` (default false),
  nullable property columns (`area`, `weekend_price`, `min_guests`,
  `extra_guest_price`, `bedrooms`, `contact_name`, `owner_name`,
  `price_per_plate`), support-ticket mode check now allows `LISTING`.
  Nothing existing renamed/deleted; website flows unchanged.
- Admin (existing ADMIN-only pattern, official Admin page frontend):
  `POST/GET /api/admin/listing-partners`,
  `POST /api/admin/listing-partners/{id}/reset-password|close|activate`.
  List/response never includes the password. Closed account cannot log
  in by password (`POST /api/auth/login`) or OTP until activated.
- `POST /api/auth/login` (and OTP verify) response now also includes
  `mobile` alongside the existing fields incl. `role`.
- Listing partner app (JWT role `LISTING_PARTNER`):
  `POST /api/mobile/listing-partner/properties` -> `PENDING_APPROVAL`
  (Waiting for Approval), team code title auto-assigned, owner
  found/created by owner mobile (separate from submitter; placeholder
  account the owner claims via OTP on that number), venue contact
  stored (`contact_name` + existing `contact_phone`), submitter
  auto-attached as listing referrer (existing V22 fields/mechanism, so
  the 1% earning recording is unchanged). `pricePerPlate` defaults to
  true for `WEDDING_LAWN` when not sent.
  `GET /api/mobile/listing-partner/properties` = own listed properties
  only. `GET /api/mobile/listing-partner/booking-history` = bookings on
  own listed properties with venue amount, 1% earning and `available`
  (recorded earning row when present, else same venue/availability
  logic as `MobileReferralService`; cancelled = earning 0, never
  available).
- Support: `POST/GET /api/mobile/support/tickets?mode=LISTING` works as
  its own separate list; a linked booking must be on a property the
  listing partner listed. Cancellation tickets stay CUSTOMER-only.
- Tests: new `ListingPartnerServiceTest` (create/duplicate mobile,
  close/activate, submit waiting + owner create/reuse + referrer attach,
  closed cannot submit, booking-history 1%/availability), closed-login
  test in `AuthServiceTest`, LISTING-mode test in
  `SupportTicketServiceTest`. NOT run — no Java/Maven on assistant VM;
  server `mvn test` still owed before deploy.
