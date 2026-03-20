package io.github.xesam.refactorexecutor.bridge

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class BridgeDaemonService {
    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()
    private var serverSocket: ServerSocket? = null
    private var port: Int = 17321

    fun start(requestedPort: Int = 17321): String {
        if (running.get()) {
            return "already_running:$port"
        }
        val socket = ServerSocket(requestedPort)
        socket.reuseAddress = true
        serverSocket = socket
        port = socket.localPort
        running.set(true)
        executor.execute {
            while (running.get()) {
                val client = try {
                    socket.accept()
                } catch (_: SocketException) {
                    break
                } catch (_: Throwable) {
                    break
                }
                executor.execute { handleClient(client) }
            }
        }
        return "started:$port"
    }

    fun stop(): String {
        if (!running.get()) {
            return "already_stopped"
        }
        running.set(false)
        serverSocket?.close()
        serverSocket = null
        return "stopped"
    }

    fun status(): String = if (running.get()) "running:$port" else "stopped"

    private fun handleClient(client: java.net.Socket) {
        client.use { sock ->
            val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
            val writer = PrintWriter(sock.getOutputStream(), true)
            val raw = reader.readLine().orEmpty().trim()
            if (raw.isEmpty()) {
                writer.println(
                    BridgeJson.toJson(
                        BridgeResponse(
                            status = "failed",
                            error = BridgeError(code = "INVALID_PARAMETERS", message = "Empty bridge request.")
                        )
                    )
                )
                return
            }
            val response = try {
                val request = BridgeJson.parseRequest(raw)
                BridgeOperationRouter().execute(request)
            } catch (e: Throwable) {
                BridgeErrorMapper.toResponse(e)
            }
            writer.println(BridgeJson.toJson(response))
        }
    }
}

