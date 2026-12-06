package ru.student.caloriepro
import android.content.Context
import org.json.JSONObject

class AccountStore(context: Context) {
    private val api = ServerApi(context)
    private fun authenticate(path: String, login: String, password: String, code: String? = null): JSONObject {
        val body = JSONObject().put("login", login).put("password", password)
        if (code != null) body.put("code", code)
        return api.request("POST", path, body, authenticated = false).also { api.authenticate(it) }
    }
    fun register(login: String, password: String): String = authenticate("/auth/register", login, password).getString("recoveryCode")
    fun login(login: String, password: String): Boolean { authenticate("/auth/login", login, password); return true }
    fun reset(login: String, code: String, password: String): Boolean { authenticate("/auth/reset", login, password, code); return true }
    fun logout() { runCatching { api.logout() }; api.useGuest() }
}
