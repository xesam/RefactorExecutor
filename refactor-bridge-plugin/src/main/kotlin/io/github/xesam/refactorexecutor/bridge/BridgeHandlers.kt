package io.github.xesam.refactorexecutor.bridge

interface BridgeOperationHandler {
    fun execute(request: BridgeRequest): BridgeResponse
}

class MoveClassHandler(private val gateway: PsiRefactorGateway) : BridgeOperationHandler {
    override fun execute(request: BridgeRequest): BridgeResponse {
        val classFqn = request.requiredStringParam("class_fqn")
        val toPackage = request.requiredStringParam("to_package")
        val outcome = gateway.moveClass(request.mode, classFqn, toPackage)
        return BridgeResponse(
            status = "succeeded",
            changed_files = outcome.changedFiles,
            diff_summary = outcome.diffSummary,
            warnings = outcome.warnings
        )
    }
}

class RenameClassHandler(private val gateway: PsiRefactorGateway) : BridgeOperationHandler {
    override fun execute(request: BridgeRequest): BridgeResponse {
        val classFqn = request.requiredStringParam("class_fqn")
        val newName = request.requiredStringParam("new_name")
        val outcome = gateway.renameClass(request.mode, classFqn, newName)
        return BridgeResponse(
            status = "succeeded",
            changed_files = outcome.changedFiles,
            diff_summary = outcome.diffSummary,
            warnings = outcome.warnings
        )
    }
}

class RenameResourceHandler(private val gateway: ResourceRefactorGateway) : BridgeOperationHandler {
    override fun execute(request: BridgeRequest): BridgeResponse {
        val resourceType = request.requiredStringParam("resource_type")
        val oldName = request.requiredStringParam("old_name")
        val newName = request.requiredStringParam("new_name")
        val outcome = gateway.renameResource(request.mode, resourceType, oldName, newName)
        return BridgeResponse(
            status = "succeeded",
            changed_files = outcome.changedFiles,
            diff_summary = outcome.diffSummary,
            warnings = outcome.warnings
        )
    }
}

class RenameIdHandler(private val gateway: ResourceRefactorGateway) : BridgeOperationHandler {
    override fun execute(request: BridgeRequest): BridgeResponse {
        val oldName = request.requiredStringParam("old_name")
        val newName = request.requiredStringParam("new_name")
        val outcome = gateway.renameId(request.mode, oldName, newName)
        return BridgeResponse(
            status = "succeeded",
            changed_files = outcome.changedFiles,
            diff_summary = outcome.diffSummary,
            warnings = outcome.warnings
        )
    }
}

private fun BridgeRequest.requiredStringParam(key: String): String {
    val params = operation["params"] as? Map<*, *> ?: throw BridgeFailure(
        code = "INVALID_PARAMETERS",
        message = "Missing params object in operation.",
        details = mapOf("operation_type" to operation["type"])
    )
    val value = params[key]?.toString()?.trim().orEmpty()
    if (value.isEmpty()) {
        throw BridgeFailure(
            code = "INVALID_PARAMETERS",
            message = "Missing required parameter.",
            details = mapOf("key" to key, "operation_type" to operation["type"])
        )
    }
    return value
}
