package io.github.xesam.refactorexecutor.bridge

import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.StartupActivity

class BridgeStartupActivity : StartupActivity.DumbAware {
    override fun runActivity(project: Project) {
        // Auto-start daemon for option-1 workflow; start() is idempotent.
        service<BridgeDaemonService>().start()
    }
}

