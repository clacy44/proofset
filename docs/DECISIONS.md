# Design decisions

Per decision: alternative, reason, cost. Summary: [README](../README.md#key-design-decisions).

## 1. The model designs on the spot, behind a proof

- **Over:** fixed templates only (same few looks for all brands).
- **Why:** a model that has read the brief and seen the photos composes to them. Code keeps sizes, fonts, colors, zoom, focus and checks; a plan failing a check is never used.
- **Cost:** up to 16 calls, excluding product-locating calls ([What a design costs](DESIGN-LOOP.md#what-a-design-costs)); 150-second budget. The proof checks fit and legibility only; a design can be dull.

## 2. A plan language, not free HTML or pixels

- **Over:** a model that writes markup or draws pixels.
- **Why:** the plan holds fixed words and whole twelfths on a 12 by 12 grid, never lengths, and compiles to the standard designs' template format (`src/main/kotlin/pipeline/template/plan/model/LayoutPlan.kt`).
- **Cost:** a new plan word touches up to nine files and their tests ([ARCHITECTURE.md](ARCHITECTURE.md#adding-things)).

## 3. The program mends before asking the model again

- **Over:** sending every refusal back to the model.
- **Why:** a request costs seconds and money. `src/main/kotlin/pipeline/template/plan/mend/PlanMend.kt` mends them and emits a `layoutMended` event each.
- **Cost:** the mended plan differs from the model's.

## 4. Interface packages and provider packages

- **Over:** calling a vendor API from the engine.
- **Why:** the engine defines `ImageGenerator`, `LayoutWriter`, `DesignLooker`, `SubjectLocator`, `Translator`, `ObjectStore` and `Storage`. Vendor code is one folder each (`src/main/kotlin/pipeline/generate/gemini`, `src/main/kotlin/pipeline/generate/openai`, `src/main/kotlin/pipeline/generate/placeholder`; S3 in `src/main/kotlin/pipeline/storage/impl`).
- **Cost:** only one rule is tested: the engine does not name the server (`src/test/kotlin/pipeline/PipelineBoundaryTest.kt`). That only these folders and `src/main/kotlin/studio/delivery/WebhookCall.kt` call a provider SDK or HTTP client is a convention.

## 5. S3 is the record when a bucket is named

- **Over:** a local folder only, Azure Blob Storage, Dropbox.
- **Why:** `ObjectStore` is five operations and a check. A named bucket that cannot be used stops the start; work is never split between bucket and folder.
- **Cost:** needs an AWS sign-in and a region; two copies on one bucket miss each other's changes until restart. Without `S3_BUCKET` the app keeps a local folder.

## 6. One desktop app, not a server plus a browser

- **Over:** a hand-started server and a browser tab.
- **Why:** one process, one data folder under the user's profile, no port to find. The server listens on 127.0.0.1 and refuses other web pages; any local program can still call it (`src/main/kotlin/studio/api/RequestGuard.kt`).
- **Cost:** Windows only, a WebView2 runtime, JDK 21 or newer, a browser-test launcher (`src/test/kotlin/studio/DevServer.kt`).

## 7. Keys are typed in the app

- **Over:** editing a `.env` by hand and restarting.
- **Why:** no restart to set, check or replace a key. A key set in the environment still wins and changes outside the app, with a restart.
- **Cost:** the key sits in a plain file ([LIMITATIONS.md](LIMITATIONS.md)). A job keeps the key it was accepted with; a save at that instant can split one production across two keys ([PROVIDER-KEYS.md](PROVIDER-KEYS.md)).

## 8. The app runs with no key

- **Over:** refusing to start until a provider is set up.
- **Why:** a placeholder draws, a standard design lays out (`src/main/kotlin/studio/keys/ProviderService.kt`).
- **Cost:** review marks a creative using a placeholder "To fix"; it cannot be approved.

## 9. Providers are called through their official SDKs

- **Over:** an own HTTP client and per-provider reply readers.
- **Why:** the SDKs (`com.google.genai:google-genai`, `com.openai:openai-java`) write requests and read replies.
- **Four things stay ours:**
  1. **Time limit per call, retries included:** 240 s layout, 90 s look, 60 s other text, 10 s key check, 180 s image. A Gemini connection may take as long as its call, an OpenAI connection 20 s.
  2. **Retry rule:** at most three requests per call, after a server error or no reply (an image call also after a 429; a text call stops at a 429), never after a time-out. "Retry-After: 0" on a 503 is removed (`src/main/kotlin/pipeline/generate/ProviderHttp.kt`).
  3. **Reply cap:** 512 KB text, 256 KB key check, 64 MB image (`src/main/kotlin/pipeline/generate/ReplyCap.kt`). A reply declaring more is refused at the first body read; one holding more is cut at the limit plus one byte; never resent.
  4. **Error sentences** come from the status and the service's error text, never an SDK message (`src/main/kotlin/pipeline/generate/ProviderFailure.kt` : `errorMessageIn`).
- **Cost:** two SDKs; a reply the SDK cannot read as its own type is refused ("a reply that could not be read").

## 10. The model directs and code lays out

- **Over:** a plan written cell by cell by the model.
- **Why:** the model writes a direction; the laws in `src/main/kotlin/pipeline/template/plan/direct` draw it into a plan; code repairs what it can before asking again. Guard: `src/test/kotlin/studio/design/layout/LayoutReplayTest.kt`, baseline 14 of 15 per model ([TESTS.md](TESTS.md)).
- **Cost:** a design is only what the laws draw.

## 11. Delivery is a call out after an export

- **Over:** a script polling exports, a route an automation service calls, a tunnel.
- **Why:** the app knows when an export is whole and what is approved, and posts from the key holder. Nothing listens, and no webhook answer can approve, edit or start anything ([DELIVERY-WEBHOOK.md](DELIVERY-WEBHOOK.md)).
- **Cost:** one fixed header name; a delivery holds one of the runner's two job places while it waits; at least once ([LIMITATIONS.md](LIMITATIONS.md)).

## 12. The room and the angle are decided by the build, for each size

- **Over:** writing them into the plan, where the laws decide once for every size.
- **Why:** whether a product can stand across the seam or a headline can turn depends on words and size, unknown to the plan. Plan stages read the template without them (`src/main/kotlin/pipeline/template/Template.kt` : `planReading`); a build keeps room or angle only where nothing is lost.
- **Cost:** a tilted design costs about half as much again to build.

## 13. A device that cannot be seen, or would lie over the product, is not drawn

- **Over:** drawing every rider, then checking.
- **Why:** a rider is decoration, the product is what is sold. Rules, each with a number in the builder or laws:
  - below the contrast floor a rider is raised or recolored, or left out;
  - a band is drawn inside the photograph's window, thinned and shortened before it is left out;
  - an outline or ghost mostly under the product is not drawn; a located product is never toned.
- **Cost:** fewer devices than written; each omission is a note or recorded item.

## 14. The replay is the regression check for the design path

- **Over:** judging a change by a live run.
- **Why:** the replay rejudges recorded answers with no call, so a change shows as a design newly saved or refused.
- **Cost:** recorded answers meet today's rules, so a rule can refuse a design the live run accepted ([LIMITATIONS.md](LIMITATIONS.md)).
