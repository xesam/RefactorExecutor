package io.github.xesam.refactorexecutor.bridge

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.components.service

class BridgeRunRequestAction : AnAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val request = BridgeRequest(
            version = "1.0",
            action = "execute_operation",
            mode = "preview",
            operation = mapOf(
                "type" to "move_class",
                "engine" to "psi",
                "params" to mapOf(
                    "class_fqn" to "com.example.Foo",
                    "to_package" to "com.example.bar"
                )
            )
        )
        val response = service<BridgeService>().execute(request)
        val text = "${response.status}: ${response.error?.code ?: "ok"}"
        NotificationGroupManager.getInstance()
            .getNotificationGroup("RefactorExecutorBridge")
            .createNotification(text, NotificationType.INFORMATION)
            .notify(e.project)
    }
}

