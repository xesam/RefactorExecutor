package io.github.xesam.refactorexecutor.bridge

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.components.service

class BridgeDaemonStatusAction : AnAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val message = service<BridgeDaemonService>().status()
        NotificationGroupManager.getInstance()
            .getNotificationGroup("RefactorExecutorBridge")
            .createNotification("Bridge daemon $message", NotificationType.INFORMATION)
            .notify(e.project)
    }
}

