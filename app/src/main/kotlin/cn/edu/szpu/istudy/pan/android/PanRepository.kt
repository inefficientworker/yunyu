@file:OptIn(ExperimentalStdlibApi::class)

package cn.edu.szpu.istudy.pan.android

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.CookieManager
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import kotlin.time.Duration.Companion.seconds

const val PAN = "https://pan.istudy.szpu.edu.cn"

/** Server user, folder, and token IDs are kept as Strings to avoid 64-bit integer precision loss. */
data class Session(
    val puid: String,
    val root: String,
    val enc: String,
    val token: String,
    val fid: String,
    val cx: String,
) {
    fun json(): JSONObject = JSONObject()
        .put("puid", puid)
        .put("root", root)
        .put("enc", enc)
        .put("token", token)
        .put("fid", fid)
        .put("cx", cx)

    companion object {
        fun parse(j: JSONObject) = Session(
            j.getString("puid"),
            j.getString("root"),
            j.getString("enc"),
            j.optString("token"),
            j.optString("fid"),
            j.optString("cx"),
        )
    }
}

/** Server file and folder IDs are kept as Strings to avoid 64-bit integer precision loss. */
data class CloudFile(
    val id: String,
    val encryptedId: String,
    val puid: String,
    val name: String,
    val folder: Boolean,
    val size: Long,
    val modified: Long,
    val pinned: Boolean,
    val preview: String,
    val parentFolder: Folder? = null,
)

data class FilePage(val files: List<CloudFile>, val total: Int)

class PanRepository(private val context: Context, private val client: OkHttpClient = panClient()) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    var session: Session? = runCatching {
        Session.parse(JSONObject(prefs.getString("tokens", "")!!))
    }.getOrNull()
        private set


    fun save(s: Session) {
        session = s
        prefs.edit {
            putString("tokens", s.json().toString())
        }
        CookieManager.getInstance().flush()
    }

    fun clear() {
        session = null
        prefs.edit {
            clear()
        }
    }

    fun url(path: String, params: Map<String, String> = emptyMap()): String =
        (PAN + path)
            .toHttpUrl()
            .newBuilder()
            .apply {
                params.forEach { (key, value) ->
                    addQueryParameter(key, value)
                }
            }
            .build()
            .toString()

    private suspend fun execute(request: Request): JSONObject = client.newCall(request).awaitJson()

    suspend fun get(path: String, args: Map<String, String> = emptyMap()) =
        withContext(Dispatchers.IO) {
            execute(Request.Builder().url(url(path, args)).header("Referer", "$PAN/").build())
        }

    suspend fun post(path: String, args: Map<String, String>) =
        withContext(Dispatchers.IO) {
            execute(
                Request.Builder()
                    .url(url(path))
                    .header("Referer", "$PAN/")
                    .post(FormBody.Builder().apply {
                        args.forEach { (key, value) ->
                            add(key, value)
                        }
                    }.build())
                    .build()
            )
        }

    suspend fun list(
        parent: String,
        query: String,
        filter: String,
        page: Int,
        sort: FileSort,
    ): FilePage {
        val first = listPage(parent, query, filter, page, sort)
        if (sort.field != FileSortField.TYPE) return first

        // The server has no extension sort. Load all pages before sorting so types
        // remain grouped across the entire result, rather than only within a page.
        val files = first.files.toMutableList()
        var nextPage = page + 1
        while (files.size < first.total) {
            val next = listPage(parent, query, filter, nextPage++, sort)
            if (next.files.isEmpty()) break
            files.addAll(next.files)
        }
        return withContext(Dispatchers.Default) {
            val sorted = sort.byType(files.distinctBy { it.id })
            FilePage(sorted, sorted.size)
        }
    }

    private suspend fun listPage(
        parent: String,
        query: String,
        filter: String,
        page: Int,
        sort: FileSort,
    ): FilePage {
        (val puid, val enc) = session ?: throw SessionExpired()
        val j = get(
            "/opt/listres",
            mapOf(
                "puid" to puid,
                "shareid" to "0",
                "parentId" to parent,
                "page" to "$page",
                "size" to "60",
                "enc" to enc,
                "searchValue" to query,
                "filterType" to filter,
                "orderField" to sort.field.apiField,
                "orderType" to if (sort.ascending) "asc" else "desc",
            ),
        )
        val list = j.optJSONArray("list") ?: throw UiException(uiText(R.string.error_list))
        return FilePage(
            (0 until list.length()).map { i ->
                val f = list.getJSONObject(i)
                CloudFile(
                    f.getString("id"),
                    f.optString("encryptedId"),
                    f.optString("puid", puid),
                    f.optString("name"),
                    f.optInt("type") == 2 || !f.optBoolean("isfile", true),
                    f.optLong("filesize"),
                    f.optLong("modifyDate"),
                    f.optLong("topsort") > 0,
                    f.optString("preview"),
                    // Search results populate parentFolderId/parentFolderName for jumping to the containing folder.
                    parentFolder = ifOrNull(!f.isNull("parentFolderId")) {
                        f.getString("parentFolderId")
                            .takeIf { it.isNotBlank() }
                            ?.let { id ->
                                Folder(
                                    id,
                                    f.optString("parentFolderName").takeIf { it.isNotBlank() },
                                )
                            }
                    },
                )
            },
            j.optInt("totalCount", list.length()),
        )
    }

    suspend fun folders(parent: String): List<CloudFile> {
        val list = post("/opt/listfolder", mapOf("parentId" to parent)).getJSONArray("data")
        return (0 until list.length()).map { i ->
            val f = list.getJSONObject(i)
            CloudFile(
                f.getString("id"),
                f.optString("encryptedId"),
                f.optString("puid", session!!.puid),
                f.optString("name"),
                true,
                0,
                0,
                false,
                "",
            )
        }
    }

    suspend fun mkdir(parent: String, name: String) = post(
        "/opt/newRootfolder",
        mapOf(
            "parentId" to parent,
            "name" to name,
            "selectDlid" to "onlyme",
            "newfileid" to "0",
            "cx_p_token" to session!!.cx,
        ),
    )

    suspend fun rename(f: CloudFile, name: String) = post(
        "/opt/rename",
        mapOf("resid" to f.id, "encryptedId" to f.encryptedId, "puid" to f.puid, "name" to name),
    )

    suspend fun delete(f: CloudFile) = delete(listOf(f))

    suspend fun delete(files: List<CloudFile>) {
        if (files.isEmpty()) return
        post(
            "/opt/delres",
            mapOf(
                "resids" to files.joinToString(",") { it.id },
                "puids" to files.joinToString(",") { it.puid },
                "encryptedids" to files.joinToString(",") { it.encryptedId },
                "resourcetype" to "0",
            ),
        )
    }

    suspend fun pin(parent: String, f: CloudFile) = post(
        (if (f.pinned) "/opt/cancalTop" else "/opt/setupTop") +
                "?parentId=${Uri.encode(parent)}&fileinfoId=${Uri.encode(f.id)}",
        emptyMap(),
    )

    suspend fun move(f: CloudFile, destination: String) = move(listOf(f), destination)

    suspend fun move(files: List<CloudFile>, destination: String) {
        if (files.isEmpty()) return
        post(
            "/opt/moveres",
            mapOf(
                "resids" to files.joinToString(",") { it.id },
                "folderid" to "${destination}_${session!!.puid}",
            ),
        )
    }

    suspend fun share(f: CloudFile, password: Boolean): String = share(listOf(f), password)

    suspend fun share(files: List<CloudFile>, password: Boolean): String {
        val j = post(
            "/share/create",
            mapOf(
                "resids" to files.joinToString(",") { it.id },
                "type" to if (password) "SHARE_WITH_PASSWORD" else "SHARE_NORMAL",
                "vt" to "VT_ONE_WEEK",
            ),
        ).getJSONObject("data")
        return if (j.optString("password").isNotBlank()) {
            context.getString(
                R.string.share_with_code,
                j.getString("weburl"),
                j.optString("password"),
            )
        } else {
            j.getString("weburl")
        }
    }

    private fun uploadMetadata(uri: Uri): Pair<String, Long> {
        var name: String? = null
        var size = -1L
        val _ = runCatching {
            context.contentResolver
                .query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )
                ?.use { c ->
                    if (c.moveToFirst()) {
                        if (!c.isNull(0)) {
                            name = c.getString(0)?.takeIf { it.isNotBlank() }
                        }
                        if (!c.isNull(1)) {
                            size = c.getLong(1)
                        }
                    }
                }
        }
        val resolvedName = name
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "upload.bin"
        return resolvedName to size
    }

    suspend fun uploadName(uri: Uri): String = withContext(Dispatchers.IO) {
        uploadMetadata(uri).first
    }

    suspend fun upload(uri: Uri, parent: String, progress: ProgressCallback = { _, _ -> }) =
        withContext(Dispatchers.IO) {
            (val puid, val token, val fid) = session ?: throw SessionExpired()
            get("/pcuserpan/checkUserCertifyAndUnit")
            val limits = get("/opt/getLimitFlow", mapOf("encryptHex" to "", "signId" to ""))
            ensure(limits.optBoolean("uploadFlag"), R.string.error_upload_unavailable)
            val [name, reportedSize] = uploadMetadata(uri)
            val max = limits.optLong("filesize", 2147483648L)
            prepareUploadContent(context, uri, reportedSize, max).use { content ->
                val size = content.size
                ensure(size != 0L, R.string.error_upload_empty)
                ensure(size <= max, R.string.error_upload_limit)
                val signed = get(
                    "/pcuserpanUpload/generateUploadUrl",
                    mapOf(
                        "puid" to puid,
                        "folderUpload" to "false",
                        "fldid" to parent,
                        "_token" to token,
                        "fid" to fid,
                    ),
                ).getString("uploadUrl")
                val target = PAN.toHttpUrl().resolve(signed)
                    ?: throw UiException(uiText(R.string.error_upload_url))
                ensure(
                    target.isHttps && target.host == PAN.toHttpUrl().host,
                    R.string.error_upload_trust,
                )
                val uploadContext = currentCoroutineContext()
                val data = object : RequestBody() {
                    override fun contentType() = null

                    override fun contentLength() = size

                    override fun writeTo(sink: okio.BufferedSink) {
                        val source = content.cached?.inputStream()
                            ?: context.contentResolver.openInputStream(uri)
                            ?: throw UiException(uiText(R.string.error_read_file))
                        source.use { input ->
                            try {
                                val total = copyTransfer(input, sink.outputStream(), uploadContext, size, progress, max)
                                ensure(total > 0, R.string.error_upload_empty)
                            } catch (e: CancellationException) {
                                // RequestBody runs on OkHttp's worker, outside the coroutine.
                                throw IOException("Upload cancelled", e)
                            }
                        }
                    }
                }
                execute(
                    Request.Builder()
                        .url(target)
                        .post(
                            MultipartBody.Builder()
                                .setType(MultipartBody.FORM)
                                .addFormDataPart("file", name, data)
                                .build()
                        )
                        .build()
                )
            }
        }

    suspend fun download(
        f: CloudFile,
        parent: String,
        destination: Uri,
        progress: ProgressCallback = { _, _ -> },
    ) =
        withContext(Dispatchers.IO) {
            val address = url(
                "/download/downloadFileV2",
                mapOf(
                    "fleid" to f.id,
                    "puid" to f.puid,
                    "currentFolderId" to parent,
                    "encryptedId" to f.encryptedId,
                    "p_auth_token" to "",
                    "auditRecordIdEnc" to "",
                ),
            )
            client.newCall(Request.Builder().url(address).build()).withCancellableResponse { r ->
                r.checkSession()
                ensure(r.isSuccessful, R.string.error_download_http, r.code)
                ensure(r.request.url.host == "cs.istudy.szpu.edu.cn", R.string.error_download_login)
                r.body.byteStream().use {
                    saveDownload(it, destination, r.body.contentLength(), progress)
                }
            }
        }

    suspend fun ensureFoldersPackable(files: List<CloudFile>) = withContext(Dispatchers.IO) {
        files.filter { it.folder }.forEach { folder ->
            val request = Request.Builder()
                .url(
                    url(
                        "/opt/getSubFoldCount",
                        mapOf(
                            "puid" to folder.puid,
                            "fileInfoId" to folder.id,
                            "encryptedId" to folder.encryptedId,
                        ),
                    )
                )
                .header("Referer", "$PAN/")
                .build()
            val j = client.newCall(request).awaitRawJson()
            if (!j.optBoolean("result", false)) {
                throw UiException(uiText(R.string.error_download_folder_subfolders, folder.name))
            }
        }
    }

    suspend fun downloadBatch(
        files: List<CloudFile>,
        destination: Uri,
        progress: ProgressCallback = { _, _ -> },
    ) = withContext(Dispatchers.IO) {
        if (files.isEmpty()) return@withContext
        val resids = files.joinToString(",") { it.id }
        val puids = files.joinToString(",") { it.puid }
        val md5Enc = post(
            "/pcsharepan/getMd5Enc",
            mapOf("resids" to resids, "puids" to puids),
        ).optString("Md5Enc")
        ensure(md5Enc.isNotBlank(), R.string.error_download_batch)
        val request = Request.Builder()
            .url(url("/opt/batchdownload_$md5Enc"))
            .header("Referer", "$PAN/")
            .post(
                FormBody.Builder()
                    .add("resids", resids)
                    .add("puids", puids)
                    .add("p_auth_token", "")
                    .add("auditRecordIdEnc", "")
                    .build()
            )
            .build()
        client.newCall(request).withCancellableResponse { r ->
            r.checkSession()
            ensure(r.isSuccessful, R.string.error_download_http, r.code)
            r.body.byteStream().use {
                saveDownload(it, destination, r.body.contentLength(), progress)
            }
        }
    }

    suspend fun createFileInTree(treeUri: Uri, fileName: String): Uri = withContext(Dispatchers.IO) {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            "application/octet-stream",
            fileName,
        ) ?: throw UiException(uiText(R.string.error_save_file))
    }

    internal suspend fun saveDownload(
        source: InputStream,
        destination: Uri,
        total: Long = -1,
        progress: ProgressCallback = { _, _ -> },
    ) {
        val coroutineContext = currentCoroutineContext()
        if (saveMiuiDownload(context, destination) { out ->
                copyTransfer(source, out, coroutineContext, total, progress)
            }
        ) return
        publishDownloadMetadata(context, destination) {
            val output = context.contentResolver.openOutputStream(destination)
                ?: throw UiException(uiText(R.string.error_save_file))
            output.use { out ->
                val path = localDocumentPath(destination, out)
                copyTransfer(source, out, coroutineContext, total, progress)
                path
            }
        }
    }
}

/** Cancelling a listing also cancels its HTTP call, including a body still being read. */
internal suspend fun Call.awaitJson(): JSONObject = awaitJson(checkResult = true)

internal suspend fun Call.awaitRawJson(): JSONObject = awaitJson(checkResult = false)

private suspend fun Call.awaitJson(checkResult: Boolean): JSONObject =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        if (!continuation.isActive) return
                        continuation.resumeWith(runCatching { parseResponse(response, checkResult) })
                    }
                }
            }
        )
    }

private fun parseResponse(response: Response, checkResult: Boolean = true): JSONObject {
    response.checkSession()
    if (!response.isSuccessful) throw UiException(uiText(R.string.error_http, response.code))
    val body = response.body.string()
    if (!body.trimStart().startsWith("{")) throw UiException(uiText(R.string.error_response))
    val j = JSONObject(body)
    if (j.optString("msg").contains("登录")) throw SessionExpired()
    if (
        checkResult &&
        ((j.has("success") && !j.optBoolean("success")) ||
            (j.has("result") && !j.optBoolean("result")))
    ) {
        throw UiException(
            j.optString("msg").takeIf { it.isNotBlank() }?.let(UiText::Literal)
                ?: uiText(R.string.error_rejected)
        )
    }
    return j
}

private fun Response.checkSession() {
    if (code == 401 || request.url.host == "passport.istudy.szpu.edu.cn") throw SessionExpired()
}

private fun panClient() = OkHttpClient.Builder()
    .addInterceptor { chain ->
        chain.proceed(
            chain
                .request()
                .newBuilder()
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/145.0.0.0 Mobile Safari/537.36",
                )
                .build()
        )
    }
    .connectTimeout(20.seconds)
    .readTimeout(60.seconds)
    .followSslRedirects(false)
    .cookieJar(
        object : CookieJar {
            override fun loadForRequest(url: HttpUrl): List<Cookie> = CookieManager.getInstance()
                .getCookie(url.toString())
                .orEmpty()
                .split(';')
                .mapNotNull { Cookie.parse(url, it.trim()) }

            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                cookies.forEach {
                    CookieManager.getInstance().setCookie(url.toString(), it.toString())
                }
                CookieManager.getInstance().flush()
            }
        }
    )
    .build()
