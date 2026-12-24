package com.example.data.extensions

import com.example.data.db.UserscriptDao
import com.example.data.db.UserscriptEntity
import com.example.engine.extensions.BuiltInUserscripts
import com.example.engine.extensions.UserscriptParser
import kotlinx.coroutines.flow.Flow

sealed interface InstallUserscriptResult {
    data class Installed(val id: Long) : InstallUserscriptResult
    data class Invalid(val message: String) : InstallUserscriptResult
}

class UserscriptRepository(
    private val dao: UserscriptDao,
) {
    val allScripts: Flow<List<UserscriptEntity>> = dao.observeAll()
    val enabledScripts: Flow<List<UserscriptEntity>> = dao.observeEnabled()

    suspend fun getEnabledScripts(): List<UserscriptEntity> = dao.getEnabled()

    suspend fun installFromSource(
        rawScript: String,
        sourceType: String,
        sourceLabel: String,
        enableImmediately: Boolean = false,
        overrideMatchPatterns: String? = null,
    ): InstallUserscriptResult {
        val trimmed = rawScript.trim()
        if (trimmed.isEmpty()) {
            return InstallUserscriptResult.Invalid("Script content cannot be empty")
        }
        if (trimmed.length > MAX_SCRIPT_CHARS) {
            return InstallUserscriptResult.Invalid("Script exceeds the 128 KB safety limit")
        }

        val metadata = UserscriptParser.parseMetadata(trimmed)
        val rawMatches = overrideMatchPatterns
            ?.lines()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }
            ?: metadata.matches

        val validatedRules = UserscriptParser.validateOriginRules(rawMatches)
        if (validatedRules.isEmpty()) {
            return InstallUserscriptResult.Invalid(
                "Add at least one valid http:// or https:// @match domain (e.g. https://example.com/*)"
            )
        }

        val now = System.currentTimeMillis()
        val permissions = UserscriptParser.summarizePermissions(metadata.grants, validatedRules)

        val id = dao.insert(
            UserscriptEntity(
                name = metadata.name.ifBlank { "Custom Userscript" },
                version = metadata.version.ifBlank { "1.0" },
                description = metadata.description.ifBlank { "User-installed DOM script." },
                author = metadata.author.ifBlank { "Unknown" },
                sourceType = sourceType,
                sourceLabel = sourceLabel.ifBlank { "Local" },
                matchPatterns = validatedRules.joinToString("\n"),
                scriptCode = trimmed,
                permissionsSummary = permissions,
                isEnabled = enableImmediately,
                installedAt = now,
                updatedAt = now,
            )
        )
        return InstallUserscriptResult.Installed(id)
    }

    suspend fun installBuiltInCatalogItem(idKey: String): InstallUserscriptResult {
        val sample = BuiltInUserscripts.catalog.find { it.key == idKey }
            ?: return InstallUserscriptResult.Invalid("Built-in utility not found")
        return installFromSource(
            rawScript = sample.code,
            sourceType = SOURCE_BUILTIN,
            sourceLabel = "Built-in template",
            enableImmediately = false,
        )
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) {
        dao.setEnabled(id, enabled, System.currentTimeMillis())
    }

    suspend fun uninstall(id: Long) {
        dao.deleteById(id)
    }

    companion object {
        const val SOURCE_LOCAL_FILE = "LOCAL_FILE"
        const val SOURCE_PASTED = "PASTED"
        const val SOURCE_BUILTIN = "BUILTIN"
        private const val MAX_SCRIPT_CHARS = 131_072
    }
}
