package ru.student.caloriepro
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

data class Food(val id: Int, val name: String, val category: Int, val nutrients: Nutrients, val active: Boolean = true, val ownerId: Long? = null)
data class Meal(val id: String, val date: String, val type: Int, val foodId: Int, val grams: Double)
data class Preferences(val goal: Goal = Goal(), val kilojoules: Boolean = false, val showMacros: Boolean = true)

/** Reads the last server snapshot. Authenticated writes go to PostgreSQL through ServerApi. */
class Repository(private val context: Context, val api: ServerApi = ServerApi(context)) {
    private fun state() = api.state()
    private val seed by lazy { context.assets.open("seed.json").bufferedReader().use { it.readText() } }
    val allFoods: List<Food> get() {
        val array = state().optJSONArray("foods") ?: JSONArray(api.publicFoods() ?: seed)
        return (0 until array.length()).map { i ->
            val f = array.getJSONObject(i)
            Food(f.getInt("id"), f.getString("name"), f.getInt("category"),
                Nutrients(f.getDouble("kcal"), f.getDouble("protein"), f.getDouble("fat"), f.getDouble("carbs")),
                f.optBoolean("active", true), if (f.isNull("owner_id")) null else f.getLong("owner_id"))
        }
    }
    val foods get() = allFoods.filter { it.active }
    fun food(id: Int) = allFoods.firstOrNull { it.id == id }
        ?: Food(id, context.getString(R.string.food_unavailable), 9, Nutrients(), false)
    fun sync() = api.sync()
    fun remindersEnabled() = preferencesJson().optBoolean("reminder", false)
    private fun preferencesJson() = state().optJSONObject("profile")?.optJSONObject("preferences") ?: JSONObject()
    fun preferences(): Preferences {
        val p = preferencesJson()
        return Preferences(Goal(p.optInt("goal", 2000), p.optInt("protein", 25), p.optInt("fat", 30)),
            p.optBoolean("kj", false), p.optBoolean("macros", true))
    }
    private fun guestProfile(profile: JSONObject) = api.saveGuest(state().put("profile", profile))
    fun savePreferences(value: Preferences, reminder: Boolean = remindersEnabled()): Boolean {
        val p = JSONObject().put("goal", value.goal.kcal).put("protein", value.goal.proteinPercent)
            .put("fat", value.goal.fatPercent).put("kj", value.kilojoules).put("macros", value.showMacros).put("reminder", reminder)
        if (api.isGuest) return guestProfile((state().optJSONObject("profile") ?: JSONObject()).put("preferences", p))
        api.mutate("/preferences", "PUT", p); return true
    }
    fun updateProfile(name: String, weight: Double?, target: Double?, height: Double?): Boolean {
        val p = JSONObject().put("name", name).put("weight", weight ?: JSONObject.NULL)
            .put("target", target ?: JSONObject.NULL).put("height", height ?: JSONObject.NULL)
        if (api.isGuest) { p.put("preferences", preferencesJson()); return guestProfile(p) }
        api.mutate("/profile", "PUT", p); return true
    }
    fun allMeals(): List<Meal> {
        val array = state().optJSONArray("meals") ?: JSONArray()
        return (0 until array.length()).map { i -> array.getJSONObject(i).let {
            Meal(it.getString("id"), it.getString("date"), it.getInt("type"), it.getInt("food"), it.getDouble("grams"))
        } }
    }
    fun get(id: String) = allMeals().find { it.id == id }
    fun meals(date: LocalDate) = allMeals().filter { it.date == date.toString() }
    fun nutrients(meal: Meal) = food(meal.foodId).nutrients.portion(meal.grams)
    fun total(meals: List<Meal>) = meals.fold(Nutrients()) { sum, meal -> sum + nutrients(meal) }
    private fun encode(m: Meal) = JSONObject().put("id", m.id).put("date", m.date).put("type", m.type).put("food", m.foodId).put("grams", m.grams)
    private fun saveGuestMeals(meals: List<Meal>) = api.saveGuest(state().put("meals", JSONArray().also { a -> meals.forEach { a.put(encode(it)) } }))
    fun add(date: LocalDate, type: Int, foodId: Int, grams: Double): Boolean {
        val m = Meal(UUID.randomUUID().toString(), date.toString(), type, foodId, grams)
        if (api.isGuest) return saveGuestMeals(allMeals() + m)
        api.mutate("/meals", "POST", encode(m)); return true
    }
    fun update(id: String, date: LocalDate, type: Int, foodId: Int, grams: Double): Boolean {
        val m = Meal(id, date.toString(), type, foodId, grams)
        if (api.isGuest) return saveGuestMeals(allMeals().map { if (it.id == id) m else it })
        api.mutate("/meals/$id", "PUT", encode(m)); return true
    }
    fun delete(id: String): Boolean {
        if (api.isGuest) return saveGuestMeals(allMeals().filterNot { it.id == id })
        api.mutate("/meals/$id", "DELETE"); return true
    }
    fun clear(): Boolean {
        if (api.isGuest) return saveGuestMeals(emptyList())
        api.mutate("/meals", "DELETE"); return true
    }
    fun foodPayload(name: String, category: Int, n: Nutrients) = JSONObject().put("name", name).put("category", category)
        .put("kcal", n.kcal).put("protein", n.protein).put("fat", n.fat).put("carbs", n.carbs)
    fun importFood(barcode: String, name: String, n: Nutrients): Boolean {
        api.mutate("/foods", "POST", foodPayload(name, 9, n).put("barcode", barcode)); return true
    }
    fun saveCommonFood(id: Int?, name: String, category: Int, n: Nutrients): Boolean {
        api.mutate(if (id == null) "/admin/foods" else "/admin/foods/$id", if (id == null) "POST" else "PUT", foodPayload(name, category, n)); return true
    }
    fun archiveFood(id: Int): Boolean { api.mutate("/admin/foods/$id", "DELETE"); return true }
}
