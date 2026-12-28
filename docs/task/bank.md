# Bank

The 1-day deposit is locked on some accounts and shows an orange Unlock button
where Deposit would be. Unlock leads to a purchase offer, so Frostguard never
taps it. When that button is confirmed by its orange fill and label, Frostguard
uses the 7-day deposit instead and schedules the next check for 7 days later.

Any other missing Deposit button gets one more look after a second, because
the page can still be settling after a withdrawal, and then the short retry.
