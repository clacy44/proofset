# Provider keys and models

API keys: typing, storage, use. Which key serves what. Model settings. Open **Settings** at the top right (`studio-web/src/app/SettingsButton.tsx`).

## Typing a key

1. Open the Gemini or OpenAI section, type the key, choose **Save and check**.
2. The page sends it once, as a `PUT` body, then drops its copy (`studio-web/src/settings/settingsFlow.ts` : `saveAndCheck`).
3. The server saves it, then asks the provider for the models it can use: one request, 10 seconds, no retry. Nothing is made.
4. The result is "accepted", "refused" or "unanswered". A refused key stays saved (`src/main/kotlin/studio/keys/KeyCheck.kt` : `checkKey`).
5. **Check** re-asks. **Remove** deletes the key.

## Where a key lives

- **File:** one plain, unencrypted line in the `.env` of the data folder: `GEMINI_API_KEY=...`, `OPENAI_API_KEY=...` or `PHOTOROOM_API_KEY=...`. A save changes only that line (`src/main/kotlin/studio/keys/KeyFile.kt` : `KeyFile`).
- **Mode:** a new file is owner-only (`rw-------`) where POSIX permissions exist; an existing file keeps its mode.
- **Unsafe folder:** a settings file in a folder the server stores, serves or starts from is refused: 409 `settings_file_unsafe` (`src/main/kotlin/studio/keys/ProviderService.kt` : `keyLockOf`).
- **Environment:** a key set there (same names) wins. Settings shows "Set outside Proofset" and refuses a save or removal: 409 `key_from_environment` (`src/main/kotlin/studio/keys/KeyStore.kt` : `source`, `save`). Read once at start; restart after a change.

## A key is never shown again

- The page learns only whether a key is set, can be sent and its source. `ProviderKeyView` has no field for a key, part, length or digest (`src/main/kotlin/studio/keys/model/KeySettingsApi.kt` : `ProviderKeyView`).
- No reply, job event, log line or workspace record holds a key or part of one. Held keys are stripped from messages passed on (`src/main/kotlin/studio/keys/ProviderService.kt` : `secretValues`).
- Tests search replies, logs and files for each key and its eight-character pieces (`src/test/kotlin/studio/keys/KeyLeakTest.kt`).
- Risk of a key in a plain file: [Limitations](LIMITATIONS.md).

## When a change takes effect

- A key saved or removed is used by the next job; no restart.
- An accepted job keeps its key: the production builds the layout writer, product locator, design looker and picture generator at acceptance (`src/main/kotlin/studio/production/PipelineRunner.kt` : `plan`).
- The builders read the key one by one, so a change in that instant can mix keys within one production. None leaks.

## What each key serves

- Gemini: pictures, designs, translations, product location, the look at a design.
- OpenAI: pictures; with `LAYOUT_PROVIDER` `openai`, also designs and the look. Translations stay with Gemini.
- The product locator exists only with Gemini layouts: with `openai`, no call locates a product (see [Limitations](LIMITATIONS.md)).
- A provider with no key is refused. A saved design records its provider and model.

## Model and layout settings

Read from the `.env` or the environment (`src/main/kotlin/studio/design/layout/LayoutProvider.kt`). Model and level settings apply to the provider `LAYOUT_PROVIDER` names; picture and look settings serve both.

- `LAYOUT_PROVIDER`: `gemini` (default) or `openai`; who writes and looks at designs.
- `GEMINI_LAYOUT_MODEL`, `GEMINI_LAYOUT_THINKING`: Gemini layout model and thinking level.
- `OPENAI_LAYOUT_MODEL`: default `gpt-6.2-sol`.
- `OPENAI_LAYOUT_THINKING`: low, medium, high or xhigh; default medium.
- `GEMINI_LAYOUT_PICTURE`, `GEMINI_LAYOUT_LOOK`: product photographs in a design request; the look at a design.
- `GEMINI_IMAGE_MODEL`, `OPENAI_IMAGE_MODEL`: replace the default image models (`src/main/kotlin/pipeline/generate/Generators.kt`).
- `LAYOUT_PATH`: `directed` (default), `mixed` or `plain` (`src/main/kotlin/studio/design/layout/LayoutPath.kt` : `LAYOUT_PATH_SETTING`).
- `LAYOUT_CAST`: `model` (default) or `studio` (`src/main/kotlin/studio/design/layout/LayoutCast.kt` : `LAYOUT_CAST_SETTING`).
- `LAYOUT_DEFAULT_DENSITY`: on unless `off` (`src/main/kotlin/studio/design/layout/LayoutDensity.kt` : `LAYOUT_DEFAULT_DENSITY_SETTING`).
- `LAYOUT_TONED_BACKDROP`: on unless `off` (`src/main/kotlin/studio/design/layout/LayoutTonedBackdrop.kt` : `LAYOUT_TONED_BACKDROP_SETTING`).

The replay and the pinned test studio set the last two off. How a request is cast and judged: [DESIGN-LOOP.md](DESIGN-LOOP.md).

## The Models part of Settings

- Sits between Provider keys and Delivery webhook. Writes the provider, model, thinking, look and image-model settings above through `PUT /api/settings/models` (`src/main/kotlin/studio/keys/routes/ModelRoutes.kt`).
- A change applies from the next model call; an accepted job keeps what it was built with.
- A name set by the environment wins: 409 `setting_from_environment`. The settings file is locked as for keys.
- Model names come from the provider's list, fetched with the saved key on open or **Refresh**, cached five minutes. The default and the model in use always appear.
- With both keys set, a design or picture request can name the provider (`provider`).

## With no key

- A placeholder generator draws a striped gradient; a campaign uses a standard design (`src/main/kotlin/studio/keys/ProviderService.kt` : `providers`, `src/main/kotlin/pipeline/generate/placeholder/PlaceholderImageGenerator.kt`).
- A creative with a stand-in picture is "To fix" in review and cannot be approved.
- A product with no picture and no provider is refused with a clear sentence (`src/main/kotlin/studio/production/PipelineRunner.kt` : `plan`).

## Photoroom

- **Key:** `PHOTOROOM_API_KEY`, set in the Photoroom section of Settings.
- **Check:** `GET https://image-api.photoroom.com/v2/account` reports images left, uses none (`src/main/kotlin/studio/keys/KeyCheck.kt` : `checkKey`).
- **Sent:** `POST https://sdk.photoroom.com/v1/segment`, only on a click of **Separate with Photoroom** (flat picture the studio cannot cut out) or **Cut out with Photoroom** (beside a refusal of the studio's cut-out). Never automatic, batched or in the background. Each cut-out costs one account image; a refusal costs none.
- **Kept:** the photograph goes re-encoded, without file name or metadata. The studio keeps only Photoroom's outline, applied to the photograph's own pixels (`src/main/kotlin/studio/picture/photoroom/PhotoroomCutout.kt` : `cutOut`).
- **Several things:** The studio keeps everything Photoroom returns and warns; the product's card offers **Keep only the largest**, a new cut-out of the biggest one. Whatever touches it in the outline stays.
- **Gemini:** with **Separate with Photoroom** and a Gemini key, the photograph also goes to Gemini to draw the backdrop.
- **Retention:** Photoroom says it keeps no processed images (https://docs.photoroom.com/getting-started/frequently-asked-questions.md).
