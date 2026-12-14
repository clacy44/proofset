# Delivery webhook

Optional webhook that posts an export's approved creatives to an automation service. Off until Settings holds an address and key; while off, the app calls only the providers. Tests: [TESTS.md](TESTS.md).

## Purpose

The app posts each approved creative, then one summary, and reads back only a receipt. Stop that script before the first delivery from the app: the two keep separate records, so each creative is filed twice.

## Setup

- **Settings**, **Delivery webhook** (`studio-web/src/settings/DeliverySection.tsx`): address and key fields, **Save**. Once set: "On: delivers to" and the host, with **Send a test**, **Replace**, **Remove**.
- The key goes in header `x-make-apikey`. Use a long random key: the app cuts every piece of 8 or more characters of the key and secret path out of its messages and refuses briefs and translations holding one.
- Stored as `DELIVERY_WEBHOOK_URL` and `DELIVERY_WEBHOOK_KEY` in the provider-key `.env`, written together or not at all (`src/main/kotlin/studio/keys/KeyFile.kt` : `writeAll`), never read from the environment (`src/main/kotlin/studio/delivery/WebhookSettings.kt` : `WebhookSettings`).
- A save is refused with a fixed sentence quoting nothing when the address:
  - is not https (http only to 127.0.0.1), or has a user name, query, fragment or percent sign;
  - is not written as it parses, holds another address in its path, or has under 16 path characters;
  - or when the key is not 8 to 512 printable characters without a quote, or looks like an address (`src/main/kotlin/studio/delivery/WebhookSettings.kt` : `webhookProblem`).
- Key and path are held like provider keys, cleaned from every answer, event and error (`src/main/kotlin/studio/keys/KeyStore.kt` : `hold`). The page gets the host only (`src/main/kotlin/studio/delivery/model/DeliveryApi.kt` : `DeliverySettingsView`).
- **Send a test** posts one summary for campaign "proofset-test" with no creatives, waits 30 seconds, tries once, reports in one sentence, files nothing.

## Payloads

Frozen shapes (`src/main/kotlin/studio/delivery/DeliveryWire.kt` : `CreativeExported`, `ExportFinished`), built from the export's record, never `manifest.json`: no hero provenance, brand-kit id, review finding or provider key; skipped reasons redacted. Only `x-make-apikey` is added (`src/main/kotlin/studio/delivery/WebhookCall.kt` : `WEBHOOK_KEY_HEADER`, `post`).

- **Creative (15):** event, campaignId, exportId, key, file, approved, worst, revision, bytes, mime, product, size, language, review, imageBase64 (the picture).
- **Summary (7):** event, campaignId, exportId, format, sent, held, skipped.

## Triggers

1. **After an export** that finishes uncancelled with a webhook set: a hook queues a delivery job with progress and Cancel (`src/main/kotlin/studio/StudioConfig.kt` : `StudioHooks`), live before the export is marked finished.
   - If it cannot start (queue full, say), the export gets the warning "The delivery was not started: ... Choose Deliver on this export." and is unchanged.
2. **Deliver or Retry** on any export (`studio-web/src/export/DeliveryLine.tsx`, asks first before Retry; `src/main/kotlin/studio/delivery/routes/DeliveryRoutes.kt` : `deliveryRoutes`).
3. **Send a test**.

Never on app start, a timer, an approval, a restart or a webhook answer. A queued delivery reads the webhook at start (removing it stops the job); a running one keeps its address and key.

## The five rules

1. **Calls out only on the three triggers** (`src/main/kotlin/studio/export/Exporter.kt` : `startDelivery`; `src/main/kotlin/studio/delivery/Delivery.kt` : `afterExport`, `start`).
2. **Sends only what the export recorded as approved and what is still approved, rechecked before each post** (`src/main/kotlin/studio/delivery/Delivery.kt` : `heldReason`, `deliver`).
   - Sendable: approved at export, nothing blocking in review, approval on record is for the exported revision.
   - Checked at job start and before each post, approvals read afresh. A removed or newer approval stops that post with an event saying why; the summary counts it held.
3. **Delivered only on a receipt** (`src/main/kotlin/studio/delivery/WebhookCall.kt` : `post`; `src/main/kotlin/studio/delivery/PostKind.kt` : `PostKind`).
   - Receipt: a 200 whose JSON has `driveFileId` (creative; a string not blank, "null", "undefined" or "false") or `ok` as JSON true (summary, test). Any other 2xx is not a receipt.
   - Stored only if 1 to 128 characters of letters, digits and `._:-` and unchanged by redaction; else delivered without a stored receipt.
   - The summary goes once, after every sendable creative has a receipt.
4. **Each answer is recorded before the next post** (`src/main/kotlin/studio/delivery/Delivery.kt` : `deliver`, `readLedger`).
   - `delivery.json` beside `export.json`, atomic replace, one per export: the same creative exported twice is delivered once per export.
   - Per creative and summary: sending, delivered, failed or not confirmed; host; time; receipt; the studio's sentence. Never the address, key or reply text.
   - "Sending" is written before the post, the final answer after; a receipt in hand is written even during a cancel.
   - If the record cannot be saved, the delivery stops and says so, naming a creative with a receipt as delivered without a record.
   - Cancel, crash or restart leaves "sending", read as not confirmed.
   - A record naming another export, or unreadable: 409 `delivery_record_unreadable`.
5. **Nothing possibly filed is resent without confirmation** (`src/main/kotlin/studio/delivery/Delivery.kt` : `start`; `src/main/kotlin/studio/delivery/PostKind.kt` : `PostKind`).
   - A creative or summary recorded as not confirmed or sending: a POST without a body gets 409 `confirm_needed` with counts, e.g. "2 creatives and the summary may already be in the scenario. Choose Retry to send them again." Nothing is posted.
   - The page asks, then sends `{"confirmed": true}`. The post-export delivery never passes it.

## Answers

Resent only when nothing reached the receiver or it asked (`src/main/kotlin/studio/delivery/PostKind.kt` : `PostKind`; sentences: `src/main/kotlin/studio/delivery/PostSentences.kt` : `deliverySentence`, `testSentence`). At most 3 tries, waits 3 and 6 seconds. Call 200 seconds, connection 20, reply read to 64 KB, redirects never followed (they would carry the key elsewhere).

- **Failed, delivery stops (1 post):** request not made, or connection failed or timed out before writing began; 401 or 403.
- **Not confirmed, delivery stops (1 post):** reply over 64 KB; no answer in the limit, or connection lost, after the request began; a body of only "Accepted", any status; 502, 504 or 524 (a gateway may have passed it on); other 2xx, or 200 without a receipt.
- **Failed, goes on (up to 3 posts):** no connection (unknown host, refused, no route); 500, 503, 422 and other 5xx.
- **Failed, goes on (1 post):** anything else (redirect, 400, 404, 410, 429).
- **Delivered, goes on (1 post):** 200 with a receipt.

- Sentences never quote the reply. The log has a line per post and per run, no host.
- Counts come from the record and approvals (`src/main/kotlin/studio/delivery/DeliveryCounts.kt` : `countsOf`); a creative filed earlier counts as sent. The run's log line: delivered, held, not delivered, not sent.
- Stopping answer: "Delivery stopped at {creative}: {reason} 1 of 3 delivered; 1 not sent.". Ending with failures: "{x} of {n} creatives were not delivered." and the first reason.

A picture must:
- lie inside the export's folder, each path part a plain name (workspace segment rules, no 100-character cap);
- match the recorded size, or fail with "Not sent: the picture changed since the export.";
- be at most 3,500,000 bytes (`src/main/kotlin/studio/delivery/DeliveryWire.kt` : `MAX_PICTURE_BYTES`), or fail with a sentence saying to export JPEG.

## Costs and limits

- **One destination, one header name.** Another name needs a constant changed and a release.
- **Pictures over 3.5 MB are not delivered.** A call carries about 5 MB and Base64 adds a third; a 1080 by 1920 PNG story can pass it, so export JPEG.
- **At least once.** A post with a lost answer may have arrived, and a scenario that files then fails can be sent it again. The app asks first.
- **Two job places.** A delivery holds one up to 200 seconds per post (`src/main/kotlin/studio/job/JobRunner.kt` : `maxConcurrent`).
- **Rollback** to a build without the webhook needs job files of kind "deliver" removed from `jobs`. The runner skips an unreadable job file with a log line (`src/main/kotlin/studio/job/store/JobStore.kt` : `readable`).

## Deferred

- **Switch per export:** no extra step wanted.
- **Environment as a source:** adds a read-only state.
- **Signature, header name as a setting:** one receiver, none checks a signature.
- **Pictures over 3.5 MB:** multipart changes the scenario; a link needs a reachable host.
- **Receiver-side duplicate closing:** changes the scenario; costs credits per creative.
- **Deliveries outside the two job places:** a second pool is new machinery.
- **Scheduled retries, resume after restart:** a repeat can file twice.
- **Several destinations:** each record keeps its host.
- **`.env` encrypted for the user:** one change for every secret.
