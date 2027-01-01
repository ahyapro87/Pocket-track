# PocketTrack v0.2.0

Automatic notification capture is implemented with Android NotificationListenerService. After installing the APK, manually open Android Settings > Notifications > Device & app notifications (wording varies) > Notification access, then enable PocketTrack.

It reads notifications locally and attempts to save supported payment messages containing an Rp/IDR amount and transaction wording. Initial package heuristics cover BCA, GoPay/Gojek, ShopeePay, blu by BCA and Bank Saqu. QRIS can be detected when the bank app posts a matching notification. Parsing depends on each app's exact notification text; unclear messages are ignored. Verify the first captured transactions.

The listener does not access bank accounts, PINs or passwords.