package io.github.xesam.refactorexecutor.bridge

object BridgeErrorMapper {
    fun toResponse(error: Throwable): BridgeResponse {
        return when (error) {
            is BridgeFailure -> BridgeResponse(
                status = "failed",
                error = BridgeError(
                    code = error.code,
                    message = error.message,
                    details = error.details
                )
            )
            else -> BridgeResponse(
                status = "failed",
                error = BridgeError(
                    code = "EXECUTOR_INTERNAL_ERROR",
                    message = error.message ?: "Unexpected bridge error.",
                    details = mapOf(
                        "exception_class" to error::class.java.name,
                        "cause" to (error.cause?.message ?: "")
                    )
                )
            )
        }
    }
}
