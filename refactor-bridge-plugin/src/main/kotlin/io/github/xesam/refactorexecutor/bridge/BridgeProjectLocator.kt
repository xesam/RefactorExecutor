package io.github.xesam.refactorexecutor.bridge

import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager

object BridgeProjectLocator {
    fun requireProject(): Project {
        val project = ProjectManager.getInstance().openProjects.firstOrNull { !it.isDisposed }
        if (project == null) {
            throw BridgeFailure(
                code = "IDE_API_UNAVAILABLE",
                message = "No open project available for bridge execution."
            )
        }
        return project
    }
}

