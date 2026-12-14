# Design decisions

Each decision: what was chosen, over what, why, and what it costs. The short table is in the [README](../README.md#key-design-decisions).

## 1. The model designs on the spot, behind a proof

- **Chosen over:** fixed templates only, which give every campaign of every brand the same few looks.
- **Why:** a model that has read the brief and seen the photographs can compose to them. It cannot be trusted to size type, keep it clear of a product or fit a headline, so everything it must not decide stays in code: sizes, fonts, color values, zoom and focus, and the checks. A plan that fails any check is never used.
- **Cost:** model calls in the production's path (a cast, then up to three candidates of four requests each and a look at each: 16 calls at most, not counting the calls that locate a product in a scene photograph; two recorded live jobs used 7 each, see [What a design costs](DESIGN-LOOP.md#what-a-design-costs)), a 150-second budget, and a proof that covers fit and legibility only. A design can pass and still be dull. The standard designs are the floor, not the ceiling.

## 2. A plan language, not free HTML or pixels

- **Chosen over:** a model that writes markup or draws pixels.
- **Why:** the plan holds fixed words and whole numbers of twelfths on a 12 by 12 grid, never lengths. Code reads it strictly, checks it against written rules and compiles it into the same template format the standard designs have, so the engine, the editor and the checks are the same for both (`src/main/kotlin/pipeline/template/plan/model/LayoutPlan.kt`).
- **Cost:** a design cannot say what the language cannot. A new plan word touches up to nine files, and their tests ([ARCHITECTURE.md](ARCHITECTURE.md#adding-things)).

## 3. The program mends before asking the model again

- **Chosen over:** sending every refusal back to the model.
- **Why:** a request costs seconds and money, and most faults are near misses with one right answer. `src/main/kotlin/pipeline/template/plan/mend/PlanMend.kt` mends them and reports each mend as an event (`layoutMended`), so the person can see the plan was changed.
- **Cost:** the mended plan is no longer exactly what the model wrote, and the list of mends grows with what the model gets wrong.

## 4. Interface packages and provider packages

- **Chosen over:** calling a vendor's API from the engine.
- **Why:** the engine defines `ImageGenerator`, `LayoutWriter`, `DesignLooker`, `SubjectLocator`, `Translator`, `ObjectStore` and `Storage`. The vendor code is in one folder for each vendor (`src/main/kotlin/pipeline/generate/gemini`, `src/main/kotlin/pipeline/generate/openai`, `src/main/kotlin/pipeline/generate/placeholder`) and in `src/main/kotlin/pipeline/storage/impl` for S3. Tests run against fakes with no network, and a new provider is a new class.
- **Cost:** more files. Only one rule is checked by a test, that the engine does not name the server (`src/test/kotlin/pipeline/PipelineBoundaryTest.kt`). That only these folders, and `src/main/kotlin/studio/delivery/WebhookCall.kt` for the delivery webhook, call a provider's SDK or the HTTP client is a convention.

## 5. S3 is the record when a bucket is named

- **Chosen over:** files in a local folder only, Azure Blob Storage, Dropbox.
- **Why:** the assignment names AWS as storage; `ObjectStore` is five operations (put, get, delete, list, exists) and a check, which every object store offers; the work does not live on one machine. A named bucket that cannot be used stops the start, so the app never splits the work between a bucket and a folder.
- **Cost:** it needs an AWS sign-in and a region. Two copies of Proofset on one bucket do not see each other's changes until one restarts. Azure and Dropbox are not built. Without `S3_BUCKET` the app keeps a local folder.

## 6. One desktop app, not a server plus a browser

- **Chosen over:** a server started by hand and a page opened in a browser tab, which is what the project began as.
- **Why:** one process, one data folder under the user's profile, one running copy at a time, no port to find, and a close that asks before it loses unsaved work. The server listens on 127.0.0.1 only and refuses requests from other web pages; any program on this machine can still call it (`src/main/kotlin/studio/api/RequestGuard.kt`).
- **Cost:** Windows only, a WebView2 runtime, a build of the app image that needs JDK 21 or newer, and a second launcher for the browser-driven tests (`src/test/kotlin/studio/DevServer.kt`).

## 7. Keys are typed in the app

- **Chosen over:** editing a `.env` file by hand and restarting.
- **Why:** a person can set a key, check it and replace it without a restart. The app checks a key against the provider and says in words what it found; the reply never contains the key, and the page never receives it back. A key set in the environment still wins and is changed outside the app, with a restart.
- **Cost:** the key sits in a plain file on this machine; the consequence is stated once, in [LIMITATIONS.md](LIMITATIONS.md). A job keeps the key it was accepted with, and a save in the instant a job is accepted can split one production across two keys (see [PROVIDER-KEYS.md](PROVIDER-KEYS.md)).

## 8. The app runs with no key

- **Chosen over:** refusing to start until a provider is set up.
- **Why:** anyone can run it with nothing. A placeholder draws pictures and a standard design lays them out (`src/main/kotlin/studio/keys/ProviderService.kt`).
- **Cost:** a placeholder picture is not an ad. Review marks a creative that uses one "To fix", and it cannot be approved.

## 9. Providers are called through their official SDKs

- **Chosen over:** an own HTTP client and readers of each provider's replies.
- **Why:** the SDKs (`com.google.genai:google-genai` and `com.openai:openai-java`) write the requests and read the replies, so a change of a provider's API is a change of a version. The code of this app that knows a provider's format is the request builders and one reader of what the SDK hands back (`src/main/kotlin/pipeline/generate/gemini/GeminiRequest.kt`, `src/main/kotlin/pipeline/generate/gemini/GeminiOutcome.kt`, `src/main/kotlin/pipeline/generate/openai/OpenAiImageGenerator.kt`).
- **Four things stay ours,** on top of the SDK, each for one reason:
  1. **The time limit of a call, retries included,** so a stuck provider cannot hold a run: 240 s for a layout, 90 s for a look, 60 s for the rest of the text calls, 10 s for a key check, and 180 s for an image call of either provider, which ends the call even when the provider keeps sending bytes. The SDKs' own time-outs are limits on each read, and the Gemini SDK uses its limit for a connection too, so a Gemini connection may take as long as its call may; a connection to OpenAI may take 20 s.
  2. **The retry rule:** at most three requests for a call, sent again after a server error or no reply (an image call also after a 429; a text call stops at a 429, because the account is limited and each request would be one more), and never after a time-out. The SDK's own defaults do not have this rule, and no layer under it may widen it: no redirect is followed, no connection is kept for another call, and a "Retry-After: 0" on a 503, on which OkHttp would send a request again at once, is taken out of the reply (`src/main/kotlin/pipeline/generate/ProviderHttp.kt`).
  3. **The cap on a reply** (512 KB for a text call, 256 KB for a key check, 64 MB for an image call: `src/main/kotlin/pipeline/generate/ReplyCap.kt`). It refuses a reply that declares more at the first read of its body, cuts one that holds more off at the limit and one byte, and never sends the request again, so a server cannot make the app read without end.
  4. **The sentences of an error,** made from the status and the service's own error text and never from an SDK message, which can hold the request (`src/main/kotlin/pipeline/generate/ProviderFailure.kt` : `errorMessageIn`), and the check that a key a header cannot carry is refused before any client is built.
- A stopped run ends its calls at once, except that a stop during the lookup of a host name waits for the lookup.
- **Cost:** two SDKs and what they bring (the desktop image grew), and a reply the SDK cannot read as its own type is now refused as a whole: a reply with no status, or a token count that is not a whole number, is "a reply that could not be read", where the hand-written reader left out the count and kept the answer. The SDKs also write the keys of a request in their own order.

## 10. The model directs and code lays out

- **Chosen over:** a plan written cell by cell by the model.
- **Why:** the model writes an art direction, and the laws in `src/main/kotlin/pipeline/template/plan/direct` draw it into a plan for every shape class, with the whole product shown, and code repairs what it can before the model is asked again.
  - Measured in a live run of five campaigns on two models with the directed path: 40 of 97 calls were repair answers and 16 of 30 designs were saved at the first answer.
  - The same thirty recorded answers, judged again after repairs to the program's own drawing, saved 29 of 30 at the first answer with no new call.
  - A live request on Gemini after those repairs saved three of three in seven calls, and two live jobs through the app's page saved three of three each in seven calls with no repair (see [What a design costs](DESIGN-LOOP.md#what-a-design-costs)).
  - `src/test/kotlin/studio/design/layout/LayoutReplayTest.kt` is the replay. It is the regression check for every change to the laws, the fit and the builder: its baseline is 14 of 15 on each model, 28 of 30 together, and the one design it refuses on each model is known (see [LIMITATIONS.md](LIMITATIONS.md) and [TESTS.md](TESTS.md)).
- **Cost:** a design can only be what the laws can draw. A new system or law is code, not a new word in an answer.

## 11. Delivery is a call out after an export

- **Chosen over:** a script beside the app that polls the exports and posts them (the first Make demo), a route that an automation service calls, and a tunnel.
- **Why:** the app knows when an export is whole and which creatives are approved, so it posts from the one place that keeps the keys. Nothing listens, so there is no way in from outside, and nothing a webhook answers can approve, edit or start anything. It reuses the provider calls' client, the settings file, the key routes' guard and the job runner. Each of the five rules has one place in the code, listed in [DELIVERY-WEBHOOK.md](DELIVERY-WEBHOOK.md).
- **Cost:** one fixed header name; a delivery holds one of the job runner's two places while it waits for the webhook; and delivery is at least once, not exactly once (see [LIMITATIONS.md](LIMITATIONS.md)).

## 12. The room and the angle are decided by the build, for each size

- **Chosen over:** writing them into the plan, where the laws decide once for every size.
- **Why:** whether a product can stand across the seam, or a headline can turn, depends on the words and the size, which the plan does not know. The plan's stages read the template without them (`src/main/kotlin/pipeline/template/Template.kt` : `planReading`), so the windows, the mends and the words are the plain plan's. Each build then tries the product's room, and the angle on the build the room kept, and keeps a try only where it loses nothing. A level plan builds byte for byte as it did before.
- **Cost:** the sizes that can take them are built again, a tilted design costs about half as much again to build, and one plan can be level at one size and tilted at another, which its notes say.

## 13. A device that cannot be seen, or that would lie over the product, is not drawn

- **Chosen over:** drawing every rider the model wrote, and checking after.
- **Why:** a rider is decoration and the product is what is sold.
  - The contrast floor by weight raises or recolors a rider until it can be seen, or leaves it out.
  - A band is drawn inside the photograph's window, thinned and shortened before it is left out.
  - An outline or a ghost mostly under the product is not drawn, and a located product is never toned.
  - Each is a rule with a number in the builder or the laws. The band's rule holds by construction because the proof judges every copy within the limits, so a repair measured on the campaign's copy cannot guarantee it.
- **Cost:** a design can have fewer devices than the model wrote. Each one left out is a note or a recorded item.

## 14. The replay is the regression check for the design path

- **Chosen over:** judging a change by a live run, which costs requests and cannot be repeated.
- **Why:** the replay judges the recorded answers of live runs again with no call, so the same answers are judged by the old rules and the new ones, and a change to the laws, the fit or the builder shows at once as a design that was saved and is refused, or the other way. Its baseline is 14 of 15 on each model.
- **Cost:** a recorded answer was written to the prompt of its day, and the replay judges it by today's rules, so a rule can refuse a design that the live run accepted (see [LIMITATIONS.md](LIMITATIONS.md)). The replay does not ask the model again, and it does not show whether a repair would have been answered well.
