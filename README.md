# QuantScapers

**Flip smarter. Pay nothing.** Live GE prices, tools, indices and alerts, free for every player.

In RuneLite, check market breadth and sector rotation, compare prices in the
heatmap, and research trades with Scanner and Watchlist. Open **Web Indices**
for gear and supply baskets on QuantScapers.com.

| Market overview | Scanner | Watchlist |
| --- | --- | --- |
| ![Market overview](screenshots/overview.png) | ![Scanner](screenshots/scanner.png) | ![Watchlist](screenshots/watchlist.png) |

## What you can do

- **Get a market briefing.** Overview opens with market direction, quote
  freshness, and a grid of market tools. Open **Market Details** for filters,
  movers, recent momentum, and trade candidates.
- **See how the week is shaping up.** **This Week** shows the seven-day median
  price move and how many items rose, fell, or stayed flat using the website's
  market filters.
- **Compare market sectors.** **Sector Rotation** groups sectors by relative
  strength and momentum against the Liquid 200. Select a quadrant to see sector
  scores and coverage. Open **View item moves** for the three biggest absolute
  seven-day price moves in a basket and to inspect those items. **Web Indices**
  opens the site's gear and supply baskets.
- **Check any GE item.** Open **Find an item** from Overview to search the Wiki
  item catalog, check the latest instant-buy and instant-sell quotes and their
  age, and track the item.
- **Browse the Heatmap.** Open **Overview → Market Heatmap** to compare 24-hour
  or 7-day moves for Grand Exchange gear and sets. Select a tile to see its
  price and data quality. Open an individual item in Scanner to inspect or
  track it with your current filters and search preserved.
- **Find a flip.** Scanner ranks items by profit, ROI, budget, fill time,
  volume, and price freshness. Each result explains why it looks worth buying
  or why you may want to avoid it.
- **Check alch opportunities.** Alch View ranks items by profit, ROI, or GP per
  hour using the same price snapshot.
- **Look into an item.** Search by name, open its price details and trade
  ticket, or request an hourly price-history audit.
- **Save items for later.** Your local Watchlist holds up to 25 items and shows
  how their prices and margins have changed since you saved them. Set a
  buy-at-or-below or sell-at-or-above GP target to see how far the current
  quote is from it. Items with targets are kept while the target is active.
- **Jump to the website.** The `QUANTSCAPERS.COM` menu opens our market pages
  and gear indices. Updates are posted at
  [@Quantscapers on X](https://x.com/Quantscapers).

## How it works

QuantScapers does not place trades. It gives you the numbers and leaves the
decision to you.

- Trade tickets show what to buy, what to sell for, how many to trade, and the
  expected profit after tax. A walk-away timer helps keep old ideas from
  hanging around too long.
- Stale prices, unusually wide spreads, and cooling momentum are called out
  before you act.
- When you request an audit, QuantScapers checks the item's hourly price
  history to see how often the target sell price was reached and how steady
  the margin has been over the past week.
- Notifications are optional. You can use them for flips, alch opportunities,
  or both. Setting a price target enables its own alert. After the first fresh
  quote sets a baseline, an alert uses your chosen notification channel when
  a fresh instant-buy or instant-sell quote crosses the target. Alerts use the
  existing refresh while the QuantScapers panel is open.

## Data source and privacy

QuantScapers uses the [OSRS Wiki Real-time Prices API](https://prices.runescape.wiki/osrs/).

- Wiki market data is off by default. No Wiki request is made until you
  explicitly enable it in the plugin settings.
- While the panel is visible, the latest-price snapshot refreshes at most once
  per 60 seconds. All polling stops when the panel is closed.
- Switching the main tabs, searching, opening the personal Watchlist, and
  using the market overview do not create extra Wiki price requests.
- Five-minute and 24-hour statistics are cached for five minutes, and the item
  mapping is cached for 24 hours. Transient API failures trigger capped
  exponential backoff.
- Price history audits run only when you request one and are capped at ten
  calls per ten minutes.
- Every request includes a fixed descriptive User-Agent linking to the public
  GitHub issue tracker; no personal email is requested. The Wiki API receives
  your IP address as normal HTTP metadata.

QuantScapers sends no RuneScape account data, credentials, GE offers,
telemetry, or cloud sync data.

Heatmap data has its own setting, also off by default. With it enabled,
the plugin downloads the selected window from the public
[QuantScapers Heatmap export](https://quantscapers.com/market/heatmap.csv).
The request goes to quantscapers.com, which receives your IP address as normal
HTTP metadata. Opening Heatmap, switching its window, or using Refresh can load
a snapshot; each window is cached in memory for five minutes. Searching uses the
loaded snapshot. Heatmap makes no background requests or additional Wiki calls.
The full treemap remains on the [website](https://quantscapers.com/market/heatmap).

**Enable Market Intelligence data** is a separate opt-in for This Week and
Sector Rotation. These views request public snapshots from api.quantscapers.com,
which receives your IP address as normal HTTP metadata. Each view loads on
demand, caches its snapshot for one hour, and makes no background requests.
Sector item moves reuse the This Week snapshot and load it when requested.

## No Grand Exchange automation

QuantScapers never reads, writes, places, edits, or cancels Grand Exchange
offers. It does not perform actions for you. Any ticket values are guidance
for you to enter yourself; copy actions use your clipboard only.

## License

BSD 2-Clause. Copyright © 2026 Tim to Slay. See [LICENSE](LICENSE).
