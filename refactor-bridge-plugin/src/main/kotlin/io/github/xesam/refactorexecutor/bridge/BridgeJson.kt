package io.github.xesam.refactorexecutor.bridge

import com.google.gson.Gson
import com.google.gson.JsonSyntaxException

object BridgeJson {
    private val gson = Gson()

    fun parseRequest(raw: String): BridgeRequest {
        return try {
            gson.fromJson(raw, BridgeRequest::class.java)
        } catch (e: JsonSyntaxException) {
            throw IllegalArgumentException("Invalid request JSON: ${e.message}", e)
        }
    }

    fun toJson(response: BridgeResponse): String = gson.toJson(response)
}

