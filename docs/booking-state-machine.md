# Booking state machine

| Stage | Guard | State change |
|---|---|---|
| Request on-request offer | Authenticated owner, valid trip inputs | Quote becomes REQUESTED |
| Issue offer | Authorised operations user, supplier reference, future dates | REQUESTED → OFFERED or REJECTED |
| Accept | Owner, valid expiry | OFFERED → ACCEPTED |
| Reserve | Current quote and policy versions, matching traveller count, available capacity for instant inventory | Quote becomes BOOKED, booking PENDING_PAYMENT |
| Deposit or full payment | Valid signature, exact order/amount/currency, current hold, supplier confirmed | CONFIRMED and PARTIALLY_PAID or PAID |
| Balance | Confirmed booking and due balance milestone | CONFIRMED and PAID |
| Hold expiry | Row lock with expired PENDING_PAYMENT booking | EXPIRED with stock released |
| Late or competing payment | Verified capture outside its valid booking state | Payment REVIEW event, booking unchanged |
| Approve cancellation | Operations access, submitted cancellation request | CANCELLED, release stock; captured payments enter refunds workflow |
| Refund | Finance access and verified demo capture with sufficient refundable balance | PARTIALLY_REFUNDED or REFUNDED |

Bookings carry the exact quote snapshot and policy version. Offer and payment transitions are server-owned. All stock writes traverse dated resources in date order. The event ID and payload hash deduplicate provider events. The booking lock serializes payment events, expiry and cancellation. Checkout redirects display the current server state.
