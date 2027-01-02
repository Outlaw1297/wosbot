# VIP

Daily VIP chest and point rewards are claimed from the VIP page. Monthly
renew reads the remaining timer on that page, including day-and-clock values
such as `114d 15:03:30`. A stored next-buy time is not trusted by itself:
program templates previously copied one timestamp onto every profile, so
accounts skipped renew until that shared date.

Renew starts when Activate is visible or remaining VIP time is one day or
less. The timer opens Obtain more, which sells 24h, 7d, and 30d VIP Time.
The 24h Buy & Use sits near y=526; tapping that row buys one day. Frostguard
taps the lowest orange Buy & Use, about `(579, 809)` on 2027-01-01, and
accepts the purchase only when the remaining timer grows by about 30 days.
An unconfirmed buy retries later and does not record a new expiration.
