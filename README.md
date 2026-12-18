# DUEL TRADE

DUEL TRADE is a standalone Android app for virtual trading practice with a friend. It records simulated win/loss results and shared challenge standings. It does not connect to brokers, place orders, or handle real money.

## Features

- Create a private challenge or join one using an invite code.
- Set a virtual starting balance from $5 to $500 and choose a display name.
- Record a market symbol and a positive simulated win/loss amount.
- View the shared trade history and leaderboard, including balance, net P/L, wins, losses, and win rate.
- Review daily, weekly, monthly, and yearly performance, lifetime best/worst trades, and a yearly recap.
- Synchronize room-member and trade changes with Supabase Realtime; fall back to polling while Realtime is disconnected.
- Store Supabase refresh tokens encrypted with AES-GCM using an Android Keystore key.
- Use a dark navy interface with mint and gold accents.

Offline trade queuing is not implemented. A failed request is shown in the app and must be retried by the user. Trade idempotency is also pending approval of a database migration; until that migration is applied, a repeated trade submission is not protected by a server-side client UUID.

## Supabase setup

The app is configured for the Supabase project at `https://tkgnewlczzegdkyidroh.supabase.co` and uses only its publishable key. Never put a `service_role` key in this app or any client application.

The app currently uses Supabase anonymous authentication. Enable **Allow anonymous sign-ins** in **Authentication → Providers**. Each installation gets its own anonymous user, so two friends on separate phones have separate identities. Refresh tokens are encrypted on-device. Clearing app data or reinstalling removes the local session; anonymous identities cannot be recovered through this app.

The project must also have:

- The `duel_members` and `duel_trades` tables in the `supabase_realtime` publication.
- The existing `create_duel_room(p_display_name, p_starting_balance)` and `join_duel_room(p_invite_code, p_display_name, p_starting_balance)` RPCs, returning `room_id` and `invite_code`.
- Row-level security policies that limit room reads to members, and ensure a trade's `user_id` equals `auth.uid()` for inserts and updates.
- Server-side checks in the room RPCs for a two-player maximum and duplicate membership.

This repository contains no Supabase schema or migration history, and this session could not connect to the configured project to inspect its policies or RPC bodies. The app calls the listed RPC contracts and supplies the signed-in user ID for trade inserts, but client code cannot enforce database authorization. Verify the project's live RLS policies and function bodies before relying on the challenge's access controls. Realtime delivery also depends on the listed tables remaining in the publication and the user's RLS access.

## Build

Requirements: JDK 17, Gradle 8.9, Android SDK platform 35, and Android build-tools 35.0.0.

```sh
gradle assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions uses the hosted runner's Android SDK (platform 35 and build-tools 35.0.0) and Gradle 8.9 to build the debug APK on pushes to `main` and on manual workflow dispatch. When the workflow is allowed to run, the APK is uploaded as the `duel-trade-apk` artifact.

## Database migration awaiting approval

Server-side duplicate trade protection requires a nullable UUID column and a partial unique index. Existing trade records would remain intact because the new column is nullable and only non-null UUIDs are indexed. The exact proposed SQL is:

```sql
alter table public.duel_trades
  add column if not exists client_trade_id uuid;

create unique index if not exists duel_trades_user_client_trade_id_uidx
  on public.duel_trades (user_id, client_trade_id)
  where client_trade_id is not null;
```

Do not apply this migration until it has been approved. The app must then generate and persist a UUID per submission and send it as `client_trade_id`; a unique-index conflict will prevent duplicate rows even if the client retries.
