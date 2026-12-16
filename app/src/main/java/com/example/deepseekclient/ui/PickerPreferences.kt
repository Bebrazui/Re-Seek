package com.example.deepseekclient.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class PickerTargetKind(val value: String, val label: String) {
    PHOTO("photo", "Фото"),
    FILE("file", "Файлы")
}

data class CustomPickerConfig(
    val id: String,
    val kind: PickerTargetKind,
    val label: String,
    val packageName: String,
    val className: String?,
    val action: String
) {
    fun buildIntent(): Intent {
        val mime = if (kind == PickerTargetKind.PHOTO) "image/*" else "*/*"
        return Intent(action).apply {
            type = mime
            if (action == Intent.ACTION_GET_CONTENT || action == Intent.ACTION_OPEN_DOCUMENT) {
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            if (packageName.isNotBlank() && !className.isNullOrBlank()) {
                component = ComponentName(packageName, className)
            } else if (packageName.isNotBlank()) {
                setPackage(packageName)
            }
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind.value)
        put("label", label)
        put("package_name", packageName)
        className?.takeIf { it.isNotBlank() }?.let { put("class_name", it) }
        put("action", action)
    }

    companion object {
        fun fromJson(obj: JSONObject): CustomPickerConfig? {
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
            val kind = PickerTargetKind.entries.firstOrNull { it.value == obj.optString("kind") } ?: return null
            val label = obj.optString("label").takeIf { it.isNotBlank() } ?: return null
            val pkg = obj.optString("package_name").trim()
            val action = obj.optString("action").ifBlank { Intent.ACTION_GET_CONTENT }
            if (pkg.isBlank() && action.isBlank()) return null
            return CustomPickerConfig(
                id = id,
                kind = kind,
                label = label,
                packageName = pkg,
                className = obj.optString("class_name").takeIf { it.isNotBlank() && it != "null" },
                action = action
            )
        }
    }
}

data class DiscoveredPickerApp(
    val label: String,
    val packageName: String,
    val className: String,
    val action: String
)

object PickerConfigSerializer {
    fun encode(list: List<CustomPickerConfig>): String =
        JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()

    fun decode(raw: String): List<CustomPickerConfig> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    CustomPickerConfig.fromJson(obj)?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }
}

object SystemPickerDiscovery {
    fun queryAvailablePickers(context: Context, kind: PickerTargetKind): List<DiscoveredPickerApp> {
        val pm = context.packageManager
        val actions = if (kind == PickerTargetKind.PHOTO) {
            listOf(Intent.ACTION_PICK, Intent.ACTION_GET_CONTENT, Intent.ACTION_OPEN_DOCUMENT)
        } else {
            listOf(Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT)
        }
        val mime = if (kind == PickerTargetKind.PHOTO) "image/*" else "*/*"
        val seen = HashSet<String>()
        val result = mutableListOf<DiscoveredPickerApp>()

        for (action in actions) {
            val probe = Intent(action).apply {
                type = mime
                if (action != Intent.ACTION_PICK) addCategory(Intent.CATEGORY_OPENABLE)
            }
            @Suppress("DEPRECATION")
            val infos = runCatching { pm.queryIntentActivities(probe, 0) }.getOrDefault(emptyList())
            for (info in infos) {
                val ai = info.activityInfo ?: continue
                if (ai.packageName == context.packageName) continue
                val key = "${ai.packageName}/${ai.name}|$action"
                if (!seen.add(key)) continue
                val appLabel = runCatching { info.loadLabel(pm).toString() }.getOrDefault(ai.packageName)
                result += DiscoveredPickerApp(
                    label = appLabel,
                    packageName = ai.packageName,
                    className = ai.name,
                    action = action
                )
            }
        }
        return result.distinctBy { "${it.packageName}/${it.className}" }
    }

    fun newCustomId(): String = "custom:" + UUID.randomUUID().toString().take(8)
}

object PickerModeIds {
    const val SYSTEM = "system"
    const val BUILTIN = "builtin"
}
