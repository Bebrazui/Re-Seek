package com.example.deepseekclient.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class UploadedFileDto(
    val id: String,
    val status: String,
    val fileName: String,
    val fileSize: Long,
    val tokenUsage: Int? = null,
    val isImage: Boolean = false
)

object FileUploadResponseParser {
    fun parseUpload(responseBody: String): UploadedFileDto {
        val root = JSONObject(responseBody)
        val topCode = root.optInt("code", 0)
        if (topCode != 0) {
            throw IllegalStateException(root.optString("msg").ifBlank { "Upload error code=$topCode" })
        }
        val data = root.optJSONObject("data") ?: root
        val bizCode = data.optInt("biz_code", 0)
        if (bizCode != 0) {
            val bizMsg = data.optString("biz_msg").takeIf { it.isNotBlank() && it != "null" }
                ?: uploadBizErrorText(bizCode)
            throw IllegalStateException(bizMsg)
        }
        val bizData = data.optJSONObject("biz_data") ?: data
        return parseFileDto(bizData)
    }

    fun parseFetchFiles(responseBody: String): List<UploadedFileDto> {
        val root = JSONObject(responseBody)
        val data = root.optJSONObject("data") ?: root
        val bizCode = data.optInt("biz_code", 0)
        if (bizCode != 0) {
            throw IllegalStateException(data.optString("biz_msg").ifBlank { "fetch_files biz_code=$bizCode" })
        }
        val bizData = data.optJSONObject("biz_data") ?: data
        val arr = bizData.optJSONArray("files") ?: return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(parseFileDto(obj))
            }
        }
    }

    private fun parseFileDto(obj: JSONObject): UploadedFileDto {
        val id = obj.optString("id").takeIf { it.isNotBlank() && it != "null" }
            ?: throw IllegalStateException("Upload response missing file id")
        val tokenUsage = if (obj.has("token_usage") && !obj.isNull("token_usage")) obj.optInt("token_usage") else null
        return UploadedFileDto(
            id = id,
            status = obj.optString("status", "PENDING").uppercase(),
            fileName = obj.optString("file_name", "file"),
            fileSize = obj.optLong("file_size", 0L),
            tokenUsage = tokenUsage,
            isImage = obj.optBoolean("is_image", false)
        )
    }

    fun terminalErrorMessage(status: String): String? = when (status.uppercase()) {
        "FAILED" -> "Ошибка обработки файла на сервере"
        "CONTENT_FILTER" -> "Файл отклонён фильтром содержимого"
        "CONTENT_TOO_LONG" -> "Содержимое файла превышает лимит токенов"
        "CONTENT_EMPTY" -> "Не удалось извлечь текст из файла"
        "CANCELED" -> "Загрузка отменена"
        else -> null
    }

    private fun uploadBizErrorText(code: Int): String = when (code) {
        1 -> "Имя файла не может быть пустым"
        2 -> "Файл пустой"
        3 -> "Содержимое файла слишком длинное"
        4 -> "Слишком длинное имя файла"
        9 -> "Неподдерживаемый формат файла"
        15, 16 -> "Сервер загрузки файлов перегружен, попробуйте позже"
        else -> "Ошибка загрузки файла (код $code)"
    }
}

class FileUploadRepository(
    context: Context,
    private val transport: DeepSeekTransport,
    private val proof: ChatProofProvider,
    private val headerContextProvider: () -> ClientHeaderContext
) {
    private val appContext = context.applicationContext

    suspend fun resolveLocalFileInfo(uri: Uri): Pair<String, String> = withContext(Dispatchers.IO) {
        val resolver = appContext.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        var name: String? = null
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = cursor.getString(idx)
                }
            }
        }
        val cleanName = name?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "attachment"
        cleanName to mime
    }

    suspend fun uploadFromUri(
        uri: Uri,
        thinkingEnabled: Boolean,
        onStage: (String) -> Unit = {}
    ): UploadedFileDto = withContext(Dispatchers.IO) {
        val (fileName, mimeType) = resolveLocalFileInfo(uri)
        val tmpFile = File.createTempFile("ds_upload_", ".bin", appContext.cacheDir)
        try {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            } ?: throw IllegalStateException("Не удалось открыть файл: $fileName")
            uploadLocalFile(tmpFile, fileName, mimeType, thinkingEnabled, onStage)
        } finally {
            tmpFile.delete()
        }
    }

    suspend fun uploadHostFile(
        file: File,
        mimeType: String,
        thinkingEnabled: Boolean,
        onStage: (String) -> Unit = {}
    ): UploadedFileDto = uploadLocalFile(file, file.name, mimeType, thinkingEnabled, onStage)

    private suspend fun uploadLocalFile(
        file: File,
        fileName: String,
        mimeType: String,
        thinkingEnabled: Boolean,
        onStage: (String) -> Unit
    ): UploadedFileDto = withContext(Dispatchers.IO) {
        val size = file.length()
        if (size <= 0L) throw IllegalStateException("Файл пуст: $fileName")

        onStage("Загрузка…")
        val pow = proof.proofForPath("/api/v0/file/upload_file")
        val mediaType = (mimeType.ifBlank { "application/octet-stream" }).toMediaTypeOrNull()
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", fileName, file.asRequestBody(mediaType))
            .build()

        val request = Request.Builder()
            .url(transport.endpoint("/api/v0/file/upload_file"))
            .post(multipart)
            .header("Accept", "application/json")
            .header("X-Thinking-Enabled", if (thinkingEnabled) "1" else "0")
            .header("x-file-size", size.toString())
            .apply {
                if (!pow.isNullOrBlank()) header("X-DS-PoW-Response", pow)
            }
            .withClientHeaders(headerContextProvider())
            .build()

        var fetchDelayMs = 1000L
        var dto = transport.execute(request).use { response ->
            if (!response.isSuccessful) throw response.toHttpStatusException()
            response.header("x-fetch-after-sec")?.toLongOrNull()?.let { sec ->
                if (sec in 1..15) fetchDelayMs = sec * 1000L
            }
            val body = response.body?.string().orEmpty()
            FileUploadResponseParser.parseUpload(body)
        }

        if (dto.status == "SUCCESS") return@withContext dto
        FileUploadResponseParser.terminalErrorMessage(dto.status)?.let { throw IllegalStateException(it) }

        onStage("Обработка…")
        for (attempt in 0 until 45) {
            delay(fetchDelayMs)
            val fetchReq = Request.Builder()
                .url(transport.endpoint("/api/v0/file/fetch_files").newBuilder().addQueryParameter("file_ids", dto.id).build())
                .get()
                .header("Accept", "application/json")
                .withClientHeaders(headerContextProvider())
                .build()
            val fetched = transport.execute(fetchReq).use { response ->
                if (!response.isSuccessful) throw response.toHttpStatusException()
                response.header("x-fetch-after-sec")?.toLongOrNull()?.let { sec ->
                    if (sec in 1..15) fetchDelayMs = sec * 1000L
                }
                val body = response.body?.string().orEmpty()
                FileUploadResponseParser.parseFetchFiles(body).firstOrNull { it.id == dto.id }
            }
            if (fetched != null) {
                dto = fetched
                if (dto.status == "SUCCESS") return@withContext dto
                FileUploadResponseParser.terminalErrorMessage(dto.status)?.let { throw IllegalStateException(it) }
            }
        }
        throw IllegalStateException("Сервер слишком долго обрабатывает файл $fileName")
    }
}
