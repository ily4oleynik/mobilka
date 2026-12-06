package ru.student.caloriepro

import android.content.Context
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

class ApiException(message: String, val status: Int = 0, val response: JSONObject? = null) : Exception(message)

/** PostgreSQL credentials exist only on the API server. Requests require a worker thread. */
class ServerApi(context: Context, private val baseUrl: String = BuildConfig.API_BASE_URL) {
    private val context = context.applicationContext
    private val session = context.getSharedPreferences("remote_session", Context.MODE_PRIVATE)
    private val cache = context.getSharedPreferences("remote_cache", Context.MODE_PRIVATE)
    val pending = PendingChanges(context)
    companion object { private val syncLock = Any() }
    val owner: String get() = session.getString("owner", "guest") ?: "guest"
    val isGuest: Boolean get() = owner == "guest"
    private fun cached(login: String = owner): JSONObject = JSONObject(cache.getString(login, "{}") ?: "{}")
    fun state(): JSONObject = if(isGuest) cached() else pending.project(owner,cached())
    fun publicFoods(): String? = cache.getString("public_foods", null)

    fun request(method: String, path: String, body: JSONObject? = null, authenticated: Boolean = true): JSONObject {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Network request on main thread" }
        val connection = URI(baseUrl.trimEnd('/') + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 8000
            connection.readTimeout = 15000
            connection.setRequestProperty("Accept", "application/json")
            val token = session.getString("token", null)
            if (authenticated && token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val input = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = input?.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    if (out.size() + count > 4 * 1024 * 1024) throw ApiException(context.getString(R.string.server_response_error))
                    out.write(buffer, 0, count)
                }
                out.toByteArray()
            } ?: byteArrayOf()
            val json = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }
                .getOrElse { throw ApiException(context.getString(R.string.server_response_error)) }
            if (status !in 200..299) throw ApiException(json.optString("error", context.getString(R.string.server_unavailable)),status,json)
            return json
        } catch (e: ApiException) { throw e
        } catch (e: Exception) { throw ApiException(context.getString(R.string.server_unavailable))
        } finally { connection.disconnect() }
    }

    fun authenticate(response: JSONObject) {
        val login = response.getJSONObject("user").getString("login")
        check(session.edit().putString("owner", login).putString("token", response.getString("token")).commit())
        accept(response, login)
    }
    fun accept(response: JSONObject, expectedOwner: String = owner) {
        if (owner != expectedOwner) return
        val responseOwner = response.optJSONObject("user")?.optString("login") ?: "guest"
        check(responseOwner == expectedOwner)
        val edit = cache.edit()
        // Session tokens never enter the offline snapshot.
        val clean = JSONObject(response.toString()).apply { remove("token"); remove("recoveryCode") }
        if (expectedOwner != "guest") edit.putString(expectedOwner, clean.toString())
        val common = org.json.JSONArray()
        val foods = response.optJSONArray("foods") ?: org.json.JSONArray()
        for (i in 0 until foods.length()) if (foods.getJSONObject(i).isNull("owner_id")) common.put(foods.getJSONObject(i))
        check(edit.putString("public_foods", common.toString()).commit())
    }
    fun sync() = synchronized(syncLock) {
        val expected = owner
        val batch = pending.batch(expected)
        val operations = batch.optJSONArray("operations")
        if(!isGuest && operations != null && operations.length()>0) {
            if(batch.optString("status")=="conflict") throw ApiException(context.getString(R.string.sync_conflict),409)
            try {
                val response=request("POST","/sync",JSONObject().put("baseRevision",batch.getLong("baseRevision")).put("operations",operations))
                if(owner!=expected) return@synchronized
                accept(response,expected)
                val ids=response.getJSONArray("acknowledged")
                pending.acknowledge(expected,(0 until ids.length()).map { ids.getString(it) }.toSet(),response.getLong("revision"))
            } catch(e: ApiException) {
                val server=e.response?.optJSONObject("serverState")
                pending.mark(expected,if(server!=null)"conflict" else if(e.status==401)"auth" else if(e.status==0 || e.status==503)"offline" else "error",e.message.orEmpty(),server)
                throw e
            }
        } else accept(request("GET", "/state"), expected)
    }
    fun mutate(path: String, method: String, payload: JSONObject? = null) {
        if (isGuest) throw ApiException(context.getString(R.string.sign_in_required))
        val kind=when {
            path=="/profile" -> "profile"
            path=="/preferences" -> "preferences"
            path=="/meals" && method=="DELETE" -> "meal_clear"
            path.startsWith("/meals/") && method=="DELETE" -> "meal_delete"
            path=="/meals" || path.startsWith("/meals/") -> "meal_save"
            else -> null
        }
        if(kind!=null) {
            if(pending.count(owner)>=200) throw ApiException(context.getString(R.string.sync_full))
            val data=payload ?: JSONObject().also { if(kind=="meal_delete") it.put("id",path.substringAfterLast('/')) }
            pending.enqueue(owner,cached().optLong("revision",0),kind,data)
            // The durable outbox is the save boundary. A failed transfer never drops the edit.
            runCatching { sync() }
        } else {
            sync()
            val expected=owner
            accept(request(method,path,payload),expected)
        }
    }
    fun discardPending() { pending.discard(owner) }
    fun applyLocalChanges() { pending.rebase(owner);sync() }
    fun saveGuest(state: JSONObject) = cache.edit().putString("guest", state.toString()).commit()
    fun useGuest() { session.edit().clear().commit() }
    fun logout() { try { request("POST", "/auth/logout", JSONObject()) } finally { useGuest() } }
}
