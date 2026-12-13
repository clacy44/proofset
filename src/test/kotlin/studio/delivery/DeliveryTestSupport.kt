package io.github.clacy44.creative.studio.delivery

/** A webhook address on a host that does not exist: made up for the tests, never a real one. */
const val TEST_ADDRESS = "https://hook.example.test/hooks/q7Vd3mXk9TzR2wLp5NbY8sHc"

/** The path of [TEST_ADDRESS] without its leading slash: the part of the address that is secret. */
const val TEST_TOKEN = "hooks/q7Vd3mXk9TzR2wLp5NbY8sHc"

/** A webhook key made up for the tests, random-looking and never a real one. */
const val TEST_HOOK_KEY = "Vq7mT3xK9pLz2wRb8NcY5dHs"

/** A second address, on a port that is not the scheme's default, to replace [TEST_ADDRESS] with. */
const val TEST_ADDRESS_TWO = "https://relay.example.test:8443/other/Bn4kP8zQw2xE6rTy1uHj9cLa"

/** The path of [TEST_ADDRESS_TWO] without its leading slash. */
const val TEST_TOKEN_TWO = "other/Bn4kP8zQw2xE6rTy1uHj9cLa"

/** A second webhook key made up for the tests. */
const val TEST_HOOK_KEY_TWO = "Xe5nR2vK8yMt4pQz7wDb3hGs"
