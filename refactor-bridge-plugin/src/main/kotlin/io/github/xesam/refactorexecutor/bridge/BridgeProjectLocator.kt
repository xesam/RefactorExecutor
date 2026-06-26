package io.github.xesam.refactorexecutor.bridge

import com.intellij.ide.impl.ProjectUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager

object BridgeProjectLocator {
    fun requireProject(): Project {
        val activeProject = ProjectUtil.getActiveProject()
        val project = when {
            activeProject != null && !activeProject.isDisposed -> activeProject
            else -> ProjectManager.getInstance().openProjects.lastOrNull { !it.isDisposed }
        }
        if (project == null) {
            throw BridgeFailure(
                code = "IDE_API_UNAVAILABLE",
                message = "No open project available for bridge execution."
            )
        }
        return project
    }
}
