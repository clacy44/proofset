# Provider keys and models

Keys are typed in the app. Choose **Settings** at the right of the top bar (`studio-web/src/app/SettingsButton.tsx`).

## Typing a key

1. Open the Gemini or OpenAI section, type the key, choose **Save and check**.
2. The page sends the key once, as the body of a `PUT`, and drops its own copy when the save has an answer (`studio-web/src/settings/settingsFlow.ts` : `saveAndCheck`).
3. The server saves it, then asks the provider which models the key can use: one request, 10 seconds to answer, no retry. Nothing is made.
4. The answer is "accepted", "refused" or "unanswered". A key the provider refused is still saved (`src/main/kotlin/studio/keys/KeyCheck.kt` : `checkKey`).
5. **Check** asks again about the saved key. **Remove** deletes it.

## Where a key lives

| Fact | Detail |
|---|---|
| File | One plain line in the `.env` of the data folder: `GEMINI_API_KEY=...`, `OPENAI_API_KEY=...` or `PHOTOROOM_API_KEY=...`. Not encrypted. |
| Write | Only that line changes and every other line stays. The server writes a temporary file, reads it back, compares it and moves it over the file (`src/main/kotlin/studio/keys/KeyFile.kt` : `KeyFile`). |
| Mode | A new file is owner-only (`rw-------`) where the file system has POSIX permissions; an existing file keeps its mode; no mode is set elsewhere. The mode test runs only where POSIX permissions exist (`src/test/kotlin/studio/keys/KeyFileTest.kt`). |
| Unsafe folder | A settings file inside a folder the server stores, serves or starts from is refused with 409 `settings_file_unsafe` (`src/main/kotlin/studio/keys/ProviderService.kt` : `keyLockOf`). |
| Environment | A key set in the environment (`GEMINI_API_KEY`, `OPENAI_API_KEY`, `PHOTOROOM_API_KEY`) wins over the file. Settings shows "Set outside Proofset" and refuses a save or removal with 409 `key_from_environment` (`src/main/kotlin/studio/keys/KeyStore.kt` : `source`, `save`). The environment is read once, at start: change the variable and restart. |

## A key is never shown again

- The page learns only whether a key is set, whether it can be sent and where it comes from. `ProviderKeyView` has no field for a key, a part of it, its length or a digest (`src/main/kotlin/studio/keys/model/KeySettingsApi.kt` : `ProviderKeyView`).
- No reply, job event, log line or workspace record holds a key or a part of one.
- A refusal of a typed key is a fixed sentence. The server removes every key it has held from the messages it passes on (`src/main/kotlin/studio/keys/ProviderService.kt` : `secretValues`).
- Tests search the replies, the logs and the files for each key and its pieces of eight characters (`src/test/kotlin/studio/keys/routes/KeyRoutesTest.kt`, `src/test/kotlin/studio/keys/KeyLeakTest.kt`).
- The risk of a key in a plain file is stated once, in [Limitations](LIMITATIONS.md).

## When a change takes effect

- A key saved or removed in Settings is used by the next job; no restart is needed.
- An accepted job keeps the key it was accepted with: the production builds its layout writer, product locator, design looker and picture generator when it is accepted (`src/main/kotlin/studio/production/PipelineRunner.kt` : `plan`; `src/test/kotlin/studio/keys/KeyChangeDuringJobTest.kt`).
- Those builders read the key one after another, each by itself, so a save or removal in that instant can give one production a writer on one key and a locator, looker or picture generator on another. Every key involved is held, so none is leaked.

## What each key serves

- One Gemini key serves the pictures, the designs, the translations, the location of a product in a photograph and the look at a design.
- An OpenAI key serves pictures. It serves the designs and the look at a design too when `LAYOUT_PROVIDER` is `openai`. The translations stay with Gemini.
- The locator of a product exists only where Gemini writes the layouts. With `openai` nothing is sent to Gemini for a design and no product is located by a call (see [Limitations](LIMITATIONS.md)).
- Choosing `openai` with no OpenAI key is refused, as Gemini with no Gemini key is. A saved design records the provider and model that wrote it.

## Model and layout settings

Read from the same `.env` or the environment (`src/main/kotlin/studio/design/layout/LayoutProvider.kt`). The model and level settings are read for the provider that `LAYOUT_PROVIDER` names; the picture and look settings serve both.

| Name | Meaning |
|---|---|
| `LAYOUT_PROVIDER` | `gemini` (default) or `openai`: who writes designs and looks at them |
| `GEMINI_LAYOUT_MODEL`, `GEMINI_LAYOUT_THINKING` | Gemini layout model and thinking level |
| `OPENAI_LAYOUT_MODEL` | Default `gpt-6.2-sol` |
| `OPENAI_LAYOUT_THINKING` | Reasoning effort: low, medium, high or xhigh; default medium |
| `GEMINI_LAYOUT_PICTURE`, `GEMINI_LAYOUT_LOOK` | Product photographs in a design request; the look at a design |
| `GEMINI_IMAGE_MODEL`, `OPENAI_IMAGE_MODEL` | Replace the default image models (`src/main/kotlin/pipeline/generate/Generators.kt`) |
| `LAYOUT_PATH` | `directed` (default), `mixed` or `plain` (`src/main/kotlin/studio/design/layout/LayoutPath.kt` : `LAYOUT_PATH_SETTING`) |
| `LAYOUT_CAST` | `model` (default) or `studio` (`src/main/kotlin/studio/design/layout/LayoutCast.kt` : `LAYOUT_CAST_SETTING`) |
| `LAYOUT_DEFAULT_DENSITY` | On unless the word is `off` (`src/main/kotlin/studio/design/layout/LayoutDensity.kt` : `LAYOUT_DEFAULT_DENSITY_SETTING`) |
| `LAYOUT_TONED_BACKDROP` | On unless the word is `off` (`src/main/kotlin/studio/design/layout/LayoutTonedBackdrop.kt` : `LAYOUT_TONED_BACKDROP_SETTING`) |

- The default models are the constants `DEFAULT_OPENAI_LAYOUT_MODEL` (`src/main/kotlin/pipeline/generate/openai/OpenAiLayoutWriter.kt`), `DEFAULT_GEMINI_IMAGE_MODEL` (`src/main/kotlin/pipeline/generate/gemini/GeminiImageGenerator.kt`), `DEFAULT_GEMINI_LAYOUT_MODEL` (`src/main/kotlin/pipeline/generate/gemini/GeminiLayoutWriter.kt`) and `DEFAULT_OPENAI_IMAGE_MODEL` (`src/main/kotlin/pipeline/generate/openai/OpenAiImageGenerator.kt`).
- What the last two settings do is under [What a direction is drawn into](DESIGN-LAWS.md#what-a-direction-is-drawn-into). The replay and the pinned test studio set both off (`src/test/kotlin/studio/design/layout/LayoutReplayTest.kt`, `src/test/kotlin/studio/design/layout/LayoutTestSupport.kt`).

## The Models part of Settings

- It sits between Provider keys and Delivery webhook and writes `LAYOUT_PROVIDER`, `GEMINI_LAYOUT_LOOK`, `GEMINI_LAYOUT_MODEL`, `GEMINI_LAYOUT_THINKING`, `GEMINI_IMAGE_MODEL`, `OPENAI_LAYOUT_MODEL`, `OPENAI_LAYOUT_THINKING` and `OPENAI_IMAGE_MODEL` into the same settings file through `PUT /api/settings/models` (`src/main/kotlin/studio/keys/routes/ModelRoutes.kt`).
- A change is used from the next model call with no restart; an accepted job keeps the writer, looker, locator and picture generator it was built with.
- A name the environment sets wins and cannot be changed there (409 `setting_from_environment`). The settings file is locked as it is for keys.
- A model name is chosen from the provider's own list, asked for with the saved key when the person opens the list or presses Refresh. The studio keeps a list it has read for five minutes; Refresh asks the provider again. The default and the model in use are always in the list.
- With both keys set, the design maker and the picture panel let a person choose the provider for one request. A design request then names it in `provider`, and each design records the provider and model that wrote it.

## With no key

- The app still runs. A placeholder generator draws a gradient with diagonal stripes, and a campaign uses a standard design (`src/main/kotlin/studio/keys/ProviderService.kt` : `providers`, `src/main/kotlin/pipeline/generate/placeholder/PlaceholderImageGenerator.kt`).
- A creative that uses a stand-in picture is marked "To fix" in review and cannot be approved.
- A product with no picture, when no provider is set up, is refused with a sentence that says so (`src/main/kotlin/studio/production/PipelineRunner.kt` : `plan`).

## Photoroom

| Fact | Detail |
|---|---|
| Key | `PHOTOROOM_API_KEY`, set in the Photoroom section of Settings like the other two. |
| Check | Reads the account (`GET https://image-api.photoroom.com/v2/account`), says how many images are left and uses none (`src/main/kotlin/studio/keys/KeyCheck.kt` : `checkKey`). |
| When a photograph is sent | `POST https://sdk.photoroom.com/v1/segment`, only when a person clicks **Separate with Photoroom** on a flat picture and the studio cannot cut the product out itself, or **Cut out with Photoroom** beside a refusal of the studio's own cut-out. Never automatically, in a batch or in the background. |
| Cost | Each cut-out uses one image of the account; a refusal uses none. |
| What is sent and kept | The photograph goes re-encoded, without its file name or metadata. The studio keeps only the outline Photoroom draws, applied to the photograph's own pixels (`src/main/kotlin/studio/picture/photoroom/PhotoroomCutout.kt` : `cutOut`). |
| More than one thing | Photoroom keeps everything it reads as foreground. The studio keeps all of it and warns; the product's card offers **Keep only the largest**, a new cut-out of the biggest one in one click. Whatever touches the biggest thing in the outline stays with it. |
| Gemini | With **Separate with Photoroom**, the photograph also goes to Gemini to draw the backdrop when a Gemini key is set. |
| Retention | Photoroom says it does not keep the images it processes (https://docs.photoroom.com/getting-started/frequently-asked-questions.md). |
