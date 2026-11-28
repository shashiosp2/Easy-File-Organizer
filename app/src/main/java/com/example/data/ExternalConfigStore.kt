package com.example.data

import android.os.Environment
import com.example.model.AppConfig
import com.example.model.FolderConfig
import com.example.model.FolderRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ExternalConfigStore(
    private val storageRootProvider: () -> File = { Environment.getExternalStorageDirectory() }
) {

    companion object {
        const val CONFIG_FILE_NAME = ".easyfileorganizer"
    }

    fun getConfigFile(): File = File(storageRootProvider(), CONFIG_FILE_NAME)

    suspend fun loadConfig(): AppConfig = withContext(Dispatchers.IO) {
        val file = getConfigFile()
        if (!file.exists()) {
            val defaultConfig = AppConfig()
            runCatching { writeConfigInternal(file, defaultConfig) }
            return@withContext defaultConfig
        }

        runCatching {
            val raw = file.readText(Charsets.UTF_8)
            if (raw.isBlank()) {
                AppConfig()
            } else {
                parseJson(raw)
            }
        }.getOrElse {
            AppConfig()
        }
    }

    suspend fun saveConfig(config: AppConfig): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = getConfigFile()
            writeConfigInternal(file, config)
        }
    }

    fun normalizeFolderConfig(
        displayName: String,
        inputPath: String,
        defaultRole: FolderRole
    ): FolderConfig {
        val rootPath = storageRootProvider().absolutePath.trimEnd('/')
        var cleanedPath = inputPath.trim()
            .removePrefix("/sdcard/")
            .removePrefix("/sdcard")
            .removePrefix("$rootPath/")
            .removePrefix(rootPath)
            .trim('/')

        val cleanName = displayName.trim()
        if (cleanedPath.isEmpty()) {
            cleanedPath = if (cleanName.isNotEmpty()) {
                cleanName
            } else if (defaultRole == FolderRole.OUTBOX) {
                "Outbox/New Folder"
            } else {
                "Download"
            }
        }

        val relativePath = if (
            defaultRole == FolderRole.OUTBOX &&
            !cleanedPath.contains('/') &&
            !File(storageRootProvider(), cleanedPath).exists()
        ) {
            "Outbox/$cleanedPath"
        } else {
            cleanedPath
        }

        val resolvedName = cleanName.ifBlank {
            relativePath.substringAfterLast('/').ifBlank { relativePath }
        }

        return FolderConfig(
            name = resolvedName,
            relativePath = relativePath,
            role = defaultRole
        )
    }

    private fun writeConfigInternal(file: File, config: AppConfig) {
        file.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }
        val json = toJson(config).toString(2)
        file.writeText(json, Charsets.UTF_8)
    }

    private fun toJson(config: AppConfig): JSONObject {
        val root = JSONObject()
        root.put("darkMode", config.darkMode)
        val foldersArray = JSONArray()
        config.folders.forEach { folder ->
            val obj = JSONObject()
            obj.put("name", folder.name)
            obj.put("path", folder.relativePath)
            obj.put("role", folder.role.name)
            foldersArray.put(obj)
        }
        root.put("folders", foldersArray)
        return root
    }

    private fun parseJson(raw: String): AppConfig {
        val root = JSONObject(raw)
        val darkMode = root.optBoolean("darkMode", false)
        val foldersJson = root.optJSONArray("folders")
        val folders = if (foldersJson != null) {
            buildList {
                for (i in 0 until foldersJson.length()) {
                    val obj = foldersJson.optJSONObject(i) ?: continue
                    val path = obj.optString("path").trim()
                    if (path.isEmpty()) continue
                    val name = obj.optString("name").ifBlank { path.substringAfterLast('/') }
                    val roleStr = obj.optString("role", FolderRole.INBOX.name)
                    val role = runCatching { FolderRole.valueOf(roleStr) }.getOrElse { FolderRole.INBOX }
                    add(FolderConfig(name = name, relativePath = path, role = role))
                }
            }
        } else {
            AppConfig.defaultFolders()
        }
        return AppConfig(
            darkMode = darkMode,
            folders = folders.ifEmpty { AppConfig.defaultFolders() }
        )
    }
}
