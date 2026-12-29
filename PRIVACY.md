# Privacy policy

SpatialSpec Copilot 1.2, an app for PICO headsets. Developer: Yann Abadie, France. Last updated: 28 December 2026.

**In short:** the app works without a network and without an account. Nothing leaves the headset unless you turn the AI on, and it is off by default. The AI is Google's Gemini. With it on, each sentence you send goes with the sizes of the parts and the size of your table. No picture, no sound and no map of your room is ever sent. Version 1.0 has no network permission at all.

## What the app reads, and why

| What it reads | Why |
|---|---|
| The surfaces of your room (shape, place, and a label such as "table"), once you press `Allow` in the PICO OS window | To find a table, seat the model on it, draw its outline and check that it fits |
| The position and direction of your head | To know how far the table is, place the panels around you and show `↓ Look down at your table` |
| Your presses, drags and pointing on the model and the buttons, as PICO OS reports them | To select a part, move it or press a button |
| The sentence you choose or type | To prepare a plan, on the headset or with the AI |

The app does not use the camera, the microphone, your location or your contacts, and starts no hand, eye or body tracking of its own. It asks for two permissions: `SPATIAL_DATA` for the surfaces of your room, and `INTERNET` for Gemini only. We added no advertising and no usage statistics.

## What leaves the headset when the AI is on

You turn it on with `Turn on`, under a text that says what will be sent. That press sends one check that the service is available, without content. After that, only a press on a sentence or on `Ask the AI` sends something, to get a proposal that the app then checks on the headset. With `Engineer's tools` on, `What will be sent` shows it beforehand, word for word:

| Field | What it holds |
|---|---|
| `sentence` | The sentence you chose or typed, up to 200 characters |
| `table_mm` | The width and depth of the table under the model, or nothing |
| `design_level` | How much the AI may change: 1, the bracket only, or 2, the design. The card asks for 2; the engineer's tools let you choose |
| `parts`, `rules` | The five parts of the original assembly (name, position, size) and its two clearance rules: the same for everyone |
| `schema` | The version of this format |

The request also carries the name and version of the app, your judge code if you saved one and, like any connection, your IP address. It carries no name and no device identifier.

## Where it goes

1. **Our server**, a relay on Google Cloud Run in the United States (`us-central1`). Its source is in [`relay/`](relay/). It checks the request, applies its limits and passes it on without your IP address or your judge code.
2. **Google's Gemini**, the `gemini-4-neon` model on Google Cloud. Google may process the request in [any Google Cloud location](https://docs.cloud.google.com/gemini/platform/resources/data-residency) in the world.

Nobody else receives it.

## What is kept, and for how long

| Where | What | How long |
|---|---|---|
| Your headset | Whether the AI is on, and your judge code | Until you turn the AI off, clear the code or uninstall the app |
| Your headset | The last sign-off file you exported: up to six sentences of the session, what you asked for and what it changed, the plans and their checks, and the table: its size, its height, the identifier that PICO OS gives it, the place of the model on it, how many tables were found, and how far it was from you if it was too far. Never the position of your head | Until you restart the app and export again, or uninstall the app |
| Your headset, system log | Technical lines that only developer tools can read: head position, size and place of the table, your actions and their results. Never a sentence you typed | Until newer lines replace them |
| Our relay, in memory | Your sentence and the answer | While the request runs |
| Our relay, in memory | A scrambled form of your IP address (a keyed hash) and the times of your requests, to limit abuse | Until the relay stops, which it does when nobody uses it |
| Our relay, log on Google Cloud (location `global`: Google chooses the country) | One line per request: time, a random number, type of access (public, judge or team), result, duration, cost and size in tokens, change level, number of characters of your sentence, model and software versions. Never your sentence, the answer, your IP address or your judge code | 30 days |
| Our relay, budget file (`ledger-v1.json`, on Google Cloud in `us-central1`) | How many requests passed the limits and what they cost, by type of access. While a request runs: its random number, its type of access, its time and the cost set aside for it. Never your sentence, the answer, your IP address or your judge code | The totals, until we delete the file. The count of the day, until the first request of another day that passes the limits. The random number, until the answer; if none comes, until the first request that passes the limits more than 2 minutes later. Google Cloud keeps the replaced copies of the file for 7 days |
| Google | The request and the answer, in a [cache](https://docs.cloud.google.com/gemini/platform/resources/zero-data-retention) that makes answers faster and to [check for abuse](https://docs.cloud.google.com/gemini/platform/models/safety/abuse-monitoring) | Up to 24 hours in the cache and up to 30 days for the checks. If its filters flag a request, people at Google may read it |

Cloud Run's own request log, which would contain your IP address, is not stored. Google does not use this data to train its models without permission.

## On what basis, and outside Europe

- **Your agreement**, for the requests to Gemini. You give it with `Turn on` and take it back with `Turn off the AI`, one press each.
- **Our legitimate interest in preventing abuse**, for the limits, the log and the budget file of the relay.
- **Outside Europe:** the relay is in the United States, and Google may process a request in other countries. For such transfers the [terms of Google Cloud](https://cloud.google.com/terms/data-processing-addendum) (Appendix 3, section 4.1) provide for the standard contractual clauses of the European Commission, or another recognized means.

## Your choices and your rights

- **Leave the AI off.** Everything else works.
- **Turn it off at any moment, in one press.** `Turn off the AI` stands under the sentences that you can send, and on the first line of its card among the engineer's tools. The app cancels a request on its way and starts no other one. If our server has already received it, it may still reach Google; the durations above then apply.
- **Take back the access to your room** in the settings of the headset. The model then floats without a table.
- **Delete what is on the headset** by uninstalling the app.
- **Ask a question, or ask to see, correct or delete data about you:** open an [issue](https://github.com/yannabadie/spatialspec-copilot/issues). Issues are public, so do not put personal data in them. Our log holds neither your name nor your address: only the time of a request can help us find its line.
- **Complain to a data protection authority**, in France the [CNIL](https://www.cnil.fr/en).

Do not type personal or confidential information. Gemini is for users aged 18 and over. Changes to this page can be read in its [history](https://github.com/yannabadie/spatialspec-copilot/commits/main/PRIVACY.md).
