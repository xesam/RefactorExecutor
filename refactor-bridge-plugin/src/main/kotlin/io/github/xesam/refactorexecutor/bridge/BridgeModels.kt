package io.github.xesam.refactorexecutor.bridge

data class BridgeRequest(
    val version: String,
    val action: String,
    val mode: String,
    val operation: Map<String, Any?>
)

data class BridgeError(
    val code: String,
    val message: String,
    val details: Map<String, Any?> = emptyMap()
)

data class BridgeResponse(
    val status: String,
    val changed_files: Int? = null,
    val diff_summary: List<String>? = null,
    val warnings: List<String>? = null,
    val error: BridgeError? = null
)

