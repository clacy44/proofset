package io.github.clacy44.creative.studio.keys.routes

/** The sentence [KeyRouteGuard] refuses a request from another page with, unless the route it guards names another. */
internal const val KEY_ROUTE_REFUSAL = "Keys can be changed only from the studio's own pages."

/** What a route that installs [KeyRouteGuard] may set: the [refusal] sentence of its 403. */
internal class KeyRouteGuardConfig {
    var refusal: String = KEY_ROUTE_REFUSAL
}
