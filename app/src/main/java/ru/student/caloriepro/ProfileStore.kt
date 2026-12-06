package ru.student.caloriepro
import android.content.Context

class ProfileStore(private val context: Context) {
    private val api = ServerApi(context)
    val owner get() = api.owner
    val isGuest get() = api.isGuest
    private val profile get() = api.state().optJSONObject("profile") ?: org.json.JSONObject()
    val isAdmin get() = api.state().optJSONObject("user")?.optString("role") == "admin" && !isGuest
    val displayName get() = profile.optString("name").takeIf { it.isNotBlank() }
        ?: if (isGuest) context.getString(R.string.profile_guest) else owner
    private fun value(key: String) = if (profile.isNull(key)) null else profile.optDouble(key).takeIf { it.isFinite() }
    val weight get() = value("weight")
    val target get() = value("target")
    val height get() = value("height")
    private val local get() = context.getSharedPreferences("remote_avatar_" + owner, Context.MODE_PRIVATE)
    val avatar get() = local.getString("path", null)
    fun select(login: String) { if (login == "guest") api.useGuest() else check(login == owner) }
    fun save(name: String, weight: Double?, target: Double?, height: Double?): Boolean {
        require(name.length <= 32)
        require(listOf(weight, target).all { it == null || it.isFinite() && it in 20.0..400.0 })
        require(height == null || height.isFinite() && height in 100.0..250.0)
        return Repository(context).updateProfile(name.trim(), weight, target, height)
    }
    fun saveAvatar(path: String) = local.edit().putString("path", path).commit()
}
