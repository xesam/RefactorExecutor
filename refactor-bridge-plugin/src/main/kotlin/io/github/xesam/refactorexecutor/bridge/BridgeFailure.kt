package io.github.xesam.refactorexecutor.bridge

class BridgeFailure(
    val code: String,
    override val message: String,
    val details: Map<String, Any?> = emptyMap()
) : RuntimeException(message)

