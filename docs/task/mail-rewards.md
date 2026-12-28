# Mail Rewards

A reward bubble can bob over the lower-left of the mail icon. The mail icon
template keeps only the icon's right side, which stays visible, so both the
match and the tap avoid that bubble.

A failed open saves one snapshot under `mailrewards` and retries in 10 minutes.
An event choice dialog can dim the map while the mail icon still matches; the
tap then does not open mail. Known event dialogs are caught by navigation
before the task starts (see `event-dialogs.md`).
