package io.github.xesam.refactorexecutor.bridge

data class OperationOutcome(
    val changedFiles: Int,
    val diffSummary: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

interface PsiRefactorGateway {
    fun moveClass(mode: String, classFqn: String, toPackage: String): OperationOutcome
    fun renameClass(mode: String, classFqn: String, newName: String): OperationOutcome
    fun convertJavaToKotlin(
        mode: String,
        classFqn: String,
        packageName: String,
        includeSubpackages: Boolean
    ): OperationOutcome
}

interface ResourceRefactorGateway {
    fun renameResource(mode: String, resourceType: String, oldName: String, newName: String): OperationOutcome
    fun renameId(mode: String, oldName: String, newName: String): OperationOutcome
}

class NotImplementedPsiRefactorGateway : PsiRefactorGateway {
    override fun moveClass(mode: String, classFqn: String, toPackage: String): OperationOutcome {
        throw BridgeFailure(
            code = "IDE_API_UNAVAILABLE",
            message = "move_class is not wired to IntelliJ PSI APIs yet.",
            details = mapOf("mode" to mode, "class_fqn" to classFqn, "to_package" to toPackage)
        )
    }

    override fun renameClass(mode: String, classFqn: String, newName: String): OperationOutcome {
        throw BridgeFailure(
            code = "IDE_API_UNAVAILABLE",
            message = "rename_class is not wired to IntelliJ PSI APIs yet.",
            details = mapOf("mode" to mode, "class_fqn" to classFqn, "new_name" to newName)
        )
    }

    override fun convertJavaToKotlin(
        mode: String,
        classFqn: String,
        packageName: String,
        includeSubpackages: Boolean
    ): OperationOutcome {
        throw BridgeFailure(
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
}

class NotImplementedResourceRefactorGateway : ResourceRefactorGateway {
    override fun renameResource(mode: String, resourceType: String, oldName: String, newName: String): OperationOutcome {
        throw BridgeFailure(
            code = "IDE_API_UNAVAILABLE",
            message = "rename_resource is not wired to Android resource APIs yet.",
            details = mapOf(
                "mode" to mode,
                "resource_type" to resourceType,
                "old_name" to oldName,
                "new_name" to newName
            )
        )
    }

    override fun renameId(mode: String, oldName: String, newName: String): OperationOutcome {
        throw BridgeFailure(
            code = "IDE_API_UNAVAILABLE",
            message = "rename_id is not wired to Android resource APIs yet.",
            details = mapOf("mode" to mode, "old_name" to oldName, "new_name" to newName)
        )
    }
}
