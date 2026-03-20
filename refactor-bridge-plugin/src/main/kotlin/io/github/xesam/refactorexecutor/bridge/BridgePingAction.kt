package io.github.xesam.refactorexecutor.bridge

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.components.service

class BridgePingAction : AnAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val message = service<BridgeService>().ping()
        NotificationGroupManager.getInstance()
            .getNotificationGroup("RefactorExecutorBridge")
            .createNotification(message, NotificationType.INFORMATION)
            .notify(e.project)
    }
}

