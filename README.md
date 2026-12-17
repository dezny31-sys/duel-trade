# DUEL TRADE
Android virtual trading journal and two-player challenge tracker.

- Adjustable virtual starting balance for each player ($5–$500).
- Log closed-trade wins/losses and market symbol.
- Automatically calculates balance and leaderboard.
- Day, week, month and year recaps, net P/L, win rate, best and toughest trade.
- Offline local storage.

**Sync status:** This initial MVP stores entries on each phone. Cross-device live rankings are not implemented yet; a shared backend and join-code flow are the next milestone. This app does not connect to brokers, execute trades, or handle money.

GitHub Actions builds a debug APK on each push. Open Actions → Build Android APK → latest successful run → Artifacts → duel-trade-apk.
