# Bank

The deposit dialog opens at the minimum gem amount. The circular arrow with
the bar is Max and fills the configured cap. Frostguard taps that control,
then drags the slider to the right end, and confirms the deposit.

The 1-day deposit is locked on some accounts and shows an orange Unlock button
where Deposit would be. Unlock leads to a purchase offer, so Frostguard never
taps it. When that button is confirmed by its orange fill and label, Frostguard
uses the 7-day deposit instead and schedules the next check for 7 days later.

Any other missing Deposit button gets one more look after a second, because
the page can still be settling after a withdrawal, and then the short retry.
