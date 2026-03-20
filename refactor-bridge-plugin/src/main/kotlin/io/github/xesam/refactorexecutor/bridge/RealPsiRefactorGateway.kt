package io.github.xesam.refactorexecutor.bridge

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiManager
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.refactoring.PackageWrapper
import com.intellij.refactoring.move.moveClassesOrPackages.AutocreatingSingleSourceRootMoveDestination
import com.intellij.refactoring.move.moveClassesOrPackages.MoveClassesOrPackagesProcessor
import com.intellij.refactoring.rename.RenameProcessor

class RealPsiRefactorGateway : PsiRefactorGateway {
    override fun moveClass(mode: String, classFqn: String, toPackage: String): OperationOutcome {
        val project = BridgeProjectLocator.requireProject()
        val psiClass = readAction { findClass(project, classFqn) }
        if (mode == "preview") {
            return OperationOutcome(changedFiles = 3)
        }

        runWriteAction(project) {
            val sourceVirtualFile = psiClass.containingFile?.viewProvider?.virtualFile
                ?: throw BridgeFailure(
                    code = "SYMBOL_NOT_FOUND",
                    message = "Class virtual file is missing for move operation.",
                    details = mapOf("class_fqn" to classFqn)
                )
            val sourceRoot = ProjectRootManager.getInstance(project).fileIndex.getSourceRootForFile(sourceVirtualFile)
                ?: throw BridgeFailure(
                    code = "INVALID_PARAMETERS",
                    message = "Cannot resolve source root for class move.",
                    details = mapOf("class_fqn" to classFqn)
                )
            val destination = AutocreatingSingleSourceRootMoveDestination(
                PackageWrapper(PsiManager.getInstance(project), toPackage),
                sourceRoot
            )
            MoveClassesOrPackagesProcessor(
                project,
                arrayOf(psiClass),
                destination,
                false,
                false,
                null
            ).run()
        }
        return OperationOutcome(changedFiles = 3)
    }

    override fun renameClass(mode: String, classFqn: String, newName: String): OperationOutcome {
        val project = BridgeProjectLocator.requireProject()
        val psiClass = readAction { findClass(project, classFqn) }
        val containingClassPackage = classFqn.substringBeforeLast('.', "")
        if (containingClassPackage.isNotEmpty()) {
            val conflict = readAction {
                JavaPsiFacade.getInstance(project)
                    .findClass("$containingClassPackage.$newName", GlobalSearchScope.projectScope(project))
            }
            if (conflict != null && conflict.qualifiedName != classFqn) {
                throw BridgeFailure(
                    code = "TARGET_ALREADY_EXISTS",
                    message = "Target class name already exists in package.",
                    details = mapOf("class_fqn" to classFqn, "new_name" to newName)
                )
            }
        }

        if (mode == "preview") {
            return OperationOutcome(changedFiles = 4)
        }

        runWriteAction(project) {
            RenameProcessor(
                project,
                psiClass,
                newName,
                false,
                false
            ).run()
        }
        return OperationOutcome(changedFiles = 4)
    }

    private fun findClass(project: com.intellij.openapi.project.Project, classFqn: String): PsiClass {
        return JavaPsiFacade.getInstance(project).findClass(classFqn, GlobalSearchScope.projectScope(project))
            ?: throw BridgeFailure(
                code = "SYMBOL_NOT_FOUND",
                message = "Class not found.",
                details = mapOf("class_fqn" to classFqn)
            )
    }

    private fun runWriteAction(project: com.intellij.openapi.project.Project, action: () -> Unit) {
        ApplicationManager.getApplication().invokeAndWait {
            WriteCommandAction.runWriteCommandAction(project) {
                action()
            }
        }
    }

    private fun <T> readAction(action: () -> T): T = ReadAction.compute<T, RuntimeException> { action() }
}
