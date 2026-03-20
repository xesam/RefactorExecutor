package io.github.xesam.refactorexecutor.bridge

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.xml.XmlAttribute
import com.intellij.psi.xml.XmlAttributeValue
import com.intellij.psi.xml.XmlFile
import com.intellij.psi.xml.XmlTag

class RealResourceRefactorGateway : ResourceRefactorGateway {
    private data class TokenReplacement(val oldToken: String, val newToken: String)

    override fun renameResource(mode: String, resourceType: String, oldName: String, newName: String): OperationOutcome {
        val project = BridgeProjectLocator.requireProject()
        val normalizedType = resourceType.trim().lowercase()
        return when (normalizedType) {
            "layout", "drawable" -> renameFileBackedResource(project, mode, normalizedType, oldName, newName)
            "string" -> renameStringResource(project, mode, oldName, newName)
            else -> throw BridgeFailure(
                code = "INVALID_PARAMETERS",
                message = "Unsupported resource type for rename_resource.",
                details = mapOf("resource_type" to resourceType)
            )
        }
    }

    override fun renameId(mode: String, oldName: String, newName: String): OperationOutcome {
        val project = BridgeProjectLocator.requireProject()
        val replacements = listOf(
            TokenReplacement("@+id/$oldName", "@+id/$newName"),
            TokenReplacement("@id/$oldName", "@id/$newName"),
            TokenReplacement("R.id.$oldName", "R.id.$newName")
        )
        val impacted = readAction { collectImpactedTextFiles(project, replacements) }
        if (impacted.isEmpty()) {
            throw BridgeFailure(
                code = "SYMBOL_NOT_FOUND",
                message = "ID symbol not found.",
                details = mapOf("old_name" to oldName)
            )
        }
        val conflict = readAction {
            collectImpactedTextFiles(project, listOf(TokenReplacement("@+id/$newName", "@+id/$newName"))).isNotEmpty()
        }
        if (conflict) {
            throw BridgeFailure(
                code = "TARGET_ALREADY_EXISTS",
                message = "Target ID already exists.",
                details = mapOf("old_name" to oldName, "new_name" to newName)
            )
        }

        if (mode == "preview") {
            return OperationOutcome(changedFiles = impacted.size)
        }

        val changed = runWriteAction(project) { applyTextReplacements(project, replacements) }
        return OperationOutcome(changedFiles = changed)
    }

    private fun renameFileBackedResource(
        project: Project,
        mode: String,
        resourceType: String,
        oldName: String,
        newName: String
    ): OperationOutcome {
        val files = readAction { findResourceFiles(project, resourceType, oldName) }
        if (files.isEmpty()) {
            throw BridgeFailure(
                code = "SYMBOL_NOT_FOUND",
                message = "Resource file not found.",
                details = mapOf("resource_type" to resourceType, "old_name" to oldName)
            )
        }
        readAction { ensureNoFileConflict(files, newName) }
        val replacements = listOf(
            TokenReplacement("R.$resourceType.$oldName.xml", "R.$resourceType.$newName"),
            TokenReplacement("R.$resourceType.`$oldName.xml`", "R.$resourceType.$newName"),
            TokenReplacement("R.$resourceType.$oldName", "R.$resourceType.$newName"),
            TokenReplacement("@$resourceType/$oldName", "@$resourceType/$newName"),
            TokenReplacement("@$resourceType/$oldName.xml", "@$resourceType/$newName")
        )
        val impactedByText = readAction { collectImpactedTextFiles(project, replacements) }
        val estimatedChangedFiles = files.mapNotNull { it.virtualFile.path }.toSet().size + impactedByText.size

        if (mode == "preview") {
            return OperationOutcome(changedFiles = estimatedChangedFiles)
        }

        val textChanged = runWriteAction(project) {
            files.forEach { file ->
                val virtualFile = file.virtualFile
                virtualFile.rename(this, buildTargetFileName(file.name, newName))
            }
            applyTextReplacements(project, replacements)
        }
        val changedFiles = files.mapNotNull { it.virtualFile.path }.toSet().size + textChanged
        return OperationOutcome(changedFiles = changedFiles)
    }

    private fun renameStringResource(project: Project, mode: String, oldName: String, newName: String): OperationOutcome {
        val declarations = readAction { findStringDeclarations(project, oldName) }
        if (declarations.isEmpty()) {
            throw BridgeFailure(
                code = "SYMBOL_NOT_FOUND",
                message = "String resource declaration not found.",
                details = mapOf("old_name" to oldName)
            )
        }
        val conflict = readAction { findStringDeclarations(project, newName).isNotEmpty() }
        if (conflict) {
            throw BridgeFailure(
                code = "TARGET_ALREADY_EXISTS",
                message = "Target string resource already exists.",
                details = mapOf("old_name" to oldName, "new_name" to newName)
            )
        }
        val replacements = listOf(
            TokenReplacement("R.string.$oldName", "R.string.$newName"),
            TokenReplacement("@string/$oldName", "@string/$newName"),
            TokenReplacement("name=\"$oldName\"", "name=\"$newName\"")
        )
        val impactedByText = readAction { collectImpactedTextFiles(project, replacements) }
        val estimatedChangedFiles = declarations.mapNotNull { it.containingFile?.virtualFile?.path }.toSet().size + impactedByText.size

        if (mode == "preview") {
            return OperationOutcome(changedFiles = estimatedChangedFiles)
        }

        val changed = runWriteAction(project) { applyTextReplacements(project, replacements) }
        return OperationOutcome(changedFiles = changed)
    }

    private fun findResourceFiles(project: Project, resourceType: String, resourceName: String): List<PsiFile> {
        val xml = FilenameIndex.getFilesByName(project, "$resourceName.xml", GlobalSearchScope.projectScope(project)).toList()
        val byPath = xml.filter { it.virtualFile.path.contains("/res/$resourceType") }
        if (byPath.isNotEmpty()) {
            return byPath
        }
        val psiManager = com.intellij.psi.PsiManager.getInstance(project)
        val scope = GlobalSearchScope.projectScope(project)
        val extensions = listOf("png", "webp", "jpg", "jpeg", "gif", "xml")
        return extensions.flatMap { ext ->
            FilenameIndex.getAllFilesByExt(project, ext, scope)
        }
            .distinctBy { it.path }
            .filter { virtualFile ->
                !virtualFile.isDirectory &&
                    virtualFile.nameWithoutExtension == resourceName &&
                    virtualFile.path.contains("/res/$resourceType")
            }
            .mapNotNull { virtualFile -> psiManager.findFile(virtualFile) }
    }

    private fun buildTargetFileName(sourceName: String, newName: String): String {
        val extension = sourceName.substringAfterLast('.', "")
        return if (extension.isEmpty() || extension == sourceName) newName else "$newName.$extension"
    }

    private fun ensureNoFileConflict(files: List<PsiFile>, newName: String) {
        files.forEach { file ->
            val directory = file.containingDirectory ?: return@forEach
            val targetFileName = buildTargetFileName(file.name, newName)
            val conflict = directory.findFile(targetFileName)
            if (conflict != null && conflict != file) {
                throw BridgeFailure(
                    code = "TARGET_ALREADY_EXISTS",
                    message = "Target resource file already exists.",
                    details = mapOf("path" to conflict.virtualFile.path)
                )
            }
        }
    }

    private fun findIdDeclarations(project: Project, idName: String): List<XmlAttributeValue> {
        val xmlFiles = findProjectXmlFiles(project)
        return xmlFiles.flatMap { collectIdDeclarations(it.rootTag, idName) }
    }

    private fun collectIdDeclarations(tag: XmlTag?, idName: String): List<XmlAttributeValue> {
        if (tag == null) return emptyList()
        val current = mutableListOf<XmlAttributeValue>()
        tag.attributes.forEach { attribute ->
            if (!isIdAttribute(attribute)) return@forEach
            val rawValue = attribute.value ?: return@forEach
            if (extractIdName(rawValue) == idName) {
                val value = attribute.valueElement
                if (value != null) {
                    current += value
                }
            }
        }
        tag.subTags.forEach { child -> current += collectIdDeclarations(child, idName) }
        return current
    }

    private fun findStringDeclarations(project: Project, resourceName: String): List<XmlAttributeValue> {
        val xmlFiles = findProjectXmlFiles(project)
        val declarations = mutableListOf<XmlAttributeValue>()
        xmlFiles.forEach { xml ->
            collectStringDeclarations(xml.rootTag, resourceName, declarations)
        }
        return declarations
    }

    private fun collectStringDeclarations(tag: XmlTag?, resourceName: String, sink: MutableList<XmlAttributeValue>) {
        if (tag == null) return
        if (tag.name == "string") {
            val nameAttribute = tag.getAttribute("name")
            if (nameAttribute?.value == resourceName) {
                nameAttribute.valueElement?.let { sink += it }
            }
        }
        tag.subTags.forEach { child -> collectStringDeclarations(child, resourceName, sink) }
    }

    private fun findProjectXmlFiles(project: Project): List<XmlFile> {
        return FilenameIndex.getAllFilesByExt(project, "xml", GlobalSearchScope.projectScope(project))
            .mapNotNull { virtualFile ->
                if (!virtualFile.path.contains("/res/")) return@mapNotNull null
                com.intellij.psi.PsiManager.getInstance(project).findFile(virtualFile) as? XmlFile
            }
    }

    private fun isIdAttribute(attribute: XmlAttribute): Boolean {
        return attribute.name == "android:id" || attribute.name == "id"
    }

    private fun extractIdName(value: String): String {
        return when {
            value.startsWith("@+id/") -> value.removePrefix("@+id/")
            value.startsWith("@id/") -> value.removePrefix("@id/")
            else -> ""
        }
    }

    private fun <T> runWriteAction(project: Project, action: () -> T): T {
        var result: T? = null
        ApplicationManager.getApplication().invokeAndWait {
            WriteCommandAction.runWriteCommandAction(project) { result = action() }
        }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun collectImpactedTextFiles(project: Project, replacements: List<TokenReplacement>): Set<String> {
        val impacted = linkedSetOf<String>()
        textPsiFiles(project).forEach { file ->
            val text = file.text ?: return@forEach
            if (replacements.any { replacement -> tokenRegex(replacement.oldToken).containsMatchIn(text) }) {
                impacted += file.virtualFile.path
            }
        }
        return impacted
    }

    private fun applyTextReplacements(project: Project, replacements: List<TokenReplacement>): Int {
        val docManager = PsiDocumentManager.getInstance(project)
        val fileDocManager = FileDocumentManager.getInstance()
        var changed = 0
        textPsiFiles(project).forEach { file ->
            val document = docManager.getDocument(file) ?: return@forEach
            var updated = document.text
            replacements.forEach { replacement ->
                val pattern = tokenRegex(replacement.oldToken)
                if (pattern.containsMatchIn(updated)) {
                    updated = pattern.replace(updated, replacement.newToken)
                }
            }
            if (updated != document.text) {
                document.setText(updated)
                docManager.commitDocument(document)
                fileDocManager.saveDocument(document)
                changed += 1
            }
        }
        fileDocManager.saveAllDocuments()
        return changed
    }

    private fun tokenRegex(token: String): Regex {
        return Regex("${Regex.escape(token)}(?![A-Za-z0-9_])")
    }

    private fun textPsiFiles(project: Project): List<PsiFile> {
        val scope = GlobalSearchScope.projectScope(project)
        val psiManager = com.intellij.psi.PsiManager.getInstance(project)
        val extensions = listOf("xml", "kt", "kts", "java")
        return extensions.flatMap { ext ->
            FilenameIndex.getAllFilesByExt(project, ext, scope)
        }
            .distinctBy { it.path }
            .filter { !it.isDirectory }
            .mapNotNull { virtualFile -> psiManager.findFile(virtualFile) }
    }

    private fun <T> readAction(action: () -> T): T = ReadAction.compute<T, RuntimeException> { action() }
}
