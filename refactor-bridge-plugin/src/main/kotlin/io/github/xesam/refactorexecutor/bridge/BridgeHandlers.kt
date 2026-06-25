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

class ConvertJavaToKotlinHandler(private val gateway: PsiRefactorGateway) : BridgeOperationHandler {
    override fun execute(request: BridgeRequest): BridgeResponse {
        val params = request.requiredParamsObject()
        val classFqn = params.optionalStringParam("class_fqn")
        val packageName = params.optionalStringParam("package_name")
        val includeSubpackages = params.strictBooleanParamOrDefault(
            key = "include_subpackages",
            defaultValue = true,
            operationType = request.operation["type"]
        )

        if (classFqn.isNotEmpty() && packageName.isNotEmpty()) {
            throw BridgeFailure(
                code = "INVALID_PARAMETERS",
                message = "convert_java_to_kotlin params cannot include both class_fqn and package_name.",
                details = mapOf("operation_type" to request.operation["type"])
            )
        }
        if (classFqn.isEmpty() && packageName.isEmpty()) {
            throw BridgeFailure(
                code = "INVALID_PARAMETERS",
                message = "convert_java_to_kotlin params must include either class_fqn or package_name.",
                details = mapOf("operation_type" to request.operation["type"])
            )
        }
        if (classFqn.isNotEmpty() && params.containsKey("include_subpackages")) {
            throw BridgeFailure(
                code = "INVALID_PARAMETERS",
                message = "convert_java_to_kotlin params cannot include include_subpackages with class_fqn.",
                details = mapOf("operation_type" to request.operation["type"])
            )
        }

        val outcome = gateway.convertJavaToKotlin(request.mode, classFqn, packageName, includeSubpackages)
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

private fun BridgeRequest.requiredParamsObject(): Map<*, *> {
    return operation["params"] as? Map<*, *> ?: throw BridgeFailure(
        code = "INVALID_PARAMETERS",
        message = "Missing params object in operation.",
        details = mapOf("operation_type" to operation["type"])
    )
}

private fun BridgeRequest.requiredStringParam(key: String): String {
    val params = requiredParamsObject()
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

private fun Map<*, *>.optionalStringParam(key: String): String = this[key]?.toString()?.trim().orEmpty()

private fun Map<*, *>.strictBooleanParamOrDefault(
    key: String,
    defaultValue: Boolean,
    operationType: Any?
): Boolean {
    if (!containsKey(key)) {
        return defaultValue
    }
    val rawValue = this[key]
    if (rawValue is Boolean) {
        return rawValue
    }
    throw BridgeFailure(
        code = "INVALID_PARAMETERS",
        message = "Parameter must be a boolean.",
        details = mapOf(
            "key" to key,
            "operation_type" to operationType,
            "actual_type" to (rawValue?.let { it::class.simpleName } ?: "null")
        )
    )
}
