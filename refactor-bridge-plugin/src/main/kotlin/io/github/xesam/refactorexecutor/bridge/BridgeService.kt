package io.github.xesam.refactorexecutor.bridge

class BridgeService {
    private val router = BridgeOperationRouter()

    fun ping(): String = "bridge-service-ready"

    fun execute(request: BridgeRequest): BridgeResponse = router.execute(request)
}

