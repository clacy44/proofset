# Delivery webhook

An optional webhook posts the approved creatives of an export to an automation service. It is off until a person sets an address and a key in Settings. While it is off, the app calls nothing but the providers.

## What it is for

- An export is a ZIP on one person's disk, and the people who need the creatives are elsewhere: a team that wants the pictures in a digital asset manager and a line in a work tracker.
- Make is the automation service this was built and tried against; Adobe Workfront Fusion is the comparable product in Adobe's own stack. A scenario receives a call, uploads each picture to an asset store and writes a row in a work tracker.
- Proofset's part is the first half. After a person exports, it posts each approved creative, then one summary, to the scenario, with the same JSON that a script beside the app sent in the first demo.
- What the scenario does with them is the scenario's work. Proofset reads nothing from it but a receipt.
- If that script is still running, stop it before the first delivery from the app: the two keep separate records, so running both files each creative twice.

## Turning it on

- **Settings**, then the **Delivery webhook** section (`studio-web/src/settings/DeliverySection.tsx`): two password fields, the address and the key (sent in the header `x-make-apikey`), and **Save**.
- Once set, the section says "On: delivers to" and the host, and offers **Send a test**, **Replace** and **Remove**.
- Use a long random key; the section says so under the key field. The app removes every piece of 8 characters or more of a key, and of the secret path of the address, from its own messages and refuses briefs and translations that hold one, so a key or path made of ordinary words would make it cut those words out of its own sentences.
- The address and the key are two lines, `DELIVERY_WEBHOOK_URL` and `DELIVERY_WEBHOOK_KEY`, in the same `.env` as the provider keys, written in one change or not at all (`src/main/kotlin/studio/keys/KeyFile.kt` : `writeAll`). They are read from that file only, never from the environment (`src/main/kotlin/studio/delivery/WebhookSettings.kt` : `WebhookSettings`).
- A save is refused with a fixed sentence that quotes nothing when the address:
  - is not https (plain http is allowed to 127.0.0.1 only, for tests);
  - has a user name, a query, a fragment or a percent sign;
  - is not written exactly as it parses, holds another address in its path, or has fewer than 16 characters of path;
  - or when the key is not 8 to 512 printable characters without a quote, or looks like an address (`src/main/kotlin/studio/delivery/WebhookSettings.kt` : `webhookProblem`).
- The key, and the path of the address without its first slash, are held as provider keys are, so every answer, event and error is cleaned of them (`src/main/kotlin/studio/keys/KeyStore.kt` : `hold`).
- The page is told the host and nothing else: no path, no key, no length (`src/main/kotlin/studio/delivery/model/DeliveryApi.kt` : `DeliverySettingsView`).
- The settings routes sit behind the same guard as the key routes (`src/main/kotlin/studio/keys/routes/KeyRoutes.kt` : `KeyRouteGuard`).
- **Send a test** posts one summary for a campaign called "proofset-test" with no creatives, waits 30 seconds, tries once and says what came of it in one sentence for the Settings screen. It files nothing.

## What leaves the machine, and when

Two bodies leave, and their shapes are frozen because the scenario was built on them (`src/main/kotlin/studio/delivery/DeliveryWire.kt` : `CreativeExported`, `ExportFinished`).

| Body | Fields |
|---|---|
| A creative (15) | event, campaignId, exportId, key, file, approved, worst, revision, bytes, mime, product, size, language, review and imageBase64, which is the picture |
| The summary (7) | event, campaignId, exportId, format, sent, held and skipped |

- Both are built from the export's own record, never from `manifest.json`, so no hero provenance, brand-kit id, review finding or provider key can reach them. The reasons in the summary's skipped list pass through the same redaction first.
- Each post goes to the saved address with the header `x-make-apikey` and nothing else of ours (`src/main/kotlin/studio/delivery/WebhookCall.kt` : `WEBHOOK_KEY_HEADER`, `post`).

A delivery starts in three ways, and no other:

1. **After an export** that finishes and was not cancelled, while a webhook is set. The export's job calls a hook once its record is written (`src/main/kotlin/studio/export/Exporter.kt` : `startDelivery`; `src/main/kotlin/studio/StudioConfig.kt` : `StudioHooks`), which queues the delivery as a job of its own with progress and Cancel (`src/main/kotlin/studio/delivery/Delivery.kt` : `afterExport`).
   - The job is live before the export is marked finished.
   - If it cannot start (the job queue is full, say), the export job gets a warning, "The delivery was not started: ... Choose Deliver on this export.", and the export is not changed. With no webhook, or nothing to deliver, nothing is said.
2. **Deliver or Retry** on an export, new or old. The delivery line on the export screen has the button, shows the progress and asks first before a Retry (`studio-web/src/export/DeliveryLine.tsx`). The route is `src/main/kotlin/studio/delivery/routes/DeliveryRoutes.kt` : `deliveryRoutes`.
3. **Send a test**.

It never starts when the app starts, on a timer, when something is approved, after a restart or in answer to anything the webhook says. A queued delivery reads the webhook when it starts, so removing the webhook stops it; a running one keeps the address and key it started with until it ends or is cancelled.

## The five rules

| Rule | Where it lives |
|---|---|
| 1. The app calls out only after a person has exported, chosen Deliver or Retry on an export, or chosen Send a test. | `src/main/kotlin/studio/export/Exporter.kt` : `startDelivery`; `src/main/kotlin/studio/delivery/Delivery.kt` : `afterExport`, `start` |
| 2. It sends only what the export recorded as approved and what is still approved, and asks again before each post. | `src/main/kotlin/studio/delivery/Delivery.kt` : `heldReason`, `deliver` |
| 3. A creative counts as delivered only on a receipt. | `src/main/kotlin/studio/delivery/WebhookCall.kt` : `post`; `src/main/kotlin/studio/delivery/PostKind.kt` : `PostKind` |
| 4. Each creative's answer is recorded before the next creative is posted. | `src/main/kotlin/studio/delivery/Delivery.kt` : `deliver`, `readLedger` |
| 5. Nothing that may already have been filed is sent again unless a person confirms, and the server enforces it. | `src/main/kotlin/studio/delivery/Delivery.kt` : `start`; `src/main/kotlin/studio/delivery/PostKind.kt` : `PostKind` |

**Rule 2.**
- A creative may be sent when the export recorded it as approved (decided when the export was made, by the one rule of the seal), its review found nothing blocking, and the approval on record now is for the revision that was exported.
- The third test compares a revision number by itself, which nothing else in the app does. It is allowed here only because it can hold a creative back and never lets one through.
- A later brand-kit save does not hold an export that was drawn with the approved kit.
- The rule is applied when the job starts and again before each post, with the approvals read afresh. An approval removed or moved to a newer revision while a delivery runs stops that creative's post: nothing is written for it, an event says it was held back and why, and it counts as held in the summary.
- The delivery only reads approvals and never writes one. An export with nothing that may be sent sends nothing, the summary included.

**Rule 3.**
- A receipt is a 200 answer whose JSON has the right field: for a creative `driveFileId`, a string that is not blank and not "null", "undefined" or "false"; for the summary and for the test `ok`, the JSON value true. Any other 2xx is not a receipt.
- The receipt is stored only when it is 1 to 128 of letters, digits and `._:-`, and the redaction of held values leaves it unchanged. Otherwise the creative is still delivered and no receipt is stored.
- The summary goes once, and only after every creative that may still be sent has its receipt.

**Rule 4.**
- The record is `delivery.json`, beside `export.json` in the export's folder, written with the same atomic replace as every stored file.
- For each creative and for the summary it holds sending, delivered, failed or not confirmed, the host, the time, the receipt and the studio's own sentence. It never holds the address, the key or a word of a reply.
- "Sending" is written before the post, and the final answer after it, before the next creative. The tries for one creative are not recorded one by one. A receipt in hand is written even when the delivery is being cancelled.
- If the record cannot be saved, the delivery stops and says so; when a receipt was already in hand, the sentence names that creative as delivered without a record.
- A cancel, a crash or a restart leaves "sending", which is read as not confirmed.
- A record that names another export, or cannot be read, is refused with 409 `delivery_record_unreadable`.
- The record belongs to one export, so the same creative exported twice is delivered once for each export.

**Rule 5.**
- When the ledger holds a creative or the summary that is not confirmed, or was being sent when things stopped, a POST without a body is refused with 409 `confirm_needed` and the counts, for example "2 creatives and the summary may already be in the scenario. Choose Retry to send them again.". Nothing is posted.
- The page asks first and then sends the body `{"confirmed": true}`. A creative that only failed or is waiting needs no confirmation.
- The delivery that follows an export never passes the flag: a new export has an empty record, so the question cannot arise there.
- The app never sends a creative again on its own after an answer that may mean it arrived.

## How each answer is read

A creative is sent again only when nothing reached the receiver or the receiver itself asked for it (`src/main/kotlin/studio/delivery/PostKind.kt` : `PostKind`; the sentences are in `src/main/kotlin/studio/delivery/PostSentences.kt` : `deliverySentence`, `testSentence`). A post is tried at most 3 times, with waits of 3 and 6 seconds. The call has 200 seconds, the connection 20, a reply is read up to 64 KB, and a redirect is never followed, because it would carry the key to another host.

| Answer | Posts | The creative is left | The delivery |
|---|---|---|---|
| The request could not be made, or the connection failed or timed out before the request began to be written (a failed secure handshake, say) | 1 | failed | stops |
| No connection (unknown host, refused, no route) | up to 3 | failed | goes on |
| Reply over 64 KB | 1 | not confirmed | stops |
| No answer within the limit, after the request began | 1 | not confirmed | stops |
| The connection was lost after the request went out | 1 | not confirmed | stops |
| A body of only "Accepted", whatever the status | 1 | not confirmed | stops |
| 401 or 403 | 1 | failed | stops |
| 502, 504 or 524: a gateway may have passed it on | 1 | not confirmed | stops |
| 500, 503, 422 and the other 5xx | up to 3 | failed | goes on |
| 200 with a receipt | 1 | delivered | goes on |
| Any other 2xx, or a 200 without a receipt | 1 | not confirmed | stops |
| Anything else (a redirect, 400, 404, 410, 429) | 1 | failed | goes on |

- Whether a failure came before the request was written is known from the client's own event (`src/main/kotlin/studio/delivery/RequestProgress.kt` : `RequestProgress`), so a sentence never says "sent" of something that was not.
- Sentences are built from the status, the kind and at most an exception's class name, never from the reply. The log has one line for each post and one for each run, with counts and no host.
- The counts in the summary, in the job's result and in a failure sentence come from the record and the approvals after the loop (`src/main/kotlin/studio/delivery/DeliveryCounts.kt` : `countsOf`), so a creative filed in an earlier run counts as sent whatever its approval says now.
- When an answer stops a delivery, the job says where and why, then how many were delivered and how many were never sent, leaving out a part that is zero: "Delivery stopped at {creative}: {reason} 1 of 3 delivered; 1 not sent."
- A delivery that goes on to the end with failures says "{x} of {n} creatives were not delivered." and the first reason.
- The log line of a run has four counts: delivered, held, not delivered and not sent.

A picture:
- must lie inside the export's own folder, each part of its path a plain name (the workspace's own segment rules, without their 100-character cap, because an export file name holds a campaign, a product, a size and a locale);
- must have the size the export recorded, or the creative fails with "Not sent: the picture changed since the export.";
- must be at most 3,500,000 bytes (`src/main/kotlin/studio/delivery/DeliveryWire.kt` : `MAX_PICTURE_BYTES`), or it fails with a sentence that says to export it as JPEG.

## What it costs, and what it does not do

- **One destination, one header name.** One address and one key for the whole studio. The header is always `x-make-apikey`: a service that expects another name needs one constant changed and a release.
- **Pictures over 3.5 MB are not delivered.** A webhook call carries about 5 MB, and a picture grows by a third as Base64. A story at 1080 by 1920 can pass the limit as PNG; export it as JPEG.
- **At least once, not exactly once.** A scenario that files a picture and then fails can be sent it again, and a post whose answer was lost may have arrived. The app never repeats such a post by itself, and asks first.
- **No signature.** Nothing in the first scenario checks one, and a signature nobody checks is not security.
- **One delivery holds one of two job places.** The job runner runs two jobs at once (`src/main/kotlin/studio/job/JobRunner.kt` : `maxConcurrent`), and a delivery holds one while it waits for the webhook, up to 200 seconds for a post.
- **A new build can be left.** Going back to a build from before the webhook needs the job files of kind "deliver" removed from the `jobs` folder, because that build cannot read them. From this build on, the job runner skips a job file it cannot read, with one line in the log, instead of refusing to start (`src/main/kotlin/studio/job/store/JobStore.kt` : `readable`).

## Left for later, and why

| Later | Why not now |
|---|---|
| A switch for each export | The ask was no extra step, and the line above the Export button says what will happen. |
| The environment as a source of the webhook | Nobody sets it there, and it adds a read-only state to show and test. |
| A signature header | Nothing receives one yet. |
| The header name as a setting | There is one receiver. |
| Pictures over 3.5 MB (multipart, or a link the receiver fetches) | Multipart changes the scenario, and a link needs something the receiver can reach. |
| Duplicates closed at the receiver (a data store keyed by export and creative) | It is a change of the scenario and costs more credits for each creative. |
| A place for deliveries outside the job runner's two | The runner has one pool, and a second is new machinery. |
| Retries on a schedule, and resuming after a restart | A repeat can file twice, so a person decides. |
| Several destinations, or one for each campaign | There is one destination, and each record keeps its host meanwhile. |
| The `.env` encrypted for the user | It is one change for every secret, the provider keys included. |

The tests are listed in [TESTS.md](TESTS.md).
