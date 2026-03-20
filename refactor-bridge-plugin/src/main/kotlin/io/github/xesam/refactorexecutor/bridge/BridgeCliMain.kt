package io.github.xesam.refactorexecutor.bridge

import java.io.BufferedReader
import java.io.InputStreamReader

object BridgeCliMain {
    @JvmStatic
    fun main(args: Array<String>) {
        val raw = BufferedReader(InputStreamReader(System.`in`)).readText().trim()
        if (raw.isEmpty()) {
            val error = BridgeResponse(
                status = "failed",
                error = BridgeError(
                    code = "INVALID_PARAMETERS",
                    message = "Empty bridge request."
                )
            )
            println(BridgeJson.toJson(error))
            return
        }

        val request = try {
            BridgeJson.parseRequest(raw)
        } catch (e: Exception) {
            val error = BridgeResponse(
                status = "failed",
                error = BridgeError(
                    code = "INVALID_PARAMETERS",
                    message = e.message ?: "Invalid request."
                )
            )
            println(BridgeJson.toJson(error))
            return
        }

        val response = BridgeOperationRouter().execute(request)
        println(BridgeJson.toJson(response))
    }
}

