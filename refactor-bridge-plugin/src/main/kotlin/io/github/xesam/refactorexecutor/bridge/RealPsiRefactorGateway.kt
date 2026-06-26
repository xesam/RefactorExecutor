package io.github.xesam.refactorexecutor.bridge

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiPackage
import com.intellij.psi.PsiManager
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.refactoring.PackageWrapper
import com.intellij.refactoring.move.moveClassesOrPackages.AutocreatingSingleSourceRootMoveDestination
import com.intellij.refactoring.move.moveClassesOrPackages.MoveClassesOrPackagesProcessor
import com.intellij.refactoring.rename.RenameProcessor

class RealPsiRefactorGateway : PsiRefactorGateway {
    private data class PackageConversionTargets(
        val files: List<PsiFile>,
        val classNames: List<String>
    )

    override fun moveClass(mode: String, classFqn: String, toPackage: String): OperationOutcome {
        val project = BridgeProjectLocator.requireProject()
        val psiClass = readAction(project) { findClass(project, classFqn) }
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
        val psiClass = readAction(project) { findClass(project, classFqn) }
        val containingClassPackage = classFqn.substringBeforeLast('.', "")
        if (containingClassPackage.isNotEmpty()) {
            val conflict = readAction(project) {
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

    override fun convertJavaToKotlin(
        mode: String,
        classFqn: String,
        packageName: String,
        includeSubpackages: Boolean
    ): OperationOutcome {
        if (classFqn.isBlank() == packageName.isBlank()) {
            throw BridgeFailure(
                code = "INVALID_PARAMETERS",
                message = "Exactly one of class_fqn or package_name is required.",
                details = mapOf("class_fqn" to classFqn, "package_name" to packageName)
            )
        }

        val project = BridgeProjectLocator.requireProject()
        if (classFqn.isNotBlank()) {
            val psiClass = readAction(project) { findClass(project, classFqn) }
            readAction(project) { requireJavaConvertibleClass(psiClass, classFqn) }
            val targetFqn = psiClass.qualifiedName ?: classFqn
            if (mode == "preview") {
                return OperationOutcome(
                    changedFiles = 1,
                    diffSummary = listOf("Convert Java class to Kotlin: $targetFqn")
                )
            }
            throw convertJavaToKotlinUnavailable(mode, targetFqn, "", false)
        }

        val targets = readAction(project) { findPackageTargets(project, packageName, includeSubpackages) }
        if (mode == "preview") {
            val scopeSuffix = if (includeSubpackages) " (including subpackages)" else ""
            val listedTargets = targets.classNames.take(20)
            val truncatedCount = targets.classNames.size - listedTargets.size
            return OperationOutcome(
                changedFiles = targets.files.size,
                diffSummary = listOf(
                    "Convert Java classes under package $packageName$scopeSuffix",
                    "Target file count: ${targets.files.size}",
                    "Targets: ${listedTargets.joinToString(", ")}" +
                        if (truncatedCount > 0) ", ... (+$truncatedCount more classes)" else ""
                ),
                warnings = listOf(
                    "Package conversion preview is summary-only; no text diffs are provided."
                )
            )
        }
        throw convertJavaToKotlinUnavailable(mode, "", packageName, includeSubpackages)
    }

    private fun findClass(project: com.intellij.openapi.project.Project, classFqn: String): PsiClass {
        return JavaPsiFacade.getInstance(project).findClass(classFqn, GlobalSearchScope.projectScope(project))
            ?: throw BridgeFailure(
                code = "SYMBOL_NOT_FOUND",
                message = "Class not found.",
                details = mapOf("class_fqn" to classFqn)
            )
    }

    private fun requireJavaConvertibleClass(psiClass: PsiClass, classFqn: String) {
        val containingFile = psiClass.containingFile
        val fileExtension = containingFile?.virtualFile?.extension
        if (isKotlinSourceFile(containingFile, fileExtension)) {
            throw BridgeFailure(
                code = "TARGET_ALREADY_KOTLIN",
                message = "Class is already backed by a Kotlin source file.",
                details = mapOf(
                    "class_fqn" to classFqn,
                    "file_extension" to fileExtension,
                    "language" to containingFile?.language?.id
                )
            )
        }
        if (!fileExtension.equals("java", ignoreCase = true)) {
            throw BridgeFailure(
                code = "TARGET_NOT_JAVA",
                message = "Class is not backed by a convertible Java source file.",
                details = mapOf(
                    "class_fqn" to classFqn,
                    "file_extension" to fileExtension,
                    "language" to containingFile?.language?.id
                )
            )
        }
    }

    private fun findPackageTargets(
        project: com.intellij.openapi.project.Project,
        packageName: String,
        includeSubpackages: Boolean
    ): PackageConversionTargets {
        val scope = GlobalSearchScope.projectScope(project)
        val psiPackage = JavaPsiFacade.getInstance(project).findPackage(packageName)
            ?: throw BridgeFailure(
                code = "TARGET_NOT_FOUND",
                message = "Package not found.",
                details = mapOf("package_name" to packageName)
            )
        val targetFiles = linkedMapOf<String, PsiFile>()
        val targetClasses = linkedSetOf<String>()
        val kotlinClasses = linkedSetOf<String>()
        collectPackageTargets(psiPackage, scope, includeSubpackages, targetFiles, targetClasses, kotlinClasses)
        if (targetFiles.isEmpty()) {
            if (kotlinClasses.isNotEmpty()) {
                val listedKotlinTargets = kotlinClasses.toList().sorted()
                throw BridgeFailure(
                    code = "TARGET_ALREADY_KOTLIN",
                    message = "Package already contains Kotlin classes and no convertible Java classes were found.",
                    details = mapOf(
                        "package_name" to packageName,
                        "include_subpackages" to includeSubpackages,
                        "kotlin_target_count" to listedKotlinTargets.size,
                        "kotlin_targets" to listedKotlinTargets.take(20)
                    )
                )
            }
            throw BridgeFailure(
                code = "PACKAGE_EMPTY",
                message = "Package does not contain convertible Java classes.",
                details = mapOf("package_name" to packageName)
            )
        }
        return PackageConversionTargets(
            files = targetFiles.entries.sortedBy { it.key }.map { it.value },
            classNames = targetClasses.toList().sorted()
        )
    }

    private fun collectPackageTargets(
        psiPackage: PsiPackage,
        scope: GlobalSearchScope,
        includeSubpackages: Boolean,
        targetFiles: MutableMap<String, PsiFile>,
        targetClasses: MutableSet<String>,
        kotlinClasses: MutableSet<String>
    ) {
        psiPackage.getClasses(scope)
            .sortedBy { it.qualifiedName ?: it.name ?: "" }
            .forEach { psiClass ->
                val containingFile = psiClass.containingFile ?: return@forEach
                val virtualFile = containingFile.virtualFile ?: return@forEach
                if (isKotlinSourceFile(containingFile, virtualFile.extension)) {
                    psiClass.qualifiedName?.let { kotlinClasses += it }
                    return@forEach
                }
                if (!virtualFile.extension.equals("java", ignoreCase = true)) {
                    return@forEach
                }
                targetFiles.putIfAbsent(virtualFile.path, containingFile)
                psiClass.qualifiedName?.let { targetClasses += it }
            }
        if (!includeSubpackages) {
            return
        }
        psiPackage.getSubPackages(scope)
            .sortedBy { it.qualifiedName }
            .forEach { child ->
            collectPackageTargets(child, scope, true, targetFiles, targetClasses, kotlinClasses)
        }
    }

    private fun isKotlinSourceFile(file: PsiFile?, fileExtension: String?): Boolean {
        return fileExtension.equals("kt", ignoreCase = true) ||
            file?.language?.id.equals("kotlin", ignoreCase = true)
    }

    private fun convertJavaToKotlinUnavailable(
        mode: String,
        classFqn: String,
        packageName: String,
        includeSubpackages: Boolean
    ): BridgeFailure {
        return BridgeFailure(
            code = "IDE_API_UNAVAILABLE",
            message = "convert_java_to_kotlin is not wired to IntelliJ conversion APIs yet.",
            details = mapOf(
                "mode" to mode,
                "class_fqn" to classFqn,
                "package_name" to packageName,
                "include_subpackages" to includeSubpackages
            )
        )
    }

    private fun runWriteAction(project: com.intellij.openapi.project.Project, action: () -> Unit) {
        ApplicationManager.getApplication().invokeAndWait {
            WriteCommandAction.runWriteCommandAction(project) {
                action()
            }
        }
    }

    private fun <T> readAction(project: com.intellij.openapi.project.Project, action: () -> T): T {
        return DumbService.getInstance(project).runReadActionInSmartMode(
            com.intellij.openapi.util.Computable<T> {
                ReadAction.compute<T, RuntimeException> { action() }
            }
        )
    }
}
