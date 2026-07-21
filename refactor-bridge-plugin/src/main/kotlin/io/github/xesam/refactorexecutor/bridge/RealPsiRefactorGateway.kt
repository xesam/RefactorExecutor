package io.github.xesam.refactorexecutor.bridge

import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionPlaces
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.actionSystem.PlatformDataKeys
import com.intellij.openapi.actionSystem.Presentation
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiFile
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
            return OperationOutcome(
                changedFiles = 3,
                warnings = listOf(PREVIEW_ESTIMATE_WARNING)
            )
        }

        val changed = runWriteActionWithChangeTracking(project) {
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
        return OperationOutcome(
            changedFiles = changed,
            warnings = changedFileWarnings(changed)
        )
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
            return OperationOutcome(
                changedFiles = 4,
                warnings = listOf(PREVIEW_ESTIMATE_WARNING)
            )
        }

        val changed = runWriteActionWithChangeTracking(project) {
            RenameProcessor(
                project,
                psiClass,
                newName,
                false,
                false
            ).run()
        }
        return OperationOutcome(
            changedFiles = changed,
            warnings = changedFileWarnings(changed)
        )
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
            val psiFile = readAction(project) {
                psiClass.containingFile ?: throw BridgeFailure(
                    code = "SYMBOL_NOT_FOUND",
                    message = "Class source file is missing for conversion.",
                    details = mapOf("class_fqn" to classFqn)
                )
            }
            val converted = runInEdt { convertJavaFileToKotlin(project, psiFile) }
            if (!converted) {
                throw BridgeFailure(
                    code = "IDE_API_UNAVAILABLE",
                    message = "Java-to-Kotlin conversion did not produce a Kotlin file. The Kotlin plugin may be missing, disabled, or required interactive confirmation.",
                    details = mapOf("class_fqn" to classFqn, "action_id" to KOTLIN_JAVA_TO_KOTLIN_ACTION_ID)
                )
            }
            return OperationOutcome(
                changedFiles = 1,
                diffSummary = listOf("Convert Java class to Kotlin: $targetFqn"),
                warnings = CONVERSION_WARNINGS
            )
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

        val javaFiles = targets.files.mapNotNull { it.virtualFile }
        if (javaFiles.isEmpty()) {
            throw BridgeFailure(
                code = "PACKAGE_EMPTY",
                message = "No convertible Java source files resolved for package conversion.",
                details = mapOf("package_name" to packageName)
            )
        }
        var converted = 0
        val convertedNames = mutableListOf<String>()
        for (virtualFile in javaFiles) {
            val psiFile = readAction(project) { PsiManager.getInstance(project).findFile(virtualFile) } ?: continue
            val ok = runInEdt { convertJavaFileToKotlin(project, psiFile) }
            if (ok) {
                converted++
                convertedNames += virtualFile.nameWithoutExtension
            }
        }
        val warnings = CONVERSION_WARNINGS.toMutableList()
        val skipped = javaFiles.size - converted
        if (skipped > 0) {
            warnings += "$skipped of ${javaFiles.size} file(s) were not converted; see IDE / Kotlin plugin status for details."
        }
        return OperationOutcome(
            changedFiles = converted,
            diffSummary = listOf(
                "Converted $converted Java file(s) to Kotlin under package $packageName",
                "Files: ${convertedNames.take(20).joinToString(", ")}" +
                    if (convertedNames.size > 20) ", ... (+${convertedNames.size - 20} more)" else ""
            ),
            warnings = warnings
        )
    }

    private fun findClass(project: Project, classFqn: String): PsiClass {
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
        project: Project,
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
        psiPackage: com.intellij.psi.PsiPackage,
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

    /**
     * Drive the Kotlin plugin's "Convert Java to Kotlin" action on a single Java file.
     *
     * The conversion action is owned by the Kotlin plugin (`org.jetbrains.kotlin`),
     * declared as an optional dependency in plugin.xml. We resolve it by action id so
     * the plugin compiles without a hard Kotlin-plugin dependency and degrades to
     * `IDE_API_UNAVAILABLE` when the Kotlin plugin is absent.
     *
     * Returns true when a `.kt` sibling file is produced for the source `.java` file.
     */
    private fun convertJavaFileToKotlin(project: Project, psiFile: PsiFile): Boolean {
        val virtualFile = psiFile.virtualFile ?: return false
        val actionManager = ActionManager.getInstance()
        val action = actionManager.getAction(KOTLIN_JAVA_TO_KOTLIN_ACTION_ID)
            ?: throw BridgeFailure(
                code = "IDE_API_UNAVAILABLE",
                message = "Kotlin plugin is not available; install/enable the Kotlin plugin to convert Java to Kotlin.",
                details = mapOf(
                    "action_id" to KOTLIN_JAVA_TO_KOTLIN_ACTION_ID,
                    "file" to virtualFile.path
                )
            )

        val fileEditorManager = FileEditorManager.getInstance(project)
        val editors = fileEditorManager.openFile(virtualFile, true)
        val textEditor = editors.firstOrNull() as? TextEditor
        val editor = textEditor?.editor
        val contextComponent = editor?.contentComponent

        val dataContext = DataContext { dataId ->
            when {
                CommonDataKeys.PROJECT.`is`(dataId) -> project
                CommonDataKeys.PSI_FILE.`is`(dataId) -> psiFile
                CommonDataKeys.VIRTUAL_FILE.`is`(dataId) -> virtualFile
                CommonDataKeys.EDITOR.`is`(dataId) -> editor
                PlatformDataKeys.CONTEXT_COMPONENT.`is`(dataId) -> contextComponent
                else -> null
            }
        }
        val event = AnActionEvent.createFromDataContext(
            ActionPlaces.ACTION_SEARCH,
            Presentation(),
            dataContext
        )
        try {
            action.beforeActionPerformedUpdate(event)
            if (!event.presentation.isEnabled) {
                throw BridgeFailure(
                    code = "IDE_API_UNAVAILABLE",
                    message = "Kotlin conversion action is not enabled for this Java file.",
                    details = mapOf(
                        "file" to virtualFile.path,
                        "action_id" to KOTLIN_JAVA_TO_KOTLIN_ACTION_ID
                    )
                )
            }
            action.actionPerformed(event)
        } catch (e: Throwable) {
            throw BridgeFailure(
                code = "IDE_API_UNAVAILABLE",
                message = "Kotlin Java-to-Kotlin conversion action failed: ${e.message}.",
                details = mapOf(
                    "file" to virtualFile.path,
                    "action_id" to KOTLIN_JAVA_TO_KOTLIN_ACTION_ID,
                    "error" to (e.message ?: e.javaClass.simpleName)
                )
            )
        }
        return virtualFile.parent?.findChild("${virtualFile.nameWithoutExtension}.kt") != null
    }

    private fun runWriteAction(project: Project, action: () -> Unit) {
        ApplicationManager.getApplication().invokeAndWait {
            WriteCommandAction.runWriteCommandAction(project) {
                action()
            }
        }
    }

    /**
     * Run a write action while observing VFS changes it triggers, returning the
     * number of project files that changed. Replaces the previous hardcoded
     * `changed_files` constants with a real (best-effort, synchronous-window) count.
     */
    private fun runWriteActionWithChangeTracking(project: Project, action: () -> Unit): Int {
        val connection = project.messageBus.connect()
        val collector = ChangedFileCollector(project)
        connection.subscribe(VirtualFileManager.VFS_CHANGES, collector)
        return try {
            runWriteAction(project) { action() }
            collector.count()
        } finally {
            connection.dispose()
        }
    }

    private fun <T> runInEdt(action: () -> T): T {
        val holder = arrayOfNulls<Any>(1)
        ApplicationManager.getApplication().invokeAndWait {
            holder[0] = action()
        }
        @Suppress("UNCHECKED_CAST")
        return holder[0] as T
    }

    private fun <T> readAction(project: Project, action: () -> T): T {
        return DumbService.getInstance(project).runReadActionInSmartMode(
            com.intellij.openapi.util.Computable<T> {
                ReadAction.compute<T, RuntimeException> { action() }
            }
        )
    }

    private fun changedFileWarnings(changed: Int): List<String> {
        return if (changed == 0) {
            listOf("No file changes were observed during apply; verify the result via VCS diff.")
        } else {
            emptyList()
        }
    }

    private class ChangedFileCollector(project: Project) : BulkFileListener {
        private val contentRootUrls: Set<String> =
            ProjectRootManager.getInstance(project).contentRoots.map { it.url }.toHashSet()
        private val changed = linkedSetOf<String>()

        override fun after(events: MutableList<out VFileEvent>) {
            for (event in events) {
                val file = event.file ?: continue
                if (contentRootUrls.isEmpty() || contentRootUrls.any { file.url.startsWith(it) }) {
                    changed.add(file.url)
                }
            }
        }

        fun count(): Int = changed.size
    }

    companion object {
        private const val KOTLIN_JAVA_TO_KOTLIN_ACTION_ID = "Kotlin.JavaToKotlin"
        private const val PREVIEW_ESTIMATE_WARNING =
            "Preview changed_files is a heuristic estimate; apply returns the actual observed count."
        private val CONVERSION_WARNINGS = listOf(
            "Conversion is driven by the Kotlin plugin's 'Convert Java to Kotlin' action; the IDE may prompt interactively."
        )
    }
}
