package io.github.clacy44.creative.pipeline.generate.photoroom

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The setting that holds the Photoroom key, in the settings file and the environment. */
const val PHOTOROOM_KEY_SETTING = "PHOTOROOM_API_KEY"

/** The header that carries the Photoroom key. */
const val PHOTOROOM_KEY_HEADER = "x-api-key"

/** The address of Photoroom's background removal. */
const val PHOTOROOM_SEGMENT_URL = "https://sdk.photoroom.com/v1/segment"

/** The address of Photoroom's account, which a key check reads: it says what the key may do and uses no image. */
const val PHOTOROOM_ACCOUNT_URL = "https://image-api.photoroom.com/v2/account"

/** The most pixels Photoroom takes on the widest side of a picture. */
const val PHOTOROOM_MAX_SIDE = 6000

/** The most pixels in all that Photoroom recommends for a picture: 25 megapixels. */
const val PHOTOROOM_MAX_PIXELS = 25_000_000L

/** The most bytes of a picture that Photoroom takes: 50 MB. */
const val PHOTOROOM_MAX_BYTES = 50L * 1024 * 1024

/** How long one request to Photoroom may take in all. The service documents no limit of its own. */
val PHOTOROOM_CALL_TIMEOUT: Duration = 60.seconds

/** The name of Photoroom in the shared reply cap and in failures. */
internal const val PHOTOROOM = "Photoroom"
