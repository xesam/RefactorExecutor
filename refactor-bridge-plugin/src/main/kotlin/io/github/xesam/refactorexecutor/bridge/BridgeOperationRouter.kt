package io.github.xesam.refactorexecutor.bridge

class BridgeOperationRouter(
    psiGateway: PsiRefactorGateway = RealPsiRefactorGateway(),
    resourceGateway: ResourceRefactorGateway = RealResourceRefactorGateway()
) {
    private val handlers: Map<String, BridgeOperationHandler> = mapOf(
        "move_class" to MoveClassHandler(psiGateway),
        "rename_class" to RenameClassHandler(psiGateway),
        "convert_java_to_kotlin" to ConvertJavaToKotlinHandler(psiGateway),
        "rename_resource" to RenameResourceHandler(resourceGateway),
        "rename_id" to RenameIdHandler(resourceGateway)
    )

    fun execute(request: BridgeRequest): BridgeResponse {
        return try {
            validateRequest(request)
            val opType = request.operation["type"]?.toString().orEmpty()
            val handler = handlers[opType] ?: throw BridgeFailure(
                code = "UNSUPPORTED_OPERATION",
                message = "Operation type is not supported by bridge router.",
                details = mapOf("type" to opType)
            )
            handler.execute(request)
        } catch (e: Throwable) {
            BridgeErrorMapper.toResponse(e)
        }
    }

    private fun validateRequest(request: BridgeRequest) {
        if (request.version != "1.0") {
            throw BridgeFailure(
                code = "INVALID_PARAMETERS",
                message = "Unsupported protocol version.",
                details = mapOf("version" to request.version)
            )
        }
        if (request.action != "execute_operation") {
            throw BridgeFailure(
                code = "INVALID_PARAMETERS",
                message = "Unsupported action.",
                details = mapOf("action" to request.action)
            )
        }
        if (request.mode != "preview" && request.mode != "apply") {
            throw BridgeFailure(
                code = "INVALID_PARAMETERS",
                message = "Unsupported mode.",
                details = mapOf("mode" to request.mode)
            )
        }
    }
}
